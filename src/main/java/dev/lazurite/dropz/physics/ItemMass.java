package dev.lazurite.dropz.physics;

import dev.lazurite.dropz.util.Config;
import dev.lazurite.rayon.impl.bullet.collision.body.EntityRigidBody;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** One mass classification per item type, independent of components and stack count. */
public enum ItemMass {
    VERY_HEAVY("very_heavy", 4),
    HEAVY("heavy", 2),
    LIGHT("light", 0.5f),
    VERY_LIGHT("very_light", 0.25f),
    NORMAL(null, 1);

    public static final float BASE_MASS = 2.5f;
    private static final ItemMass[] BY_PRIORITY = values();
    private static final Map<Holder<Item>, ItemMass> CACHE = new ConcurrentHashMap<>();
    private final TagKey<Item> tag;
    private final float multiplier;

    ItemMass(String path, float multiplier) {
        tag = path == null ? null : TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("dropz", path));
        this.multiplier = multiplier;
    }

    public static ItemMass forStack(ItemStack stack, boolean enabled) {
        return enabled ? CACHE.computeIfAbsent(stack.getItemHolder(), ItemMass::resolve) : NORMAL;
    }

    private static ItemMass resolve(Holder<Item> item) {
        for (var mass : BY_PRIORITY) {
            if (mass.tag != null && item.is(mass.tag)) return mass;
        }
        return NORMAL;
    }

    static void invalidateTags() {
        CACHE.clear();
    }

    public void applyEnvironment(EntityRigidBody body, Config.Extensions settings, ItemPhysicsMaterial material) {
        float fluidResponse = (float) (1 / Math.sqrt(multiplier));
        float ordinaryVolume = mass() / 550f;
        // A fixed displacement reference gives Heavy and Very Heavy items the intended sink/float split.
        body.setWaterDisplacementVolume(settings.massBasedWaterBuoyancy() ? BASE_MASS / 550f : ordinaryVolume);
        body.setFluidResponse(fluidResponse, settings.massBasedLavaBuoyancy() ? BASE_MASS / 550f : ordinaryVolume,
                this != VERY_HEAVY);
        float lightDrag = 0.20f * Math.max(0, 1 / multiplier - 1);
        if (material.has(ItemPhysicsMaterial.FLUTTERING)) lightDrag += 0.30f * Math.max(0, fluidResponse - 1);
        body.setAirResponse(lightDrag, 1, Math.min(1, fluidResponse * 0.5f));
        body.setTimeScale(material.has(ItemPhysicsMaterial.SLOW_MOTION) ? settings.slowMotionSpeed() : 1);
    }

    public float multiplier() {
        return multiplier;
    }

    public float mass() {
        return BASE_MASS * multiplier;
    }
}
