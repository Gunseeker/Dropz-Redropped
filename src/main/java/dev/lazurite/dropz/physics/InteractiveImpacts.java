package dev.lazurite.dropz.physics;

import dev.lazurite.dropz.mixin.common.access.TargetBlockAccess;
import dev.lazurite.dropz.util.Config;
import dev.lazurite.rayon.api.event.collision.TerrainImpactEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.TargetBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.WeakHashMap;

public final class InteractiveImpacts {
    private static final float MIN_IMPACT_SPEED = 2.75f;
    private static final int BELL_COOLDOWN = 8;
    private static final WeakHashMap<ServerLevel, java.util.Map<BlockPos, Long>> BELL_RINGS = new WeakHashMap<>();

    private InteractiveImpacts() {}

    public static void register() {
        TerrainImpactEvents.register(InteractiveImpacts::eligible, InteractiveImpacts::woodenButton, (body, terrain, point, face, speed) -> {
            var space = body.getSpace();
            if (speed < MIN_IMPACT_SPEED || !Config.gameplay().redstoneInteractions()
                    || !(space.getLevel() instanceof ServerLevel level) || !(body.getElement().cast() instanceof ItemEntity item)) {
                return;
            }
            space.getWorkerThread().getParentExecutor().execute(() -> {
                var pos = terrain.getBlockPos();
                if (!space.isClosed() && item.isAlive() && level.hasChunkAt(pos) && Config.gameplay().redstoneInteractions()) {
                    activate(level, pos, terrain.getBlockState(), item, point, face);
                }
            });
        });
    }

    private static boolean woodenButton(BlockState state) {
        return state.is(BlockTags.WOODEN_BUTTONS) && state.getBlock() instanceof ButtonBlock;
    }

    private static boolean eligible(BlockState state) {
        return state.getBlock() instanceof TargetBlock || state.getBlock() instanceof BellBlock || woodenButton(state);
    }

    private static void activate(ServerLevel level, BlockPos pos, BlockState original, ItemEntity item, Vec3 point, Direction face) {
        var state = level.getBlockState(pos);
        if (state.getBlock() != original.getBlock()) {
            return;
        }
        var hit = new BlockHitResult(point, face, pos, false);
        if (state.getBlock() instanceof TargetBlock) {
            TargetBlockAccess.dropz$activateTarget(level, state, hit, item);
        } else if (woodenButton(state) && !state.getValue(ButtonBlock.POWERED)) {
            ((ButtonBlock) state.getBlock()).press(state, level, pos, null);
        } else if (state.getBlock() instanceof BellBlock bell) {
            var rings = BELL_RINGS.computeIfAbsent(level, key -> new java.util.HashMap<>());
            long tick = level.getGameTime();
            if (rings.size() > 64) {
                rings.values().removeIf(last -> tick - last >= BELL_COOLDOWN);
            }
            if (tick - rings.getOrDefault(pos, -BELL_COOLDOWN * 2L) >= BELL_COOLDOWN
                    && bell.onHit(level, state, hit, null, true)) {
                rings.put(pos, tick);
            }
        }
    }
}
