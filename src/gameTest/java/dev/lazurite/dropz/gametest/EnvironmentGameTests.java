package dev.lazurite.dropz.gametest;

import com.jme3.math.Vector3f;
import dev.lazurite.dropz.Dropz;
import dev.lazurite.dropz.effect.ItemEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static dev.lazurite.dropz.gametest.MaterialGameTests.body;

@GameTestHolder("dropz_test")
@PrefixGameTestTemplate(false)
public final class EnvironmentGameTests {
    @GameTest(template = "empty", timeoutTicks = 620)
    public static void comparesAnIsolatedHalfSpeedTrajectory(GameTestHelper helper) {
        var origin = new BlockPos(1360, 146, -720);
        var area = new MaterialGameTests.Fixture(helper, origin, "trajectory_clock");
        for (int x = -1; x <= 25; x++) {
            for (int z = -1; z <= 6; z++) area.floor(origin.offset(x, 0, z), Blocks.STONE);
        }
        var probes = List.of(area.drop(origin, Items.STONE, 1.3), area.drop(origin.south(5), Items.STONE_BRICKS, 1.3));
        area.cleanOldDrops();
        double[] apex = new double[2];
        double[] travel = new double[2];
        boolean[] leftGround = new boolean[2];
        int[] flight = new int[2];
        int[] elapsed = {0};
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(probes.stream().allMatch(drop -> body(drop).isInWorld() && !body(drop).isActive()), "Pendulum probes must settle first");
            helper.assertTrue(body(probes.getFirst()).getTimeScale() == 1 && body(probes.getLast()).getTimeScale() == 0.5f,
                    "The datapack should time-scale only the second cube");
        }).thenExecute(() -> probes.forEach(item -> {
            var body = body(item);
            body.getSpace().updateEntityBody(body, live -> {
                live.setLinearVelocity(new Vector3f(5, 8, 0).multLocal(live.getTimeScale()));
                live.activate();
            });
        })).thenExecuteFor(125, () -> {
            int tick = ++elapsed[0];
            for (int i = 0; i < probes.size(); i++) {
                var item = probes.get(i);
                double height = item.getY() - origin.getY() - 1;
                apex[i] = Math.max(apex[i], height);
                leftGround[i] |= height > 1;
                if (leftGround[i] && height < 0.35 && flight[i] == 0) {
                    flight[i] = tick;
                    travel[i] = item.getX() - origin.getX() - 0.5;
                }
            }
        }).thenExecute(() -> {
            Dropz.LOGGER.info("DROPZ CLOCK: normal/half apex {}, flight ticks {}, travel {}",
                    Arrays.toString(apex), Arrays.toString(flight), Arrays.toString(travel));
            helper.assertTrue(flight[0] > 0 && flight[1] > 1.65 * flight[0] && flight[1] < 2.35 * flight[0],
                    "The half-speed probe should take close to twice as long");
            helper.assertTrue(Math.abs(apex[0] - apex[1]) < 0.45 && Math.abs(travel[0] - travel[1]) < 1.4,
                    "Time scaling should preserve the isolated trajectory");
            area.close();
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 1000)
    public static void checksBuoyancyAcrossBothLiquidsAndUpwardBubbles(GameTestHelper helper) {
        var origin = new BlockPos(1450, 147, -720);
        var area = new MaterialGameTests.Fixture(helper, origin, "liquid_mass");
        var level = helper.getLevel();
        var items = List.of(Items.PAPER, Items.OAK_PLANKS, Items.STONE, Items.IRON_BLOCK, Items.NETHERITE_BLOCK);
        var water = new ArrayList<ItemEntity>();
        var lava = new ArrayList<ItemEntity>();
        var bubbles = new ArrayList<ItemEntity>();
        var down = new ArrayList<ItemEntity>();
        for (int lane = 0; lane < items.size(); lane++) {
            var p = origin.east(lane * 6);
            var waterPos = p;
            var lavaPos = p.south(6);
            for (var pos : List.of(waterPos, lavaPos)) {
                for (int x = -1; x <= 1; x++) {
                    for (int z = -1; z <= 1; z++) {
                        var floor = pos.offset(x, 0, z);
                        area.floor(floor, Blocks.STONE);
                        for (int y = 1; y <= 4; y++) {
                            var block = x != 0 || z != 0 ? Blocks.STONE : pos == waterPos ? Blocks.WATER : Blocks.LAVA;
                            level.setBlockAndUpdate(floor.above(y), block.defaultBlockState());
                        }
                    }
                }
            }
            water.add(area.drop(waterPos, items.get(lane), 2.5));
            var hot = area.drop(lavaPos, items.get(lane), 2.5);
            ItemEffects.apply(hot, new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 600));
            lava.add(hot);
        }
        for (int i = 0; i < items.size(); i++) {
            var up = origin.east(i * 6).south(12);
            var drag = origin.east(i * 6).south(18);
            makeColumn(area, up, false);
            makeColumn(area, drag, true);
            bubbles.add(area.drop(up, items.get(i), 1.7));
            down.add(area.drop(drag, items.get(i), 4.2));
        }
        area.cleanOldDrops();
        float[] high = new float[items.size()];
        float[] low = new float[items.size()];
        Arrays.fill(low, Float.MAX_VALUE);
        helper.startSequence().thenExecuteFor(220, () -> {
            for (int i = 0; i < high.length; i++) {
                high[i] = Math.max(high[i], (float) (bubbles.get(i).getY() - origin.getY()));
                low[i] = Math.min(low[i], (float) (down.get(i).getY() - origin.getY()));
            }
        }).thenExecute(() -> {
            var waterY = water.stream().mapToDouble(item -> item.getY() - origin.getY()).toArray();
            var lavaY = lava.stream().mapToDouble(item -> item.getY() - origin.getY()).toArray();
            Dropz.LOGGER.info("DROPZ LIQUID MASS: water {}, lava {}, up-column peaks {}, down-column minima {}",
                    Arrays.toString(waterY), Arrays.toString(lavaY), Arrays.toString(high), Arrays.toString(low));
            for (int i = 0; i < items.size(); i++) {
                helper.assertTrue(water.get(i).isAlive() && lava.get(i).isAlive(), "Protected probes must survive");
                helper.assertTrue(i < 3 ? waterY[i] > 3.6 : waterY[i] < 1.55, "Wrong water buoyancy for " + items.get(i));
                helper.assertTrue(i < 4 ? lavaY[i] > 3.6 : lavaY[i] < 1.55, "Wrong lava buoyancy for " + items.get(i));
                helper.assertTrue(i < 4 ? high[i] > 3.8 : high[i] < 2, "Wrong upward current response for " + items.get(i));
                helper.assertTrue(low[i] < 1.7, "Downward columns should drag " + items.get(i));
            }
            area.close();
        }).thenSucceed();
    }

    private static void makeColumn(MaterialGameTests.Fixture area, BlockPos base, boolean downward) {
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                var floor = base.offset(x, 0, z);
                boolean center = x == 0 && z == 0;
                area.floor(floor, center ? downward ? Blocks.MAGMA_BLOCK : Blocks.SOUL_SAND : Blocks.STONE);
                for (int y = 1; y <= 4; y++) {
                    area.level().setBlockAndUpdate(floor.above(y), center
                            ? Blocks.BUBBLE_COLUMN.defaultBlockState().setValue(BubbleColumnBlock.DRAG_DOWN, downward)
                            : Blocks.STONE.defaultBlockState());
                }
            }
        }
    }
}
