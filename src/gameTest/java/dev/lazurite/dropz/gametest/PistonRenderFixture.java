package dev.lazurite.dropz.gametest;

import dev.lazurite.rayon.api.EntityPhysicsElement;
import dev.lazurite.rayon.impl.Rayon;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.phys.AABB;

import java.util.List;

/** The same test setup drives the integrated and the dedicated graphical probes. */
final class PistonRenderFixture {
    static final String NAME = "Dropz piston render probe ";
    static final int MAX_ATTEMPTS = 4;
    private static final int OBSERVATION_TICKS = 45;
    private final BlockPos origin;
    private List<Probe> probes;
    private int attempts;
    private int ticksAtRest;
    private int ticksSinceExtension;

    PistonRenderFixture(ServerLevel level, BlockPos origin) {
        this.origin = origin;
        reset(level);
    }

    private void reset(ServerLevel level) {
        attempts++;
        ticksAtRest = 0;
        ticksSinceExtension = 0;
        probes = List.of(spawn(level, origin, Direction.UP), spawn(level, origin.south(4), Direction.EAST));
    }

    void extendWhenSettled(ServerLevel level) {
        if (ticksAtRest == 15) {
            // A stalled client can miss the entire block animation. Give it another extension to sample.
            if (attempts < MAX_ATTEMPTS && ++ticksSinceExtension == OBSERVATION_TICKS) {
                remove(level);
                reset(level);
            }
            return;
        }
        if (probes.stream().allMatch(probe -> Rayon.isSimulated(probe.item())
                && !EntityPhysicsElement.get(probe.item()).getRigidBody().isActive()) && ++ticksAtRest == 15) {
            probes.forEach(probe -> level.setBlockAndUpdate(probe.base().below(), Blocks.REDSTONE_BLOCK.defaultBlockState()));
        }
    }

    private static Probe spawn(ServerLevel level, BlockPos base, Direction direction) {
        var destination = base.relative(direction, 2);
        level.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(3),
                item -> item.getItem().getHoverName().getString().startsWith(NAME)).forEach(ItemEntity::discard);
        level.removeBlock(base.below(), false);
        level.removeBlock(base, false);
        level.removeBlock(destination, false);
        level.setBlockAndUpdate(base, (direction == Direction.UP ? Blocks.PISTON : Blocks.STICKY_PISTON)
                .defaultBlockState().setValue(PistonBaseBlock.FACING, direction));
        level.setBlockAndUpdate(base.relative(direction), Blocks.STONE.defaultBlockState());
        if (direction == Direction.EAST) {
            for (int x = 1; x <= 5; x++) {
                level.setBlockAndUpdate(base.east(x).below(), Blocks.STONE.defaultBlockState());
                level.removeBlock(base.east(x).above(), false);
            }
        }
        var stack = new ItemStack(Items.WHITE_WOOL);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(NAME + direction.getName()));
        var item = new ItemEntity(level, destination.getX() + (direction == Direction.EAST ? 0.29 : 0.5),
                destination.getY() + 0.28, destination.getZ() + 0.5, stack, 0, 0, 0);
        item.setNeverPickUp();
        if (!level.addFreshEntity(item)) {
            throw new IllegalStateException("Could not add piston render fixture");
        }
        return new Probe(base, direction, item);
    }

    void remove(ServerLevel level) {
        for (var probe : probes) {
            probe.item().discard();
            level.removeBlock(probe.base(), false);
            level.removeBlock(probe.base().below(), false);
            level.removeBlock(probe.base().relative(probe.direction()), false);
            level.removeBlock(probe.base().relative(probe.direction(), 2), false);
        }
    }

    private record Probe(BlockPos base, Direction direction, ItemEntity item) {}
}
