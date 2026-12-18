package dev.lazurite.dropz.network;

import dev.lazurite.dropz.Dropz;
import dev.lazurite.dropz.pickup.PickupMode;
import dev.lazurite.dropz.physics.ItemImpacts;
import net.minecraft.world.InteractionHand;
import dev.lazurite.dropz.pickup.ServerPickup;
import dev.lazurite.dropz.throwing.ServerThrowing;
import dev.lazurite.dropz.util.Config;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.IdentityHashMap;
import java.util.Map;

public final class DropzNetwork {
    private static final Map<ServerPlayer, Config.Gameplay> SENT_RULES = new IdentityHashMap<>();
    private static Config.Gameplay serverRules;
    private static boolean specialItemPhysics;
    private static boolean itemStatusEffects;
    private static int impactRules;
    private static final Config.Extensions LEGACY_EXTENSIONS = new Config.Extensions(false, false, false, 1, false, false, false, false, 1.2f);
    private static Config.Extensions extensionRules = LEGACY_EXTENSIONS;
    private static java.util.function.Consumer<ChargeLevel> chargeFeedback = ignored -> {};

    private DropzNetwork() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1").optional();
        ItemEffectNetworking.register(registrar);
        registrar.playToClient(ExtensionRules.TYPE, ExtensionRules.CODEC, (payload, context) -> extensionRules = payload.settings());
        EmbeddedArrowNetworking.register(registrar);
        registrar.playToClient(ImpactRules.TYPE, ImpactRules.CODEC, (payload, context) -> impactRules = payload.flags());
        registrar.playToClient(ItemEffectRules.TYPE, ItemEffectRules.CODEC, (payload, context) -> itemStatusEffects = payload.enabled());
        registrar.playToClient(Dropz.Capability.TYPE, Dropz.Capability.CODEC, (payload, context) -> {});
        registrar.playToClient(Rules.TYPE, Rules.CODEC, (payload, context) -> serverRules = payload.settings());
        registrar.playToClient(ItemPhysics.TYPE, ItemPhysics.CODEC, (payload, context) -> specialItemPhysics = payload.enabled());
        registrar.playToClient(ChargeLevel.TYPE, ChargeLevel.CODEC, (payload, context) -> chargeFeedback.accept(payload));
        registrar.playToServer(ThrowAction.TYPE, ThrowAction.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                ServerThrowing.handle(player, payload);
            }
        });
        registrar.playToServer(PickupPreference.TYPE, PickupPreference.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                ServerPickup.setPreference(player, payload.mode());
            }
        });
        registrar.playToServer(LegacyPickupPreference.TYPE, LegacyPickupPreference.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                ServerPickup.setPreference(player, payload.mode().forLegacyServer());
            }
        });
        registrar.playToServer(PhysicalAction.TYPE, PhysicalAction.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) ItemImpacts.handle(player, payload);
        });
        registrar.playToServer(PickupRequest.TYPE, PickupRequest.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                ServerPickup.request(player, payload.entityId());
            }
        });
    }

    public static void registerEvents() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(DropzNetwork::playerTick);
        bus.addListener(DropzNetwork::logout);
        bus.addListener(ItemEffectNetworking::startTracking);
        bus.addListener(DropzNetwork::clonePlayer);
    }

    public static void onChargeLevel(java.util.function.Consumer<ChargeLevel> handler) {
        chargeFeedback = handler;
    }

    public static Config.Gameplay serverRules() {
        return serverRules;
    }

    public static boolean specialItemPhysics() {
        return specialItemPhysics;
    }

    public static boolean itemStatusEffects() {
        return itemStatusEffects;
    }

    public static boolean projectileInterception() { return (impactRules & 1) != 0; }

    public static boolean redstoneInteractions() { return (impactRules & 2) != 0; }

    public static Config.Extensions extensionRules() { return extensionRules; }

    public static void clearServerRules() {
        extensionRules = LEGACY_EXTENSIONS;
        serverRules = null;
        specialItemPhysics = false;
        itemStatusEffects = false;
        impactRules = 0;
    }

    private static void playerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isFakePlayer() || player.connection == null
                || !player.connection.hasChannel(Rules.TYPE)) {
            return;
        }
        var rules = Config.gameplay();
        if (SENT_RULES.get(player) != rules) {
            SENT_RULES.put(player, rules);
            PacketDistributor.sendToPlayer(player, new Rules(rules));
            if (player.connection.hasChannel(ExtensionRules.TYPE)) {
                PacketDistributor.sendToPlayer(player, new ExtensionRules(rules.extensions()));
            }
            if (player.connection.hasChannel(ImpactRules.TYPE)) {
                PacketDistributor.sendToPlayer(player, new ImpactRules((rules.projectileInterception() ? 1 : 0) | (rules.redstoneInteractions() ? 2 : 0)));
            }
            if (player.connection.hasChannel(ItemEffectRules.TYPE)) {
                PacketDistributor.sendToPlayer(player, new ItemEffectRules(rules.itemStatusEffects()));
            }
            if (player.connection.hasChannel(ItemPhysics.TYPE)) {
                PacketDistributor.sendToPlayer(player, new ItemPhysics(rules.specialItemPhysics()));
            }
        }
    }

    private static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        SENT_RULES.remove(event.getEntity());
    }

    private static void clonePlayer(PlayerEvent.Clone event) {
        SENT_RULES.remove(event.getOriginal());
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Dropz.MODID, path);
    }

    public record ChargeLevel(int sequence, int level) implements CustomPacketPayload {
        public static final Type<ChargeLevel> TYPE = new Type<>(id("charge_level"));
        public static final StreamCodec<FriendlyByteBuf, ChargeLevel> CODEC = StreamCodec.of(
                (buf, value) -> { buf.writeVarInt(value.sequence()); buf.writeByte(value.level()); },
                buf -> new ChargeLevel(buf.readVarInt(), buf.readUnsignedByte()));

        @Override
        public Type<ChargeLevel> type() {
            return TYPE;
        }
    }

    public record ThrowAction(Action action, int sequence, int slot, boolean wholeStack, int level) implements CustomPacketPayload {
        public static final Type<ThrowAction> TYPE = new Type<>(id("charged_throw"));
        public static final StreamCodec<FriendlyByteBuf, ThrowAction> CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeEnum(value.action());
                    buf.writeVarInt(value.sequence());
                    buf.writeByte(value.slot());
                    buf.writeBoolean(value.wholeStack());
                    buf.writeByte(value.level());
                },
                buf -> new ThrowAction(buf.readEnum(Action.class), buf.readVarInt(), buf.readByte(), buf.readBoolean(), buf.readUnsignedByte()));

        @Override
        public Type<ThrowAction> type() {
            return TYPE;
        }

        public enum Action { BEGIN, RELEASE, CANCEL }
    }

    public record PickupPreference(PickupMode mode) implements CustomPacketPayload {
        public static final Type<PickupPreference> TYPE = new Type<>(id("pickup_preference_v2"));
        public static final StreamCodec<FriendlyByteBuf, PickupPreference> CODEC = StreamCodec.of(
                (buf, value) -> buf.writeUtf(value.mode().id(), 32), buf -> new PickupPreference(PickupMode.fromId(buf.readUtf(32))));

        @Override
        public Type<PickupPreference> type() {
            return TYPE;
        }
    }

    public record LegacyPickupPreference(PickupMode mode) implements CustomPacketPayload {
        public static final Type<LegacyPickupPreference> TYPE = new Type<>(id("pickup_preference"));
        public static final StreamCodec<FriendlyByteBuf, LegacyPickupPreference> CODEC = StreamCodec.of(
                (buf, value) -> buf.writeEnum(value.mode().forLegacyServer()),
                buf -> new LegacyPickupPreference(buf.readEnum(PickupMode.class)));

        @Override
        public Type<LegacyPickupPreference> type() {
            return TYPE;
        }
    }

    public record PhysicalAction(Action action, int entityId, InteractionHand hand) implements CustomPacketPayload {
        public static final Type<PhysicalAction> TYPE = new Type<>(id("physical_item_action"));
        public static final StreamCodec<FriendlyByteBuf, PhysicalAction> CODEC = StreamCodec.of(
                (buf, value) -> {
                    buf.writeEnum(value.action());
                    buf.writeVarInt(value.entityId());
                    buf.writeEnum(value.hand());
                },
                buf -> new PhysicalAction(buf.readEnum(Action.class), buf.readVarInt(), buf.readEnum(InteractionHand.class)));

        @Override
        public Type<PhysicalAction> type() { return TYPE; }

        public enum Action { PUNCH, LEASH }
    }

    public record PickupRequest(int entityId) implements CustomPacketPayload {
        public static final Type<PickupRequest> TYPE = new Type<>(id("pickup_request"));
        public static final StreamCodec<FriendlyByteBuf, PickupRequest> CODEC = StreamCodec.of(
                (buf, value) -> buf.writeVarInt(value.entityId()), buf -> new PickupRequest(buf.readVarInt()));

        @Override
        public Type<PickupRequest> type() {
            return TYPE;
        }
    }

    public record ExtensionRules(Config.Extensions settings) implements CustomPacketPayload {
        public static final Type<ExtensionRules> TYPE = new Type<>(id("extended_physics_rules"));
        public static final StreamCodec<FriendlyByteBuf, ExtensionRules> CODEC = StreamCodec.of(
                (buf, payload) -> {
                    var settings = payload.settings();
                    buf.writeBoolean(settings.variableItemMass());
                    buf.writeBoolean(settings.massBasedWaterBuoyancy());
                    buf.writeBoolean(settings.massBasedLavaBuoyancy());
                    buf.writeFloat(settings.slowMotionSpeed());
                    buf.writeBoolean(settings.thrownItemKnockback());
                    buf.writeBoolean(settings.itemPunching());
                    buf.writeBoolean(settings.itemLeashing());
                    buf.writeBoolean(settings.dispenserLaunching());
                    buf.writeFloat(settings.dispenserLaunchStrength());
                },
                buf -> new ExtensionRules(new Config.Extensions(buf.readBoolean(), buf.readBoolean(), buf.readBoolean(),
                        buf.readFloat(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readFloat())));

        @Override
        public Type<ExtensionRules> type() {
            return TYPE;
        }
    }

    public record ImpactRules(int flags) implements CustomPacketPayload {
        public static final Type<ImpactRules> TYPE = new Type<>(id("impact_rules"));
        public static final StreamCodec<FriendlyByteBuf, ImpactRules> CODEC = StreamCodec.of(
                (buf, value) -> buf.writeByte(value.flags()), buf -> new ImpactRules(buf.readUnsignedByte()));

        @Override
        public Type<ImpactRules> type() {
            return TYPE;
        }
    }

    public record ItemEffectRules(boolean enabled) implements CustomPacketPayload {
        public static final Type<ItemEffectRules> TYPE = new Type<>(id("item_effect_rules"));
        public static final StreamCodec<FriendlyByteBuf, ItemEffectRules> CODEC = StreamCodec.of(
                (buf, value) -> buf.writeBoolean(value.enabled()), buf -> new ItemEffectRules(buf.readBoolean()));

        @Override
        public Type<ItemEffectRules> type() {
            return TYPE;
        }
    }

    public record ItemPhysics(boolean enabled) implements CustomPacketPayload {
        public static final Type<ItemPhysics> TYPE = new Type<>(id("special_item_physics"));
        public static final StreamCodec<FriendlyByteBuf, ItemPhysics> CODEC = StreamCodec.of(
                (buf, value) -> buf.writeBoolean(value.enabled()), buf -> new ItemPhysics(buf.readBoolean()));

        @Override
        public Type<ItemPhysics> type() {
            return TYPE;
        }
    }

    public record Rules(Config.Gameplay settings) implements CustomPacketPayload {
        public static final Type<Rules> TYPE = new Type<>(id("gameplay_rules_v2"));
        public static final StreamCodec<FriendlyByteBuf, Rules> CODEC = StreamCodec.of(
                (buf, payload) -> {
                    var settings = payload.settings();
                    buf.writeFloat(settings.normalDropStrength());
                    buf.writeBoolean(settings.enableSneakingThrows());
                    buf.writeBoolean(settings.enableChargedThrowing());
                    buf.writeVarInt(settings.chargeTickInterval());
                    buf.writeBoolean(settings.doItemCombination());
                    buf.writeBoolean(settings.doBuoyancy());
                    buf.writeBoolean(settings.allowPersonalPickupModes());
                    buf.writeBoolean(settings.enableEntityInteractions());
                    buf.writeBoolean(settings.enableProjectileInteractions());
                },
                buf -> new Rules(new Config.Gameplay(buf.readFloat(), buf.readBoolean(), buf.readBoolean(), buf.readVarInt(),
                        buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean())));

        @Override
        public Type<Rules> type() {
            return TYPE;
        }
    }
}
