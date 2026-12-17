package dev.lazurite.dropz.physics;

import dev.lazurite.dropz.Dropz;
import dev.lazurite.rayon.impl.bullet.collision.body.ElementRigidBody;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Profiles for dropped items. Placed blocks use Rayon's terrain materials. */
public enum ItemPhysicsMaterial {
    ORDINARY(null, 1, 0, 0),
    SLIPPERY("slippery", 0.15f, 0, 0),
    EXTRA_SLIPPERY("extra_slippery", 0.075f, 0, 0),
    ELASTIC("elastic", 1, 0.9f, 0),
    BOUNCY("bouncy", 1, 0.37f, 0),
    SLOW_FALLING("slow_falling", 1, 0, 0.5f),
    FEATHERWEIGHT("featherweight", 1, 0, 1.25f);

    private static final ItemPhysicsMaterial[] PROFILES = values();

    private final TagKey<Item> items;
    private final float friction;
    private final float impactRestitution;
    private final float downwardAirResistance;

    ItemPhysicsMaterial(String tag, float friction, float impactRestitution, float downwardAirResistance) {
        items = tag == null ? null : TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(Dropz.MODID, tag));
        this.friction = friction;
        this.impactRestitution = impactRestitution;
        this.downwardAirResistance = downwardAirResistance;
    }

    public static ItemPhysicsMaterial forStack(ItemStack stack, boolean enabled) {
        if (enabled) {
            for (var material : PROFILES) {
                if (material.items != null && stack.is(material.items)) {
                    return material;
                }
            }
        }
        return ORDINARY;
    }

    public void apply(ElementRigidBody body) {
        body.setFriction(friction);
        body.setContactRestitution(impactRestitution);
        body.setDownwardAirResistance(downwardAirResistance);
    }
}
