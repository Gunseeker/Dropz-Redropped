package dev.lazurite.dropz.physics;

import com.jme3.math.Vector3f;
import dev.lazurite.dropz.network.DropzNetwork;
import dev.lazurite.dropz.pickup.ItemTargeting;
import dev.lazurite.dropz.util.Config;
import dev.lazurite.rayon.api.EntityPhysicsElement;
import dev.lazurite.rayon.api.event.collision.VanillaImpactEvents;
import dev.lazurite.rayon.impl.bullet.math.Convert;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

public final class ItemImpacts {
    private ItemImpacts() {}

    public interface Holder {
        Intent dropz$intent();
        void dropz$intent(Intent intent);
    }

    public record Intent(UUID launcher, long expires) {}

    public static void markThrown(ItemEntity item, Entity launcher) {
        ((Holder) item).dropz$intent(new Intent(launcher == null ? null : launcher.getUUID(), item.level().getGameTime() + 60));
    }

    public static boolean canReport(ItemEntity item) {
        var intent = ((Holder) item).dropz$intent();
        return intent != null && !item.level().isClientSide() && Config.gameplay().extensions().thrownItemKnockback()
                && item.level().getGameTime() < intent.expires();
    }

    public static void register() {
        VanillaImpactEvents.register((body, targetId, direction, speed, targetMass) -> {
            var space = body.getSpace();
            if (speed < 5f || direction.horizontalDistanceSqr() < 0.04
                    || !(body.getElement().cast() instanceof ItemEntity item)) return;
            var holder = (Holder) item;
            var intent = holder.dropz$intent();
            if (intent == null) return;
            float mass = body.getMass();
            float strength = Math.clamp((speed - 3) * 0.12f * mass / (mass + targetMass), 0, 1.3f);
            if (strength < 0.08f) return;
            space.getWorkerThread().getParentExecutor().execute(() -> {
                if (space.isClosed() || !item.isAlive() || item.level() != space.getLevel()
                        || holder.dropz$intent() != intent || !canReport(item)) return;
                var target = item.level().getEntity(targetId);
                if (target == null || !target.isAlive() || !target.isPushable() || target.isSpectator()
                        || target.getUUID().equals(intent.launcher())) return;
                holder.dropz$intent(null);
                if (target instanceof LivingEntity living) {
                    living.knockback(strength, -direction.x, -direction.z);
                } else {
                    target.push(direction.x * strength, 0.02, direction.z * strength);
                }
            });
        });
    }

    public static void handle(ServerPlayer player, DropzNetwork.PhysicalAction request) {
        if (!player.isAlive() || player.isSpectator() || player.containerMenu != player.inventoryMenu) return;
        var settings = Config.gameplay().extensions();
        if (request.action() == DropzNetwork.PhysicalAction.Action.PUNCH && !settings.itemPunching()
                || request.action() == DropzNetwork.PhysicalAction.Action.LEASH && !settings.itemLeashing()) return;
        var hit = ItemTargeting.find(player);
        if (hit == null || hit.item().getId() != request.entityId()) return;
        var eye = player.getEyePosition();
        if (!player.level().getEntities(player, new AABB(eye, hit.surface()).inflate(0.3),
                entity -> !(entity instanceof ItemEntity) && entity.isPickable() && !entity.isSpectator()
                        && entity.getBoundingBox().inflate(entity.getPickRadius()).clip(eye, hit.surface()).isPresent()).isEmpty()) return;
        if (request.action() == DropzNetwork.PhysicalAction.Action.LEASH) {
            ItemLeashes.interact(player, hit.item(), request.hand());
        } else {
            punch(player, hit);
        }
    }

    private static void punch(ServerPlayer player, ItemTargeting.Hit hit) {
        float charge = player.getAttackStrengthScale(0.5f);
        if (charge < 0.35f) return;
        var body = EntityPhysicsElement.get(hit.item()).getRigidBody();
        if (body == null || !body.isInWorld()) return;
        player.resetAttackStrengthTicker();
        var contact = Convert.toBullet(hit.surface());
        var look = player.getLookAngle();
        double lift = hit.item().onGround() ? Math.max(0.12, look.y + 0.15) : look.y + 0.13;
        var impulse = Convert.toBullet(new Vec3(look.x, lift, look.z).normalize().scale(2.5 + 8 * charge * charge));
        body.getSpace().updateEntityBody(body, live -> {
            var lever = contact.subtract(live.getPhysicsLocation(new Vector3f()));
            if (lever.lengthSquared() > 0.16f) lever.multLocal(0.4f / lever.length());
            live.applyImpulse(impulse.mult(live.getTimeScale()), lever);
            live.activate();
        });
    }
}
