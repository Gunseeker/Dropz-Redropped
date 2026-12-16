package dev.lazurite.dropz.throwing;

import net.minecraft.world.phys.Vec3;

public final class ThrowStrength {
    public static final int LEVELS = 5;
    public static final int IMMEDIATE_LEVEL = 4;
    private static final double BLOCKS_PER_TICK_TO_METERS_PER_SECOND = 20;
    // Vanilla's item gravity is stronger than Bullet's. Scale its launch vector
    // to preserve the distance with a horizontal aim and a normal release height.
    private static final double NORMAL_SPEED_SCALE = 0.72;

    private ThrowStrength() {}

    public static int levelAt(long ticks, int interval) {
        return 1 + (int) Math.min(LEVELS - 1, Math.max(0, ticks) / interval);
    }

    public static float speed(int level) {
        if (level < 1 || level > LEVELS) {
            throw new IllegalArgumentException("Invalid throw level " + level);
        }
        return 4f * level;
    }

    public static Vec3 normalVelocity(Vec3 vanilla, float multiplier) {
        return vanilla.scale(BLOCKS_PER_TICK_TO_METERS_PER_SECOND * NORMAL_SPEED_SCALE * multiplier);
    }
}
