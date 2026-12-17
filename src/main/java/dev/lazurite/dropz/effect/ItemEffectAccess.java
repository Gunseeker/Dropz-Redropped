package dev.lazurite.dropz.effect;

import net.minecraft.core.particles.ColorParticleOption;
import dev.lazurite.rayon.impl.bullet.collision.body.EntityRigidBody;

public interface ItemEffectAccess {
    EntityRigidBody dropz$getEffectBody();

    ItemEffects.State dropz$getEffectState();

    void dropz$setEffectState(ItemEffects.State state);

    int dropz$getEffectFlags();

    int dropz$getEffectColor();

    ColorParticleOption dropz$getEffectParticle();

    void dropz$setEffectAppearance(int flags, int color);
}
