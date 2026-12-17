package dev.lazurite.dropz.network;

import dev.lazurite.dropz.Dropz;
import dev.lazurite.dropz.effect.ItemEffectAccess;
import dev.lazurite.dropz.effect.ItemEffects;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class ItemEffectNetworking {
    private ItemEffectNetworking() {}

    static void register(PayloadRegistrar registrar) {
        registrar.playToClient(Appearance.TYPE, Appearance.CODEC, (payload, context) -> {
            if (context.player().level().isClientSide()
                    && context.player().level().getEntity(payload.entityId()) instanceof ItemEntity item) {
                ItemEffects.updateAppearance(item, payload.flags(), payload.color());
            }
        });
    }

    public static void broadcast(ItemEntity item, int flags, int color) {
        if (item.level() instanceof ServerLevel level && level.getEntity(item.getId()) == item) {
            var payload = new Appearance(item.getId(), flags, color);
            for (var player : level.getChunkSource().chunkMap.getPlayers(item.chunkPosition(), false)) {
                send(player, payload);
            }
        }
    }

    static void startTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getTarget() instanceof ItemEntity item) {
            ItemEffects.tick(item);
            var access = (ItemEffectAccess) item;
            if (access.dropz$getEffectState() != null) {
                send(player, new Appearance(item.getId(), access.dropz$getEffectFlags(), access.dropz$getEffectColor()));
            }
        }
    }

    private static void send(ServerPlayer player, Appearance payload) {
        if (!player.isFakePlayer() && player.connection != null && player.connection.hasChannel(Appearance.TYPE)) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    public record Appearance(int entityId, int flags, int color) implements CustomPacketPayload {
        static final Type<Appearance> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Dropz.MODID, "item_effects"));
        static final StreamCodec<RegistryFriendlyByteBuf, Appearance> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Appearance::entityId, ByteBufCodecs.VAR_INT, Appearance::flags,
                ByteBufCodecs.INT, Appearance::color, Appearance::new);

        @Override
        public Type<Appearance> type() {
            return TYPE;
        }
    }
}
