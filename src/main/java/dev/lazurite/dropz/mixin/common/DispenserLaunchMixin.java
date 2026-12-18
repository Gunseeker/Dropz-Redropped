package dev.lazurite.dropz.mixin.common;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.lazurite.dropz.physics.ItemImpacts;
import dev.lazurite.dropz.util.Config;
import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.core.dispenser.DefaultDispenseItemBehavior;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(DefaultDispenseItemBehavior.class)
abstract class DispenserLaunchMixin {
    @Unique private static final ThreadLocal<Launch> DROPZ_LAUNCH = new ThreadLocal<>();

    @WrapOperation(method = "execute", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/dispenser/DefaultDispenseItemBehavior;spawnItem(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;ILnet/minecraft/core/Direction;Lnet/minecraft/core/Position;)V"))
    private void dropz$useLaunchContext(Level level, ItemStack stack, int spread, Direction facing, Position pos,
                                        Operation<Void> original, BlockSource source, ItemStack input) {
        var settings = Config.gameplay().extensions();
        if (level.isClientSide() || !settings.dispenserLaunching() || !source.state().is(Blocks.DISPENSER)
                || !DefaultDispenseItemBehavior.class.equals(getClass())) {
            original.call(level, stack, spread, facing, pos);
            return;
        }
        var previous = DROPZ_LAUNCH.get();
        DROPZ_LAUNCH.set(new Launch(facing, settings.dispenserLaunchStrength()));
        try {
            original.call(level, stack, spread, facing, pos);
        } finally {
            if (previous == null) DROPZ_LAUNCH.remove(); else DROPZ_LAUNCH.set(previous);
        }
    }

    @WrapOperation(method = "spawnItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
    private static boolean dropz$launchOrdinaryItem(Level level, Entity entity, Operation<Boolean> original) {
        var launch = DROPZ_LAUNCH.get();
        if (launch != null && entity instanceof ItemEntity item) {
            var direction = Vec3.atLowerCornerOf(launch.facing().getNormal());
            item.setDeltaMovement(direction.scale(launch.strength()));
            ItemImpacts.markThrown(item, null);
        }
        return original.call(level, entity);
    }

    private record Launch(Direction facing, float strength) {}
}
