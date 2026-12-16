package dev.lazurite.dropz.mixin.common;

import dev.lazurite.dropz.throwing.ServerThrowing;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class ServerDropInputMixin {
    @Shadow public ServerPlayer player;

    @Inject(method = "handleSetCarriedItem", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
            target = "Lnet/minecraft/world/entity/player/Inventory;selected:I"))
    private void dropz$cancelChargeWhenSwitchingSlots(ServerboundSetCarriedItemPacket packet, CallbackInfo callback) {
        if (packet.getSlot() != player.getInventory().selected) {
            ServerThrowing.cancel(player);
        }
    }
}
