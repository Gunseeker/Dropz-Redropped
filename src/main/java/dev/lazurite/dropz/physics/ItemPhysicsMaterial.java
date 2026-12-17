package dev.lazurite.dropz.physics;

import dev.lazurite.dropz.Dropz;
import dev.lazurite.rayon.impl.bullet.collision.body.ElementRigidBody;
import dev.lazurite.rayon.impl.bullet.collision.body.ElementRigidBody.Aerodynamics;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import java.util.concurrent.atomic.AtomicInteger;

/** Profiles for dropped items. Placed blocks use Rayon's terrain materials. */
public enum ItemPhysicsMaterial {
    ORDINARY(null, 1, 0, 0, null),
    SLIPPERY("slippery", 0.15f, 0, 0, null),
    EXTRA_SLIPPERY("extra_slippery", 0.075f, 0, 0, null),
    ELASTIC("elastic", 1, 0.9f, 0, null),
    BOUNCY("bouncy", 1, 0.44f, 0, null),
    ADHESIVE("adhesive", 4, 0, 0, null),
    PAPER("paper_like", 1, 0, 1.35f, new Aerodynamics(0.8f, 1.2f, 0.1f, 0.55f, 3.7f)),
    TAG("fluttering_tags", 1, 0, 0.79f, new Aerodynamics(0.46f, 0.62f, 0.08f, 0.34f, 3.2f)),
    WING("gliding", 1, 0, 0.5f, new Aerodynamics(0.42f, 0.7f, 0.88f, -0.52f, 2.25f)),
    MEMBRANE("light_membranes", 1, 0, 0.5f, new Aerodynamics(0.12f, 0.28f, 0.06f, 0.12f, 2.8f)),
    FEATHERWEIGHT("featherweight", 1, 0, 1.98f, new Aerodynamics(0.11f, 0.17f, 0.08f, 0.16f, 1.9f)),
    SLOW_FALLING("slow_falling", 1, 0, 0.5f, null);

    private static final ItemPhysicsMaterial[] PROFILES = values();
    private static final AtomicInteger REVISION = new AtomicInteger();

    public static void onTagsUpdated(TagsUpdatedEvent event) {
        REVISION.incrementAndGet();
    }

    public static int revision() {
        return REVISION.get();
    }

    private final TagKey<Item> items;
    private final float friction;
    private final float impactRestitution;
    private final float downwardAirResistance;
    private final Aerodynamics aerodynamics;

    ItemPhysicsMaterial(String tag, float friction, float restitution, float drag, Aerodynamics aerodynamics) {
        items = tag == null ? null : TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(Dropz.MODID, tag));
        this.friction = friction;
        impactRestitution = restitution;
        downwardAirResistance = drag;
        this.aerodynamics = aerodynamics;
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

    public void apply(ElementRigidBody body, int variation) {
        body.setFriction(friction);
        body.setContactRestitution(impactRestitution);
        if (body.absorbsImpacts() || this == ADHESIVE) {
            body.setAbsorbsImpacts(this == ADHESIVE);
            body.setRollingFriction(this == ADHESIVE ? 0.25f : 0);
            body.setSpinningFriction(this == ADHESIVE ? 0.18f : 0);
        }
        body.setDownwardAirResistance(downwardAirResistance);
        if (aerodynamics != null && body.getAerodynamics() == null) {
            body.advanceAerodynamicPhase((variation & 65535) * (float) (Math.PI * 2 / 65536));
        }
        body.setAerodynamics(aerodynamics);
    }
}
