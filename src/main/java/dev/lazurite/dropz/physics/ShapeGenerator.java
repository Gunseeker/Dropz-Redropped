package dev.lazurite.dropz.physics;

import com.jme3.bounding.BoundingBox;
import dev.lazurite.rayon.api.model.ModelPattern;
import dev.lazurite.rayon.impl.bullet.math.Convert;
import dev.lazurite.rayon.impl.model.ModelPatterns;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import java.util.function.Function;

public final class ShapeGenerator {
    private static Function<ItemStack, ModelPattern> clientCapture = stack -> null;

    private ShapeGenerator() {}

    public static void setClientCapture(Function<ItemStack, ModelPattern> capture) {
        clientCapture = capture;
    }

    public static ModelPattern getPattern(Level level, ItemStack stack) {
        return level.isClientSide() ? clientCapture.apply(stack) : ModelPatterns.getItem(level, stack.getItem());
    }

    public static BoundingBox flatItemBounds() {
        return Convert.toBullet(new AABB(-0.2, -0.2, -0.0125, 0.2, 0.2, 0.0125));
    }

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
        box.setXExtent(Math.max(0.002f, 0.9f * box.getXExtent()));
        box.setYExtent(Math.max(0.002f, 0.9f * box.getYExtent()));
        box.setZExtent(Math.max(0.002f, 0.9f * box.getZExtent()));
        return box;
    }
}

