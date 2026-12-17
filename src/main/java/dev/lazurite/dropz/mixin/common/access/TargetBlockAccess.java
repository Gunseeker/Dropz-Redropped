package dev.lazurite.dropz.mixin.common.access;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.TargetBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(TargetBlock.class)
public interface TargetBlockAccess {
    @Invoker("updateRedstoneOutput")
    static int dropz$activateTarget(LevelAccessor level, BlockState state, BlockHitResult hit, Entity source) {
        throw new AssertionError("Mixin invoker");
    }
}
