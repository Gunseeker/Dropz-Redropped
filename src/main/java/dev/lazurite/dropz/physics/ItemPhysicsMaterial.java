package dev.lazurite.dropz.physics;

import dev.lazurite.rayon.impl.bullet.collision.body.ElementRigidBody;
import dev.lazurite.rayon.impl.bullet.collision.body.ElementRigidBody.Aerodynamics;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.TagsUpdatedEvent;

import java.util.concurrent.atomic.AtomicInteger;

/** Independent intrinsic properties with a shared set of precomputed combinations. */
public record ItemPhysicsMaterial(int properties) {
    public static final int SLIPPERY = 1;
    public static final int BOUNCY = 2;
    public static final int STICKY = 4;
    public static final int SLOW_FALLING = 8;
    public static final int FLUTTERING = 16;
    public static final int SLOW_MOTION = 32;

    private static final Aerodynamics FLUTTER = new Aerodynamics(0.5f, 0.75f, 0.12f, 0.35f, 3.15f);
    private static final ItemPhysicsMaterial[] COMBINATIONS = new ItemPhysicsMaterial[64];
    public static final ItemPhysicsMaterial ORDINARY = new ItemPhysicsMaterial(0);
    private static final AtomicInteger REVISION = new AtomicInteger();
    private static final java.util.Map<Holder<Item>, ItemPhysicsMaterial> CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    static {
        COMBINATIONS[0] = ORDINARY;
        for (int i = 1; i < COMBINATIONS.length; i++) {
            COMBINATIONS[i] = new ItemPhysicsMaterial(i);
        }
    }

    public static void onTagsUpdated(TagsUpdatedEvent event) {
        CACHE.clear();
        ItemMass.invalidateTags();
        REVISION.incrementAndGet();
    }

    public static int revision() {
        return REVISION.get();
    }

    public static ItemPhysicsMaterial forStack(ItemStack stack, boolean enabled) {
        return enabled ? CACHE.computeIfAbsent(stack.getItemHolder(), ItemPhysicsMaterial::resolve) : ORDINARY;
    }

    private static ItemPhysicsMaterial resolve(Holder<Item> item) {
        int flags = 0;
        for (var tag : PropertyTag.values()) {
            if (item.is(tag.key)) {
                flags |= tag.flags;
            }
        }
        return COMBINATIONS[flags];
    }

    public boolean has(int property) {
        return (properties & property) != 0;
    }

    public void apply(ElementRigidBody body, int variation) {
        boolean sticky = has(STICKY);
        body.setFriction(sticky ? 4 : has(SLIPPERY) ? 0.15f : 1);
        body.setContactRestitution(!sticky && has(BOUNCY) ? 0.9f : 0);
        if (body.absorbsImpacts() || sticky) {
            body.setAbsorbsImpacts(sticky);
            body.setRollingFriction(sticky ? 0.25f : 0);
            body.setSpinningFriction(sticky ? 0.18f : 0);
        }
        body.setDownwardAirResistance(has(SLOW_FALLING) ? 0.95f : 0);
        var aero = has(FLUTTERING) ? FLUTTER : null;
        if (aero != null && body.getAerodynamics() == null) {
            body.advanceAerodynamicPhase((variation & 65535) * (float) (Math.PI * 2 / 65536));
        }
        body.setAerodynamics(aero);
    }

    private enum PropertyTag {
        SLIDE("slippery", SLIPPERY), BLUE("extra_slippery", SLIPPERY),
        ELASTIC("bouncy", BOUNCY), OLD_ELASTIC("elastic", BOUNCY),
        ADHERE("sticky", STICKY), OLD_ADHESIVE("adhesive", STICKY),
        SLOW("slow_falling", SLOW_FALLING), MEMBRANE("light_membranes", SLOW_FALLING),
        FLUTTER("fluttering", FLUTTERING), TIME("slow_motion", SLOW_MOTION),
        PAPER("paper_like", SLOW_FALLING | FLUTTERING), TAG("fluttering_tags", SLOW_FALLING | FLUTTERING),
        WING("gliding", SLOW_FALLING | FLUTTERING), FEATHER("featherweight", SLOW_FALLING | FLUTTERING);

        final TagKey<Item> key;
        final int flags;

        PropertyTag(String path, int flags) {
            this.key = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("dropz", path));
            this.flags = flags;
        }
    }
}
