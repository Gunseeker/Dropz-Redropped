package dev.lazurite.dropz.gametest;

import com.jme3.math.Vector3f;
import dev.lazurite.dropz.Dropz;
import dev.lazurite.dropz.effect.ItemEffectAccess;
import dev.lazurite.dropz.effect.ItemEffects;
import dev.lazurite.dropz.util.Config;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static dev.lazurite.dropz.gametest.MaterialGameTests.body;

@GameTestHolder("dropz_test")
@PrefixGameTestTemplate(false)
public final class ItemEffectGameTests {
    @GameTest(template = "empty", timeoutTicks = 750)
    public static void customSplashScalesSupportedEffectsAndLeavesDropsAsleep(GameTestHelper helper) {
        var p = new BlockPos(816, 152, -476);
        var area = new MaterialGameTests.Fixture(helper, p, "splash_effects");
        var world = helper.getLevel();
        for (int x = -2; x <= 9; x++) {
            area.floor(p.east(x), Blocks.STONE);
        }
        area.cleanOldDrops();
        var near = area.drop(p, Items.BLACK_WOOL, 1.25);
        var far = area.drop(p.east(2), Items.WHITE_WOOL, 1.25);
        var outside = area.drop(p.east(6), Items.BROWN_WOOL, 1.25);
        for (var target : List.of(near, far, outside)) target.setNeverPickUp();
        var time = new long[1];
        helper.startSequence().thenExecuteFor(15, area::cleanOldDrops).thenWaitUntil(() -> helper.assertTrue(!body(near).isActive() && !body(far).isActive(),
                "Splash targets should start asleep")).thenExecute(() ->
                splash(area, p, false, new MobEffectInstance(MobEffects.DAMAGE_BOOST, 180)))
        .thenIdle(12).thenExecute(() -> {
            helper.assertTrue(((ItemEffectAccess) near).dropz$getEffectState() == null, "Unsupported Strength allocated state");
            // External metadata remains independent of the temporary Dropz flags.
            near.setGlowingTag(true);
            near.setInvisible(true);
            time[0] = world.getGameTime();
            splash(area, p, false, new MobEffectInstance(MobEffects.GLOWING, 100),
                    new MobEffectInstance(MobEffects.INVISIBILITY, 100, 0, false, false),
                    new MobEffectInstance(MobEffects.DAMAGE_BOOST, 100));
        }).thenWaitUntil(() -> {
            helper.assertTrue(ItemEffects.has(near, ItemEffects.GLOWING) && ItemEffects.has(near, ItemEffects.INVISIBLE)
                    && ItemEffects.has(far, ItemEffects.GLOWING), "Mixed custom potion flags near/far "
                    + ((ItemEffectAccess) near).dropz$getEffectFlags() + "/" + ((ItemEffectAccess) far).dropz$getEffectFlags());
            helper.assertTrue(!ItemEffects.has(outside, ItemEffects.GLOWING), "Splash reached outside its radius");
            helper.assertTrue(((ItemEffectAccess) near).dropz$getEffectColor() == MobEffects.GLOWING.value().getColor(),
                    "A hidden effect should not contribute to the combined particle color");
            helper.assertTrue(!body(near).isActive() && !body(far).isActive(), "Visual effects woke a sleeping item");
        }).thenWaitUntil(() -> {
            helper.assertTrue(!ItemEffects.has(far, ItemEffects.GLOWING) && ItemEffects.has(near, ItemEffects.GLOWING),
                    "Distance should shorten the splash duration");
        }).thenWaitUntil(() -> helper.assertTrue(((ItemEffectAccess) near).dropz$getEffectState() == null, "Splash effects did not expire"))
        .thenExecute(() -> {
            long elapsed = world.getGameTime() - time[0];
            helper.assertTrue(elapsed >= 82 && elapsed <= 100, "Unexpected splash duration " + elapsed);
            helper.assertTrue(near.hasGlowingTag() && near.isInvisible(), "Expiration changed independent vanilla flags");
            Dropz.LOGGER.info("DROPZ SPLASH EFFECTS: near expiry {} ticks; range, particles and independent flags verified", elapsed);
            area.close();
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void lingeringAndProjectileEffectsUseTheirNativeDelivery(GameTestHelper helper) {
        var p = new BlockPos(849, 144, -524);
        var area = new MaterialGameTests.Fixture(helper, p, "projectile_effects");
        var world = helper.getLevel();
        var types = List.of(EntityType.SPECTRAL_ARROW, EntityType.ARROW, EntityType.SHULKER_BULLET);
        var targets = new ArrayList<ItemEntity>();
        for (int lane = 0; lane < 4; lane++) {
            var at = p.south(lane * 5);
            for (int x = -3; x <= 7; x++) {
                for (int z = -1; z <= 1; z++) {
                    area.floor(at.offset(x, 0, z), Blocks.STONE);
                }
            }
            targets.add(area.drop(at, Items.GREEN_WOOL, 1.24));
        }
        var shots = new ArrayList<Entity>();
        helper.startSequence().thenExecuteFor(14, area::cleanOldDrops).thenWaitUntil(() -> {
            helper.assertTrue(targets.stream().allMatch(drop -> body(drop).isInWorld() && !body(drop).isActive()),
                    "Projectile probes must settle first");
        }).thenExecute(() -> {
            splash(area, p.south(15), true, new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 120));
            for (int i = 0; i < types.size(); i++) {
                var shot = types.get(i).create(world);
                var position = targets.get(i).position();
                shot.setPos(position.x - 0.85, position.y, position.z);
                shot.setNoGravity(true);
                shot.setDeltaMovement(1.65, 0, 0);
                if (shot instanceof net.minecraft.world.entity.projectile.Arrow arrow) {
                    arrow.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 75));
                    arrow.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 75));
                }
                helper.assertTrue(world.addFreshEntity(shot), "Could not launch effect projectile");
                shots.add(shot);
            }
        }).thenWaitUntil(() -> {
            helper.assertTrue(ItemEffects.has(targets.getFirst(), ItemEffects.GLOWING), "Spectral impact should apply Glowing");
            helper.assertTrue(ItemEffects.has(targets.get(1), ItemEffects.INVISIBLE), "Custom tipped impact should apply Invisibility");
            helper.assertTrue(body(targets.get(2)).getLevitationSpeed() > 0 && targets.get(2).getY() > p.getY() + 1.4,
                    "Shulker bullet probe: lift " + body(targets.get(2)).getLevitationSpeed() + ", target "
                            + targets.get(2).position() + ", shot " + shots.get(2).position());
            helper.assertTrue(ItemEffects.has(targets.get(3), ItemEffects.FIRE_RESISTANT), "Lingering potion did not create an effective cloud");
        }).thenExecute(() -> {
            shots.forEach(Entity::discard);
            area.close();
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 920)
    public static void verticalEffectsPersistOnTheEntityAndExpire(GameTestHelper helper) {
        var p = new BlockPos(870, 141, -494);
        var area = new MaterialGameTests.Fixture(helper, p, "vertical_effects");
        var world = helper.getLevel();
        for (int x = -1; x <= 8; x++) {
            area.floor(p.east(x), Blocks.STONE);
        }
        area.cleanOldDrops();
        var normal = new AtomicReference<ItemEntity>();
        var slow = new AtomicReference<ItemEntity>();
        var rising = area.drop(p.east(6), Items.BLACK_WOOL, 1.25);
        var expiry = new long[1];
        var speeds = new float[3];
        var frame = new int[1];
        var arrived = new int[2];
        var restored = new AtomicReference<ItemEntity>();
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(body(rising).isInWorld() && !body(rising).isActive(),
                "Levitation probe should start asleep")).thenExecute(() -> {
            normal.set(area.drop(p, Items.GRAY_WOOL, 9));
            slow.set(area.drop(p.east(3), Items.GRAY_WOOL, 9));
            ItemEffects.apply(slow.get(), new MobEffectInstance(MobEffects.SLOW_FALLING, 250));
            expiry[0] = world.getGameTime() + 100;
            ItemEffects.apply(rising, new MobEffectInstance(MobEffects.LEVITATION, 100, 170));
            ItemEffects.apply(rising, new MobEffectInstance(MobEffects.SLOW_FALLING, 160));
            ItemEffects.apply(rising, new MobEffectInstance(MobEffects.INVISIBILITY, 135));
        }).thenExecuteFor(37, () -> {
            int tick = ++frame[0];
            speeds[0] = Math.min(speeds[0], body(normal.get()).getLinearVelocity(new Vector3f()).y);
            speeds[1] = Math.min(speeds[1], body(slow.get()).getLinearVelocity(new Vector3f()).y);
            speeds[2] = Math.max(speeds[2], body(rising).getLinearVelocity(new Vector3f()).y);
            if (arrived[0] == 0 && normal.get().getY() < p.getY() + 1.3) arrived[0] = tick;
            if (arrived[1] == 0 && slow.get().getY() < p.getY() + 1.3) arrived[1] = tick;
        }).thenExecute(() -> {
            helper.assertTrue(rising.getY() > p.getY() + 3 && speeds[2] > 2 && speeds[2] < 5.5,
                    "Levitation should wake and lift the drop with a capped speed: " + Arrays.toString(speeds));
            helper.assertTrue(speeds[0] < -6 && arrived[1] == 0 && speeds[1] > -4,
                    "Slow Falling should retain the drop in the air with a bounded downward speed");
            var saved = rising.saveWithoutId(new CompoundTag());
            rising.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            var loaded = new ItemEntity(world, 0, 0, 0, ItemStack.EMPTY);
            loaded.load(saved);
            helper.assertTrue(world.addFreshEntity(loaded), "Could not restore the saved item");
            restored.set(loaded);
            helper.assertTrue(ItemEffects.has(loaded, ItemEffects.INVISIBLE), "Reload lost the visual effect");
            var copy = new ItemEntity(world, 0, 0, 0, loaded.getItem().copy());
            helper.assertTrue(((ItemEffectAccess) copy).dropz$getEffectState() == null, "Item effects leaked into the inventory stack");
        }).thenWaitUntil(() -> {
            var loaded = restored.get();
            helper.assertTrue(body(loaded).isInWorld() && body(loaded).getLevitationSpeed() == 0
                    && body(loaded).getSlowFallingResistance() > 0 && !body(rising).isInWorld(),
                    "Levitation should expire after reload while Slow Falling remains");
            helper.assertTrue(Math.abs(world.getGameTime() - expiry[0]) <= 3, "Reload shifted Levitation expiry");
        }).thenExecute(() -> {
            Dropz.LOGGER.info("DROPZ VERTICAL EFFECTS: ordinary/slow/levitation velocity samples {}, original expiry {}",
                    Arrays.toString(speeds), expiry[0]);
            restored.get().discard();
            area.close();
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "item_effect_rules", timeoutTicks = 800)
    public static void disablesEffectsIndependentlyAndRestrictsMerging(GameTestHelper helper) {
        var p = new BlockPos(898, 143, -533);
        var area = new MaterialGameTests.Fixture(helper, p, "effects_config");
        for (int x = -1; x <= 6; x++) area.floor(p.east(x), Blocks.STONE);
        area.cleanOldDrops();
        var first = area.drop(p, Items.HONEY_BLOCK, 1.25);
        var second = area.drop(p.east(2), Items.HONEY_BLOCK, 1.25);
        var previous = Config.gameplay();
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(body(first).isInWorld() && !body(first).isActive(),
                "Config fixture must rest before applying effects")).thenExecute(() -> {
            var glowing = new MobEffectInstance(MobEffects.GLOWING, 190);
            ItemEffects.apply(first, glowing);
            helper.assertTrue(!ItemEffects.canMerge(first, second), "An affected drop can merge into a clean stack");
            ItemEffects.apply(second, glowing);
            helper.assertTrue(ItemEffects.canMerge(first, second), "Equivalent effects should merge");
            var access = (dev.lazurite.dropz.mixin.common.access.ItemEntityAccess) first;
            access.invokeTryToMerge(second);
            helper.assertTrue(first.getItem().getCount() + second.getItem().getCount() == 2
                    || (first.isAlive() ? first : second).getItem().getCount() == 2, "Merge failed to conserve count");
            var merged = first.isAlive() ? first : second;
            merged.getItem().shrink(1);
            helper.assertTrue(ItemEffects.has(merged, ItemEffects.GLOWING), "Partial collection lost the remainder effect");
            helper.assertTrue(Config.save(rules(previous, false, true)), "Could not disable intrinsic properties");
            helper.runAfterDelay(120, () -> Config.save(previous));
        }).thenWaitUntil(() -> {
            var merged = first.isAlive() ? first : second;
            helper.assertTrue(body(merged).getFriction() == 1 && ItemEffects.has(merged, ItemEffects.GLOWING),
                    "Intrinsic toggle changed a temporary effect");
        }).thenExecute(() -> helper.assertTrue(Config.save(rules(previous, true, false)), "Could not disable item effects"))
        .thenWaitUntil(() -> {
            var merged = first.isAlive() ? first : second;
            helper.assertTrue(body(merged).getFriction() > 3 && ((ItemEffectAccess) merged).dropz$getEffectState() == null,
                    "Effect toggle must clear live effects while retaining intrinsic honey");
            helper.assertTrue(!ItemEffects.apply(merged, new MobEffectInstance(MobEffects.GLOWING, 100)), "Disabled effects allowed an application");
        }).thenExecute(() -> {
            Config.save(previous);
            area.close();
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 850)
    public static void temporaryFireResistanceProtectsFireSoulFireAndLava(GameTestHelper helper) {
        var p = new BlockPos(920, 143, -560);
        var area = new MaterialGameTests.Fixture(helper, p, "effect_fire");
        var world = helper.getLevel();
        var floors = List.of(p, p.east(4), p.east(8));
        area.floor(floors.get(0), Blocks.NETHERRACK);
        area.floor(floors.get(1), Blocks.SOUL_SOIL);
        area.floor(floors.get(2), Blocks.STONE);
        for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            area.floor(floors.get(2).relative(side), Blocks.STONE);
            area.floor(floors.get(2).relative(side).above(), Blocks.STONE);
        }
        area.cleanOldDrops();
        var fire = area.drop(p, Items.GRAY_WOOL, 1.2);
        var soul = area.drop(p.east(4), Items.GREEN_WOOL, 1.2);
        var lava = area.drop(p.east(8), Items.BLACK_WOOL, 1.2);
        var drops = List.of(fire, soul, lava);
        var peakLava = new float[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(drops.stream().allMatch(item -> !body(item).isActive()),
                "Fire probes should settle before lights and lava")).thenExecute(() -> {
            for (var drop : drops) ItemEffects.apply(drop, new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 115));
            world.setBlockAndUpdate(p.above(), Blocks.FIRE.defaultBlockState());
            world.setBlockAndUpdate(p.east(4).above(), Blocks.SOUL_FIRE.defaultBlockState());
            world.setBlockAndUpdate(p.east(8).above(), Blocks.LAVA.defaultBlockState());
        }).thenExecuteFor(55, () -> peakLava[0] = Math.max(peakLava[0], body(lava).getLavaImmersion()))
        .thenExecute(() -> {
            helper.assertTrue(drops.stream().allMatch(item -> item.isAlive() && item.fireImmune()), "Temporary immunity failed");
            helper.assertTrue(peakLava[0] > 0.08, "Fire-resistant drop did not physically enter lava");
            helper.assertTrue(!fire.hurt(world.damageSources().inFire(), 4), "Fire damage bypassed the temporary immunity");
        }).thenWaitUntil(() -> {
            for (var item : drops) {
                helper.assertTrue(item.isRemoved() && !body(item).isInWorld(), "Fire or lava should remove the expired drop and its body");
            }
        }).thenExecute(() -> {
            floors.forEach(pos -> world.removeBlock(pos.above(), false));
            area.close();
        }).thenSucceed();
    }

    private static Config.Gameplay rules(Config.Gameplay source, boolean materials, boolean effects) {
        return new Config.Gameplay(source.normalDropStrength(), source.enableSneakingThrows(), source.enableChargedThrowing(),
                source.chargeTickInterval(), source.doItemCombination(), source.doBuoyancy(), source.allowPersonalPickupModes(),
                source.enableEntityInteractions(), source.enableProjectileInteractions(), materials, effects,
                source.projectileInterception(), source.redstoneInteractions(), source.extensions());
    }

    private static void splash(MaterialGameTests.Fixture area, BlockPos floor, boolean lingering, MobEffectInstance... effects) {
        var level = area.level();
        var bottle = new ThrownPotion(level, floor.getX() + 0.82, floor.getY() + 2.4, floor.getZ() + 0.73);
        var stack = new ItemStack(lingering ? Items.LINGERING_POTION : Items.SPLASH_POTION);
        stack.set(DataComponents.POTION_CONTENTS, new PotionContents(Optional.empty(), Optional.empty(), List.of(effects)));
        bottle.setItem(stack);
        bottle.setDeltaMovement(0, -0.8, 0);
        level.addFreshEntity(bottle);
    }
}
