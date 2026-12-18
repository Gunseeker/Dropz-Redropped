package dev.lazurite.dropz.mixin.common;

import dev.lazurite.dropz.physics.ProjectileInteractions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Projectile.class)
abstract class ProjectileInterceptionMixin {
    @Shadow protected abstract void onHit(HitResult hit);

    @Inject(method = "hitTargetOrDeflectSelf", at = @At("HEAD"), cancellable = true)
    private void dropz$resolveInterception(HitResult result, CallbackInfoReturnable<ProjectileDeflection> callback) {
        if (!(result instanceof ProjectileInteractions.ItemHit hit)) {
            return;
        }
        var projectile = (Projectile) (Object) this;
        ProjectileInteractions.resolve(projectile, hit);
        var position = hit.getLocation();
        projectile.setPos(position.x, position.y, position.z);
        projectile.setDeltaMovement(Vec3.ZERO);
        if (projectile instanceof AbstractArrow) {
            projectile.discard();
        } else {
            if (projectile instanceof ShulkerBullet && projectile.level() instanceof ServerLevel level) {
                level.sendParticles(ParticleTypes.EXPLOSION, position.x, position.y, position.z, 2, 0.2, 0.2, 0.2, 0);
                projectile.playSound(SoundEvents.SHULKER_BULLET_HIT, 1, 1);
            }
            // Use native impact removal/egg hatching without invoking damage against the host.
            onHit(projectile instanceof ThrownPotion ? hit : BlockHitResult.miss(position, Direction.UP, BlockPos.containing(position)));
        }
        callback.setReturnValue(ProjectileDeflection.NONE);
    }
}
