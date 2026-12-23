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
    private static final Config.Extensions PENDING_RULES = new Config.Extensions(false, false, false, 1, false, false, false, false, 1.2f);
    private static java.util.function.Consumer<ChargeLevel> chargeFeedback = ignored -> {};

    private DropzNetwork() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("2").optional();
        ItemEffectNetworking.register(registrar);
        EmbeddedArrowNetworking.register(registrar);
        registrar.playToClient(Dropz.Capability.TYPE, Dropz.Capability.CODEC, (payload, context) -> {});
        registrar.playToClient(Rules.TYPE, Rules.CODEC, (payload, context) -> serverRules = payload.settings());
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
        return serverRules != null && serverRules.specialItemPhysics();
    }

    public static Config.Extensions extensionRules() {
        return serverRules == null ? PENDING_RULES : serverRules.extensions();
    }

    public static void clearServerRules() {
        serverRules = null;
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
        public static final Type<PickupPreference> TYPE = new Type<>(id("pickup_preference"));
        public static final StreamCodec<FriendlyByteBuf, PickupPreference> CODEC = StreamCodec.of(
                (buf, value) -> buf.writeUtf(value.mode().id(), 32), buf -> new PickupPreference(PickupMode.fromId(buf.readUtf(32))));

        @Override
        public Type<PickupPreference> type() {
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

    public record Rules(Config.Gameplay settings) implements CustomPacketPayload {
        public static final Type<Rules> TYPE = new Type<>(id("gameplay_rules"));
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
                    buf.writeBoolean(settings.specialItemPhysics());
                    buf.writeBoolean(settings.itemStatusEffects());
                    buf.writeBoolean(settings.projectileInterception());
                    buf.writeBoolean(settings.redstoneInteractions());
                    var extensions = settings.extensions();
                    buf.writeBoolean(extensions.variableItemMass());
                    buf.writeBoolean(extensions.massBasedWaterBuoyancy());
                    buf.writeBoolean(extensions.massBasedLavaBuoyancy());
                    buf.writeFloat(extensions.slowMotionSpeed());
                    buf.writeBoolean(extensions.thrownItemKnockback());
                    buf.writeBoolean(extensions.itemPunching());
                    buf.writeBoolean(extensions.itemLeashing());
                    buf.writeBoolean(extensions.dispenserLaunching());
                    buf.writeFloat(extensions.dispenserLaunchStrength());
                },
                buf -> new Rules(new Config.Gameplay(buf.readFloat(), buf.readBoolean(), buf.readBoolean(), buf.readVarInt(),
                        buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(),
                        buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(),
                        new Config.Extensions(buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readFloat(),
                                buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readFloat()))));

        @Override
        public Type<Rules> type() {
            return TYPE;
        }
    }
}
