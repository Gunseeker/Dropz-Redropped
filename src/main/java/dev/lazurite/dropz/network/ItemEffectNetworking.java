package dev.lazurite.dropz.network;

import dev.lazurite.dropz.Dropz;
import dev.lazurite.dropz.effect.ItemEffectAccess;
import dev.lazurite.dropz.effect.ItemEffects;
import dev.lazurite.rayon.impl.event.ServerEventHandler;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.UUID;

public final class ItemEffectNetworking {
    private ItemEffectNetworking() {}

    static void register(PayloadRegistrar registrar) {
        registrar.playToClient(Appearance.TYPE, Appearance.CODEC, (payload, context) -> {
            if (context.player().level().getEntity(payload.entityId()) instanceof ItemEntity item
                    && item.getUUID().equals(payload.uuid())) {
                ItemEffects.updateAppearance(item, payload.flags(), payload.color());
            }
        });
        registrar.playToClient(LegacyAppearance.TYPE, LegacyAppearance.CODEC, (payload, context) -> {
            if (context.player().level().getEntity(payload.entityId()) instanceof ItemEntity item) {
                ItemEffects.updateAppearance(item, payload.flags(), payload.color());
            }
        });
    }

    public static void broadcast(ItemEntity item, int flags, int color) {
        var payload = new Appearance(item.getId(), item.getUUID(), flags, color);
        ServerEventHandler.forTrackingPlayers(item, player -> send(player, payload));
    }

    static void startTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getTarget() instanceof ItemEntity item) {
            EmbeddedArrowNetworking.startTracking(player, item);
            ItemEffects.tick(item);
            var access = (ItemEffectAccess) item;
            if (access.dropz$getEffectState() != null) {
                send(player, new Appearance(item.getId(), item.getUUID(), access.dropz$getEffectFlags(), access.dropz$getEffectColor()));
            }
        }
    }

    private static void send(ServerPlayer player, Appearance payload) {
        if (player.isFakePlayer() || player.connection == null) {
            return;
        }
        if (player.connection.hasChannel(Appearance.TYPE)) {
            PacketDistributor.sendToPlayer(player, payload);
        } else if (player.connection.hasChannel(LegacyAppearance.TYPE)) {
            PacketDistributor.sendToPlayer(player, new LegacyAppearance(payload.entityId(), payload.flags(), payload.color()));
        }
    }

    private record Appearance(int entityId, UUID uuid, int flags, int color) implements CustomPacketPayload {
        static final Type<Appearance> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Dropz.MODID, "item_appearance"));
        static final StreamCodec<RegistryFriendlyByteBuf, Appearance> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Appearance::entityId, UUIDUtil.STREAM_CODEC, Appearance::uuid,
                ByteBufCodecs.VAR_INT, Appearance::flags, ByteBufCodecs.INT, Appearance::color, Appearance::new);

        @Override
        public Type<Appearance> type() {
            return TYPE;
        }
    }

    private record LegacyAppearance(int entityId, int flags, int color) implements CustomPacketPayload {
        static final Type<LegacyAppearance> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Dropz.MODID, "item_effects"));
        static final StreamCodec<RegistryFriendlyByteBuf, LegacyAppearance> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, LegacyAppearance::entityId, ByteBufCodecs.VAR_INT, LegacyAppearance::flags,
                ByteBufCodecs.INT, LegacyAppearance::color, LegacyAppearance::new);

        @Override
        public Type<LegacyAppearance> type() {
            return TYPE;
        }
    }
}
