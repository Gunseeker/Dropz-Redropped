package dev.lazurite.dropz.physics;

import com.jme3.bounding.BoundingBox;
import com.jme3.math.Vector3f;
import dev.lazurite.rayon.api.model.ModelPattern;
import dev.lazurite.rayon.impl.bullet.collision.body.shape.MinecraftShape;
import dev.lazurite.rayon.impl.bullet.math.Convert;
import dev.lazurite.rayon.impl.model.ModelPatterns;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import java.util.function.Function;

public final class ShapeGenerator {
    private static final float MIN_HALF_EXTENT = 0.006f;
    private static final float MAX_HALF_EXTENT = 1f;
    private static Function<ItemStack, ModelPattern> clientCapture = stack -> null;

    private ShapeGenerator() {}

    public static void setClientCapture(Function<ItemStack, ModelPattern> capture) {
        clientCapture = capture;
    }

    public static ModelPattern getPattern(Level level, ItemStack stack) {
        return level.isClientSide() ? clientCapture.apply(stack) : ModelPatterns.getItem(level, stack.getItem());
    }

    public static MinecraftShape.Box shape(ItemStack stack, BoundingBox modelBounds) {
        if (modelBounds != null) {
            return MinecraftShape.box(modelBounds);
        }
        var halfExtents = stack.getItem() instanceof BlockItem
                ? new Vector3f(0.125f, 0.125f, 0.125f) : new Vector3f(0.2f, 0.2f, 0.0125f);
        return MinecraftShape.box(new BoundingBox(Vector3f.ZERO, halfExtents.x, halfExtents.y, halfExtents.z));
    }

    /** The captured ground-model bounds, with only the collider's minimum thickness added. */
    public static BoundingBox bounds(ModelPattern pattern) {
        if (pattern == null || pattern.quads().isEmpty()) {
            return null;
        }

        double minX = Double.POSITIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        double maxZ = Double.NEGATIVE_INFINITY;
        for (var quad : pattern.quads()) {
            for (var point : quad.getPoints()) {
                minX = Math.min(minX, point.x);
                minY = Math.min(minY, point.y);
                minZ = Math.min(minZ, point.z);
                maxX = Math.max(maxX, point.x);
                maxY = Math.max(maxY, point.y);
                maxZ = Math.max(maxZ, point.z);
            }
        }

        var box = Convert.toBullet(new AABB(minX, minY, minZ, maxX, maxY, maxZ));
        var extent = box.getExtent(new Vector3f());
        var center = box.getCenter(new Vector3f());
        int nonZeroAxes = (extent.x >= 0.001f ? 1 : 0) + (extent.y >= 0.001f ? 1 : 0) + (extent.z >= 0.001f ? 1 : 0);
        if (!Vector3f.isValidVector(center) || !Vector3f.isValidVector(extent) || nonZeroAxes < 2
                || extent.x > MAX_HALF_EXTENT || extent.y > MAX_HALF_EXTENT || extent.z > MAX_HALF_EXTENT) {
            return null;
        }
        box.setXExtent(Math.max(MIN_HALF_EXTENT, extent.x));
        box.setYExtent(Math.max(MIN_HALF_EXTENT, extent.y));
        box.setZExtent(Math.max(MIN_HALF_EXTENT, extent.z));
        return box;
    }
}
