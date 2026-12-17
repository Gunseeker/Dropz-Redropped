package dev.lazurite.dropz.mixin.common;

import dev.lazurite.dropz.physics.ProjectileInteractions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Predicate;

@Mixin(ProjectileUtil.class)
abstract class ProjectileSweepMixin {
    @Inject(method = "getHitResultOnMoveVector(Lnet/minecraft/world/entity/Entity;Ljava/util/function/Predicate;)Lnet/minecraft/world/phys/HitResult;",
            at = @At("RETURN"), cancellable = true)
    private static void dropz$choosePhysicalItem(Entity entity, Predicate<Entity> predicate, CallbackInfoReturnable<HitResult> callback) {
        if (entity instanceof Projectile projectile) {
            var start = projectile.position();
            var hit = ProjectileInteractions.interception(projectile, start, start.add(projectile.getDeltaMovement()), callback.getReturnValue());
            if (hit != null) {
                callback.setReturnValue(hit);
            }
        }
    }
}
