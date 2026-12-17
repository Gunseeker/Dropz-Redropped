package dev.lazurite.dropz.mixin.common;

import dev.lazurite.dropz.physics.ProjectileInteractions;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractArrow.class)
abstract class ArrowInterceptionMixin {
    @Inject(method = "findHitEntity", at = @At("RETURN"), cancellable = true)
    private void dropz$choosePhysicalItem(Vec3 start, Vec3 terrainLimit, CallbackInfoReturnable<EntityHitResult> callback) {
        var hit = ProjectileInteractions.interception((AbstractArrow) (Object) this, start, terrainLimit, callback.getReturnValue());
        if (hit != null) {
            callback.setReturnValue(hit);
        }
    }
}
