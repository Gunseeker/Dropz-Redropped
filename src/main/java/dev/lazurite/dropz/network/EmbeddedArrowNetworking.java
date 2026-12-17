package dev.lazurite.dropz.network;

import dev.lazurite.dropz.physics.EmbeddedArrows;
import dev.lazurite.dropz.physics.EmbeddedArrows.Attachment;
import dev.lazurite.rayon.impl.event.ServerEventHandler;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class EmbeddedArrowNetworking {
    private EmbeddedArrowNetworking() {}

    static void register(PayloadRegistrar registrar) {
        registrar.playToClient(State.TYPE, State.CODEC, (payload, context) -> {
            if (context.player().level().getEntity(payload.entityId()) instanceof ItemEntity item
                    && item.getUUID().equals(payload.uuid())) {
                ((EmbeddedArrows.Holder) item).dropz$setArrows(payload.attachments());
            }
        });
    }

    public static void broadcast(ItemEntity item, List<Attachment> attachments) {
        var payload = new State(item.getId(), item.getUUID(), List.copyOf(attachments));
        ServerEventHandler.forTrackingPlayers(item, player -> send(player, payload));
    }

    static void startTracking(ServerPlayer player, ItemEntity item) {
        var attachments = EmbeddedArrows.get(item);
        if (attachments != null) {
            send(player, new State(item.getId(), item.getUUID(), List.copyOf(attachments)));
        }
    }

    private static void send(ServerPlayer player, State payload) {
        if (!player.isFakePlayer() && player.connection != null && player.connection.hasChannel(State.TYPE)) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    private record State(int entityId, UUID uuid, List<Attachment> attachments) implements CustomPacketPayload {
        private static final Type<State> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("dropz", "embedded_arrows"));
        private static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.of(
                (buf, message) -> {
                    buf.writeVarInt(message.entityId());
                    buf.writeUUID(message.uuid());
                    buf.writeByte(message.attachments().size());
                    for (var arrow : message.attachments()) {
                        ItemStack.STREAM_CODEC.encode(buf, arrow.stack());
                        write(buf, arrow.contact());
                        write(buf, arrow.direction());
                    }
                },
                buf -> {
                    int entityId = buf.readVarInt();
                    var uuid = buf.readUUID();
                    int size = buf.readUnsignedByte();
                    if (size > EmbeddedArrows.LIMIT) {
                        throw new DecoderException("Too many embedded arrows");
                    }
                    var attached = new ArrayList<Attachment>(size);
                    for (int i = 0; i < size; i++) {
                        var arrow = new Attachment(ItemStack.STREAM_CODEC.decode(buf), false, read(buf), read(buf));
                        if (!arrow.valid()) {
                            throw new DecoderException("Invalid embedded arrow transform");
                        }
                        attached.add(arrow);
                    }
                    return new State(entityId, uuid, List.copyOf(attached));
                });

        @Override
        public Type<State> type() {
            return TYPE;
        }

        private static void write(RegistryFriendlyByteBuf buf, Vec3 vec) {
            buf.writeFloat((float) vec.x);
            buf.writeFloat((float) vec.y);
            buf.writeFloat((float) vec.z);
        }

        private static Vec3 read(RegistryFriendlyByteBuf buf) {
            return new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat());
        }
    }
}
