package dev.lazurite.dropz.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.lazurite.dropz.throwing.ClientThrowing;
import dev.lazurite.dropz.throwing.ThrowStrength;
import dev.lazurite.dropz.util.ClientConfig;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
abstract class GuiMixin {
    @ModifyExpressionValue(method = "renderCrosshair",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/OptionInstance;get()Ljava/lang/Object;"))
    private Object dropz$replaceAttackIndicator(Object value) {
        return value == AttackIndicatorStatus.CROSSHAIR && dropz$showCharge() ? AttackIndicatorStatus.OFF : value;
    }

    @Inject(method = "renderCrosshair", at = @At("TAIL"))
    private void dropz$renderCharge(GuiGraphics graphics, DeltaTracker tracker, CallbackInfo callback) {
        if (!dropz$showCharge()) {
            return;
        }
        int width = ThrowStrength.LEVELS * 4 - 1;
        int x = (graphics.guiWidth() - width) / 2;
        int y = graphics.guiHeight() / 2 + 9;
        graphics.fill(x - 1, y - 1, x + width + 1, y + 4, 0xA0202020);
        for (int index = 0; index < ThrowStrength.LEVELS; index++) {
            int left = x + index * 4;
            graphics.fill(left, y, left + 3, y + 3, index < ClientThrowing.level() ? 0xFFF4EDDA : 0xAA65615A);
        }
    }

    private static boolean dropz$showCharge() {
        var client = Minecraft.getInstance();
        return ClientThrowing.level() > 0 && ClientConfig.preferences().showChargeIndicator()
                && !client.options.hideGui && client.options.getCameraType().isFirstPerson() && client.screen == null;
    }
}
