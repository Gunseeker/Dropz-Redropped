package dev.lazurite.dropz.mixin.client;

import dev.lazurite.dropz.physics.EmbeddedArrows;
import dev.lazurite.dropz.util.ItemStorage;
import dev.lazurite.rayon.impl.Rayon;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
abstract class EntityDistanceMixin {
    @Shadow private static double viewScale;
    @Inject(method = "shouldRenderAtSqrDistance", at = @At("HEAD"), cancellable = true)
    private void dropz$renderPhysicsItems(double distanceSquared, CallbackInfoReturnable<Boolean> callback) {
        if ((Object) this instanceof ItemEntity item && Rayon.isSimulated(item)) {
            var model = ((ItemStorage) item).getBox();
            double size = model == null ? 0.42 : 2 * Math.sqrt(
                    Mth.square(model.getXExtent()) + Mth.square(model.getYExtent()) + Mth.square(model.getZExtent()));
            if (EmbeddedArrows.get(item) != null) {
                size = Math.max(size, 0.85);
            }
            double reach = Math.clamp(Double.isFinite(size) ? size : 0.42, 0.42, 1.5) * 64 * viewScale;
            callback.setReturnValue(distanceSquared < reach * reach);
        }
    }
}

