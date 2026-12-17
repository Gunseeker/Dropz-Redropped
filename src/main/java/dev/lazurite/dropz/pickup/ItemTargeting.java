package dev.lazurite.dropz.pickup;

import com.jme3.bounding.BoundingBox;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import dev.lazurite.rayon.api.EntityPhysicsElement;
import dev.lazurite.rayon.impl.bullet.math.Convert;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public final class ItemTargeting {
    private static final double SELECTION_PADDING = 0.045;
    // The supported model box has half extents up to 1 block. Allow for rotation
    // and a small interpolation offset when gathering nearby vanilla entities.
    private static final double SEARCH_PADDING = 2;

    private ItemTargeting() {}

    public static @Nullable Hit find(Player player) {
        var world = player.level();
        double reach = player.entityInteractionRange();
        var start = player.getEyePosition();
        var end = start.add(player.getLookAngle().scale(reach));
        var block = world.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        double limitSquared = block.getType() == HitResult.Type.MISS ? reach * reach : start.distanceToSqr(block.getLocation());
        Hit best = null;
        for (var item : world.getEntitiesOfClass(ItemEntity.class, new AABB(start, end).inflate(SEARCH_PADDING),
                entity -> entity.isAlive() && world.getWorldBorder().isWithinBounds(entity.blockPosition()))) {
            var hit = intersect(item, start, end, SELECTION_PADDING);
            if (hit != null && hit.distanceSquared() < limitSquared
                    && world.clip(new ClipContext(start, hit.surface(), ClipContext.Block.COLLIDER,
                            ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS) {
                best = hit;
                limitSquared = hit.distanceSquared();
            }
        }
        return best;
    }

    /** Intersects a swept point or small projectile radius with the item's physical pose. */
    public static @Nullable Hit intersect(ItemEntity item, Vec3 start, Vec3 end, double padding) {
        var body = EntityPhysicsElement.get(item).getRigidBody();
        if (body == null || !body.isInWorld()) {
            return null;
        }
        var frame = body.getFrame();
        var location = frame.getLocation(new Vector3f(), 1);
        var origin = new Vec3(location.x, location.y, location.z);
        var rotation = Convert.toMinecraft(frame.getRotation(new Quaternion(), 1));
        var inverse = new org.joml.Quaternionf(rotation).conjugate();
        var bounds = Convert.toMinecraft(body.getCollisionShape().boundingBox(Vector3f.ZERO, Quaternion.IDENTITY, new BoundingBox()));
        var selection = bounds.inflate(padding);
        var localStart = rotate(start.subtract(origin), inverse);
        var localEnd = rotate(end.subtract(origin), inverse);
        var point = selection.contains(localStart) ? localStart : selection.clip(localStart, localEnd).orElse(null);
        if (point == null) {
            return null;
        }
        var actual = new Vec3(net.minecraft.util.Mth.clamp(point.x, bounds.minX, bounds.maxX),
                net.minecraft.util.Mth.clamp(point.y, bounds.minY, bounds.maxY),
                net.minecraft.util.Mth.clamp(point.z, bounds.minZ, bounds.maxZ));
        var surface = rotate(actual, rotation).add(origin);
        double entryDistance = localStart.distanceToSqr(point);
        return new Hit(item, start.distanceToSqr(surface), surface, entryDistance);
    }

    private static Vec3 rotate(Vec3 point, org.joml.Quaternionf rotation) {
        var local = rotation.transform(new org.joml.Vector3f((float) point.x, (float) point.y, (float) point.z));
        return new Vec3(local.x, local.y, local.z);
    }

    public record Hit(ItemEntity item, double distanceSquared, Vec3 surface, double entryDistanceSquared) {}
}
