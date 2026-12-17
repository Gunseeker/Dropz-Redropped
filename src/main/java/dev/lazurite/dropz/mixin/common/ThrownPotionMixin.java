package dev.lazurite.dropz.mixin.common;

import dev.lazurite.dropz.effect.ItemEffectDelivery;
import dev.lazurite.dropz.util.Config;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ThrownPotion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ThrownPotion.class)
abstract class ThrownPotionMixin {
    @Inject(method = "applySplash", at = @At("HEAD"))
    private void dropz$splashItems(Iterable<MobEffectInstance> effects, Entity directHit, CallbackInfo callback) {
        var potion = (ThrownPotion) (Object) this;
        if (!potion.level().isClientSide() && Config.gameplay().itemStatusEffects()) {
            ItemEffectDelivery.splash(potion, directHit, effects);
        }
    }
}
