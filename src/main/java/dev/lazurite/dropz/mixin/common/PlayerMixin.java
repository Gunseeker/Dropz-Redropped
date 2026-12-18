package dev.lazurite.dropz.mixin.common;

import com.jme3.math.Vector3f;
import dev.lazurite.dropz.throwing.ServerThrowing;
import dev.lazurite.dropz.physics.ItemImpacts;
import dev.lazurite.dropz.throwing.ThrowStrength;
import dev.lazurite.dropz.util.Config;
import dev.lazurite.rayon.api.EntityPhysicsElement;
import dev.lazurite.rayon.impl.bullet.math.Convert;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
public class PlayerMixin {
    @Inject(method = "drop(Lnet/minecraft/world/item/ItemStack;ZZ)Lnet/minecraft/world/entity/item/ItemEntity;", at = @At("RETURN"))
    private void dropz$throw(ItemStack stack, boolean throwRandomly, boolean retainOwnership, CallbackInfoReturnable<ItemEntity> info) {
        var player = (Player) (Object) this;
        if (player.level().isClientSide() || !player.isAlive() || throwRandomly
                || !(info.getReturnValue() instanceof EntityPhysicsElement element)) {
            return;
        }
        var body = element.getRigidBody();
        if (body == null) {
            return;
        }

        var item = info.getReturnValue();
        int level = ServerThrowing.launchLevel(player);
        var direction = player.getViewVector(1).normalize();
        var velocity = level == 0 ? ThrowStrength.normalVelocity(item.getDeltaMovement(), Config.gameplay().normalDropStrength())
                : direction.scale(ThrowStrength.speed(level));
        if (level > 0) {
            ItemImpacts.markThrown(item, player);
            var position = item.position().add(direction.scale(0.05)).add(0, item.getEyeHeight(), 0);
            item.absMoveTo(position.x, position.y, position.z);
        }
        var random = player.getRandom();
        var rotation = new Quaternionf().rotateXYZ((float) Math.toRadians(random.nextInt(180)),
                (float) Math.toRadians(random.nextInt(180)), (float) Math.toRadians(random.nextInt(180)));
        body.setPhysicsRotation(Convert.toBullet(rotation));
        body.setAngularVelocity(new Vector3f(random.nextInt(8) - 4, random.nextInt(8) - 4, random.nextInt(8) - 4));
        float timeScale = body.getTimeScale();
        body.setAngularVelocity(body.getAngularVelocity(new Vector3f()).multLocal(timeScale));
        body.setLinearVelocity(Convert.toBullet(velocity.scale(timeScale)));
        item.setDeltaMovement(velocity.scale(0.05 * timeScale));
    }
}
