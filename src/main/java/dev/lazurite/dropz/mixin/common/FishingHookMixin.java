package dev.lazurite.dropz.mixin.common;

import dev.lazurite.dropz.physics.ItemLeashes;
import dev.lazurite.dropz.physics.ItemMass;
import dev.lazurite.rayon.api.EntityPhysicsElement;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.FishingHook;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FishingHook.class)
abstract class FishingHookMixin {
    @Inject(method = "pullEntity", at = @At("HEAD"), cancellable = true)
    private void dropz$applyFishingImpulse(Entity target, CallbackInfo callback) {
        var hook = (FishingHook) (Object) this;
        if (hook.level().isClientSide() || !(target instanceof ItemEntity item) || hook.getOwner() == null) return;
        if (ItemLeashes.restricted(item)) {
            callback.cancel();
            return;
        }
        var body = EntityPhysicsElement.get(item).getRigidBody();
        if (body == null || !body.isInWorld()) return;
        var pull = hook.getOwner().position().subtract(hook.position());
        float multiplier = Math.clamp(ItemMass.BASE_MASS / body.getMass(), 0.25f, 2.8f);
        var delta = pull.scale(0.1 * multiplier);
        item.push(delta.x, delta.y, delta.z);
        callback.cancel();
    }
}
