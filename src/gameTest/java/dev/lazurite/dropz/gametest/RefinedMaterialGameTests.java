package dev.lazurite.dropz.gametest;

import com.jme3.math.Vector3f;
import dev.lazurite.dropz.Dropz;
import dev.lazurite.dropz.physics.ItemPhysicsMaterial;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static dev.lazurite.dropz.gametest.MaterialGameTests.body;

@GameTestHolder("dropz_test")
@PrefixGameTestTemplate(false)
public final class RefinedMaterialGameTests {
    @GameTest(template = "empty", timeoutTicks = 1150)
    public static void honeyAbsorbsElasticContactsAndSetsDownNaturally(GameTestHelper helper) {
        var p = new BlockPos(958, 144, -531);
        var area = new MaterialGameTests.Fixture(helper, p, "honey_contacts");
        var floors = List.of(Blocks.STONE, Blocks.SLIME_BLOCK, Blocks.HONEY_BLOCK, Blocks.STONE, Blocks.HONEY_BLOCK,
                Blocks.STONE, Blocks.HONEY_BLOCK, Blocks.STONE, Blocks.HONEY_BLOCK);
        var types = List.of(Items.WHITE_WOOL, Items.WHITE_WOOL, Items.WHITE_WOOL, Items.SLIME_BALL, Items.SLIME_BALL,
                Items.SLIME_BLOCK, Items.SLIME_BLOCK, Items.HONEY_BLOCK, Items.WHITE_WOOL);
        var items = new ArrayList<ItemEntity>();
        for (int i = 0; i < types.size(); i++) {
            var floor = p.south(i * 5);
            for (int x = -2; x < 13; x++) {
                for (int z = -1; z <= 1; z++) {
                    area.floor(floor.offset(x, 0, z), floors.get(i));
                }
            }
            var item = area.drop(floor, types.get(i), i == 8 ? 1.24 : 5.5);
            item.setNeverPickUp();
            items.add(item);
        }
        var peaks = new ArrayList<List<Double>>();
        for (int i = 0; i < items.size(); i++) peaks.add(new ArrayList<>());
        var apex = new double[items.size()];
        var bouncing = new boolean[items.size()];
        var asleep = new int[items.size()];
        var afterSlide = new double[3];
        var tick = new int[1];
        helper.startSequence().thenExecuteFor(280, () -> {
            int t = ++tick[0];
            if (t < 15) area.cleanOldDrops();
            for (int i = 0; i < items.size(); i++) {
                var item = items.get(i);
                if (!body(item).isInWorld()) continue;
                float velocity = body(item).getLinearVelocity(new Vector3f()).y;
                if (velocity > 0.12f) {
                    bouncing[i] = true;
                    apex[i] = Math.max(apex[i], item.getY() - p.getY() - 1);
                } else if (bouncing[i]) {
                    if (apex[i] > 0.21) peaks.get(i).add(apex[i]);
                    bouncing[i] = false;
                    apex[i] = 0;
                }
                if (asleep[i] == 0 && !body(item).isActive()) asleep[i] = t;
            }
        }).thenExecute(() -> {
            Dropz.LOGGER.info("DROPZ HONEY BOUNCE: stone/slime/honey wool, stone/honey ball, stone/honey slime block, honey on stone, gentle wool on honey: {} sleep {}", peaks, Arrays.toString(asleep));
            helper.assertTrue(!peaks.get(1).isEmpty() && !peaks.get(3).isEmpty() && !peaks.get(5).isEmpty(),
                    "Stone and slime control probes should show measurable bounces");
            for (int i : new int[]{2, 4, 6, 7, 8}) {
                helper.assertTrue(peaks.get(i).isEmpty() || peaks.get(i).getFirst() < 0.32,
                        "Honey did not sufficiently damp probe " + i + ": " + peaks.get(i));
                helper.assertTrue(asleep[i] > 0 && asleep[i] < 230, "Honey probe did not sleep " + i);
            }
            for (int i : new int[]{0, 2, 7}) {
                var item = items.get(i);
                var body = body(item);
                body.getSpace().updateEntityBody(body, target -> {
                    target.setLinearVelocity(new Vector3f(5, 0, 0));
                    target.activate();
                });
            }
        }).thenIdle(52).thenExecute(() -> {
            for (int i = 0; i < 3; i++) {
                afterSlide[i] = items.get(new int[]{0, 2, 7}[i]).getX() - p.getX() - 0.5;
            }
            Dropz.LOGGER.info("DROPZ HONEY SLIDE: wool on stone, wool on honey, honey on stone {}", Arrays.toString(afterSlide));
            helper.assertTrue(afterSlide[0] > 0.6 && afterSlide[1] < afterSlide[0] * 0.72 && afterSlide[2] < afterSlide[0] * 0.72,
                    "Honey should move when pushed and lose horizontal momentum faster on contact");
            area.close();
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 1500)
    public static void aerodynamicsMovesAirborneItemsAndLetsThemSleep(GameTestHelper helper) {
        var p = new BlockPos(997, 144, -587);
        var area = new MaterialGameTests.Fixture(helper, p, "aerodynamics");
        var types = List.of(Items.WHITE_WOOL, Items.PAPER, Items.MAP, Items.FILLED_MAP, Items.FLOW_BANNER_PATTERN,
                Items.NAME_TAG, Items.FEATHER, Items.PHANTOM_MEMBRANE, Items.ELYTRA, Items.WIND_CHARGE, Items.BOOK,
                Items.ELYTRA, Items.PHANTOM_MEMBRANE);
        var drops = new ArrayList<ItemEntity>();
        for (int i = 0; i < types.size(); i++) {
            var lane = p.south(i * 12);
            for (int x = -4; x < 23; x++) {
                for (int z = -5; z <= 5; z++) {
                    area.floor(lane.offset(x, 0, z), Blocks.STONE);
                }
            }
            var drop = area.drop(lane, types.get(i), 11.15);
            drop.setNeverPickUp();
            if (i >= 11) drop.setDeltaMovement(0.23, 0, 0);
            drops.add(drop);
        }
        for (var item : List.of(Items.FLOWER_BANNER_PATTERN, Items.CREEPER_BANNER_PATTERN, Items.SKULL_BANNER_PATTERN,
                Items.MOJANG_BANNER_PATTERN, Items.GLOBE_BANNER_PATTERN, Items.PIGLIN_BANNER_PATTERN,
                Items.FLOW_BANNER_PATTERN, Items.GUSTER_BANNER_PATTERN)) {
            helper.assertTrue(ItemPhysicsMaterial.forStack(new ItemStack(item), true) == ItemPhysicsMaterial.PAPER,
                    "Vanilla pattern missing paper aerodynamics");
        }
        for (var item : List.of(Items.WHITE_BANNER, Items.PAINTING, Items.BOOK, Items.ENCHANTED_BOOK, Items.STRING, Items.BREEZE_ROD)) {
            helper.assertTrue(ItemPhysicsMaterial.forStack(new ItemStack(item), true) == ItemPhysicsMaterial.ORDINARY,
                    "Unrelated item incorrectly received an aerodynamic profile");
        }
        var arrival = new int[drops.size()];
        var sleep = new int[drops.size()];
        var glide = new double[drops.size()];
        var sway = new double[drops.size()];
        var rotation = new double[drops.size()];
        var latestSpeed = new float[drops.size()];
        var midAirSpeed = new float[drops.size()];
        var tick = new int[1];
        helper.startSequence().thenExecuteFor(370, () -> {
            int time = ++tick[0];
            if (time < 15) area.cleanOldDrops();
            for (int i = 0; i < drops.size(); i++) {
                var item = drops.get(i);
                var body = body(item);
                if (!body.isInWorld()) continue;
                double height = item.getY() - p.getY() - 1;
                // Record the descent before ground contact and measure sleeping separately.
                if (arrival[i] == 0 && height < 1.0) arrival[i] = time;
                if (height > 1.05 && height < 9.0) {
                    glide[i] = Math.max(glide[i], item.getX() - p.getX() - 0.5);
                    sway[i] = Math.max(sway[i], Math.abs(item.getZ() - p.getZ() - 0.5 - i * 12));
                    rotation[i] = Math.max(rotation[i], body.getAngularVelocity(new Vector3f()).length());
                    var v = body.getLinearVelocity(new Vector3f());
                    latestSpeed[i] = v.y;
                    if (height < 6 && height > 4 && midAirSpeed[i] == 0) {
                        midAirSpeed[i] = (float) Math.hypot(v.x, v.z);
                    }
                }
                if (arrival[i] > 0 && sleep[i] == 0 && !body.isActive()) sleep[i] = time;
            }
        }).thenExecute(() -> {
            Dropz.LOGGER.info("DROPZ AERODYNAMICS {}: fall ticks {}, up-to-floor sway {}, horizontal travel {}, peak spin {}, descending m/s {}, midair lateral m/s {}, first sleep ticks {}",
                    types, Arrays.toString(arrival), Arrays.toString(sway), Arrays.toString(glide),
                    Arrays.toString(rotation), Arrays.toString(latestSpeed), Arrays.toString(midAirSpeed), Arrays.toString(sleep));
            helper.assertTrue(Arrays.stream(arrival).allMatch(t -> t > 0) && Arrays.stream(sleep).allMatch(t -> t > 0),
                    "All aerodynamic drops should land and sleep");
            for (int i = 1; i <= 4; i++) {
                helper.assertTrue(arrival[i] > arrival[0] + 26 && (sway[i] > 0.08 || glide[i] > 0.08) && rotation[i] > 0.3,
                        "Paper-like probe did not flutter " + i);
            }
            helper.assertTrue(arrival[5] > arrival[0] + 14 && rotation[5] > 0.11, "Tag should fall slowly and flutter");
            helper.assertTrue(arrival[6] > arrival[7] + 28 && arrival[6] > 80, "Feather should descend more slowly than in 1.4");
            helper.assertTrue(Math.abs(arrival[7] - arrival[9]) <= 9 && sway[9] < 0.15 && rotation[7] > 0.06,
                    "Wind charge should descend like a membrane without substantial flutter");
            helper.assertTrue(midAirSpeed[11] > midAirSpeed[12] && sway[11] > 0.12, "Elytra should retain horizontal motion and bank");
            helper.assertTrue(Math.abs(arrival[0] - arrival[10]) <= 5, "Ordinary book should fall like the ordinary control");
            area.close();
        }).thenSucceed();
    }
}
