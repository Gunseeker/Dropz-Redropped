package dev.lazurite.dropz.mixin.common.access;

import net.minecraft.world.entity.projectile.SpectralArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(SpectralArrow.class)
public interface SpectralArrowAccess {
    @Accessor("duration")
    int dropz$glowingDuration();
}
