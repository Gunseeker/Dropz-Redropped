package dev.lazurite.dropz.mixin.client;

import dev.lazurite.rayon.impl.Rayon;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
abstract class EntityDistanceMixin {
    @Inject(method = "shouldRenderAtSqrDistance", at = @At("HEAD"), cancellable = true)
    private void dropz$renderPhysicsItems(double distanceSquared, CallbackInfoReturnable<Boolean> callback) {
        if ((Object) this instanceof ItemEntity item && Rayon.isSimulated(item)) {
            callback.setReturnValue(true);
        }
    }
}

