package dev.lazurite.dropz.gametest;

import com.jme3.math.Vector3f;
import dev.lazurite.dropz.Dropz;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static dev.lazurite.dropz.gametest.MaterialGameTests.body;

@GameTestHolder("dropz_weapon")
@PrefixGameTestTemplate(false)
public final class WeaponGameTests {
    @GameTest(template = "empty", timeoutTicks = 1000)
    public static void calibratesActualBowAndTridentRelease(GameTestHelper helper) {
        var floor = new BlockPos(1054, 143, -485);
        var world = helper.getLevel();
        var area = new MaterialGameTests.Fixture(helper, floor, "weapon_release");
        var draws = new int[]{8, 14, 20, 20, 10};
        var items = new ArrayList<ItemEntity>();
        var arrows = new ArrayList<AbstractArrow>();
        for (int i = 0; i < draws.length; i++) {
            var lane = floor.south(i * 5);
            for (int x = -3; x < 80; x++) {
                for (int z = -2; z <= 2; z++) {
                    area.floor(lane.offset(x, 0, z), Blocks.STONE);
                }
            }
            var target = area.drop(lane.east(2), Items.SMOOTH_STONE, 1.25);
            target.setNeverPickUp();
            items.add(target);
        }
        var launch = new double[draws.length];
        var first = new float[draws.length];
        var peak = new float[draws.length];
        var starts = new double[draws.length];
        var positions = new double[draws.length];
        helper.startSequence().thenExecuteFor(15, area::cleanOldDrops).thenWaitUntil(() -> {
            helper.assertTrue(items.stream().allMatch(item -> body(item).isInWorld() && !body(item).isActive()),
                    "Gameplay projectile targets should be asleep");
        }).thenExecute(() -> {
            for (int i = 0; i < draws.length; i++) {
                var target = items.get(i);
                starts[i] = target.getX();
                Item projectile = i == 3 ? Items.SPECTRAL_ARROW : Items.ARROW;
                Item weapon = i == 4 ? Items.TRIDENT : Items.BOW;
                var shot = fire(helper, target, weapon, projectile, draws[i]);
                launch[i] = shot.getDeltaMovement().length() * 20;
                arrows.add(shot);
            }
        }).thenExecuteFor(200, () -> {
            for (int i = 0; i < draws.length; i++) {
                float speed = body(items.get(i)).getLinearVelocity(new Vector3f()).x;
                if (first[i] == 0 && speed > 0.2f) first[i] = speed;
                peak[i] = Math.max(speed, peak[i]);
            }
        }).thenExecute(() -> {
            for (int i = 0; i < positions.length; i++) positions[i] = items.get(i).getX() - starts[i];
            Dropz.LOGGER.info("DROPZ WEAPON RELEASE (bow draws 8/14/20, spectral 20, thrown trident): launch m/s {}, first observed {}, peak {}, travel {}",
                    Arrays.toString(launch), Arrays.toString(first), Arrays.toString(peak), Arrays.toString(positions));
            if (!Boolean.getBoolean("dropz.baseline")) {
                helper.assertTrue(launch[0] < launch[1] && launch[1] < launch[2] && launch[4] < launch[2],
                        "Vanilla should launch a partial bow or trident slower than a full bow");
                helper.assertTrue(peak[0] > 2 && peak[0] < peak[1] && peak[1] < peak[2] && peak[4] > peak[2] * 1.05,
                        "Actual bow impacts should track draw strength and tridents should lead");
                helper.assertTrue(Math.abs(peak[2] - peak[3]) < 1.8f, "Ordinary and spectral arrow response differed");
                helper.assertTrue(positions[0] < positions[1] && positions[1] < positions[2], "Actual arrows did not produce ordered travel");
            }
            arrows.forEach(AbstractArrow::discard);
            area.close();
        }).thenSucceed();
    }

    private static AbstractArrow fire(GameTestHelper helper, ItemEntity target, Item weapon, Item ammunition, int charge) {
        var level = helper.getLevel();
        var shooter = FakePlayerFactory.getMinecraft(level);
        var oldPos = shooter.position();
        var oldHand = shooter.getMainHandItem();
        var oldOffhand = shooter.getOffhandItem();
        float oldYaw = shooter.getYRot();
        float oldPitch = shooter.getXRot();
        var stack = new ItemStack(weapon);
        double x = target.getX() - 1.35;
        double z = target.getZ();
        double y = target.getY() + 0.1 - shooter.getEyeHeight();
        var spawn = new AABB(x - 0.2, y, z - 0.2, x + 0.2, y + 2, z + 0.2);
        var previous = List.copyOf(level.getEntitiesOfClass(AbstractArrow.class, spawn));
        try {
            shooter.setPos(x, y, z);
            shooter.setYRot(-90);
            shooter.setXRot(0);
            shooter.setItemInHand(InteractionHand.MAIN_HAND, stack);
            shooter.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ammunition));
            shooter.startUsingItem(InteractionHand.MAIN_HAND);
            weapon.releaseUsing(stack, level, shooter, weapon.getUseDuration(stack, shooter) - charge);
            return level.getEntitiesOfClass(AbstractArrow.class, spawn).stream().filter(arrow -> !previous.contains(arrow))
                    .findFirst().orElseThrow(() -> new IllegalStateException("Vanilla did not spawn " + weapon));
        } finally {
            shooter.stopUsingItem();
            shooter.setItemInHand(InteractionHand.MAIN_HAND, oldHand);
            shooter.setItemInHand(InteractionHand.OFF_HAND, oldOffhand);
            shooter.setPos(oldPos);
            shooter.setYRot(oldYaw);
            shooter.setXRot(oldPitch);
        }
    }
}
