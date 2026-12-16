package dev.lazurite.dropz.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.lazurite.dropz.throwing.ClientThrowing;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    @WrapOperation(method = "handleKeybinds", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;consumeClick()Z"))
    private boolean dropz$consumeDropClick(KeyMapping mapping, Operation<Boolean> consume) {
        var client = (Minecraft) (Object) this;
        boolean clicked = consume.call(mapping);
        if (clicked && mapping == client.options.keyDrop && ClientThrowing.handleDropClick(client)) {
            while (consume.call(mapping)) {
                // Discard queued key repeats while a single throw is charging.
            }
            return false;
        }
        return clicked;
    }

    @Inject(method = "setScreen", at = @At("HEAD"))
    private void dropz$cancelChargeOnScreen(Screen screen, CallbackInfo callback) {
        if (screen != null) {
            ClientThrowing.cancel((Minecraft) (Object) this);
        }
    }
}
