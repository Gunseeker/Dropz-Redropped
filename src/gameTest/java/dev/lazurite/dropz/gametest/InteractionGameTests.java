package dev.lazurite.dropz.gametest;

import com.jme3.math.Vector3f;
import dev.lazurite.dropz.Dropz;
import dev.lazurite.dropz.physics.EmbeddedArrows;
import dev.lazurite.dropz.physics.ItemPhysicsMaterial;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.block.TargetBlock;
import net.minecraft.world.level.block.entity.BellBlockEntity;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

import static dev.lazurite.dropz.gametest.MaterialGameTests.body;
import static dev.lazurite.dropz.physics.ItemPhysicsMaterial.*;

@GameTestHolder("dropz_test")
@PrefixGameTestTemplate(false)
public final class InteractionGameTests {
    @GameTest(template = "empty", timeoutTicks = 450)
    public static void canonicalTagsComposeAndUpdateExistingBodies(GameTestHelper helper) {
        var origin = new BlockPos(1050, 145, -620);
        var area = new MaterialGameTests.Fixture(helper, origin, "tag_composition");
        area.floor(origin, Blocks.STONE);
        var stack = new ItemStack(Items.FERMENTED_SPIDER_EYE);
        var profile = ItemPhysicsMaterial.forStack(stack, true);
        helper.assertValueEqual(profile.properties(), SLIPPERY | BOUNCY | STICKY | FLUTTERING | SLOW_MOTION,
                "All five material properties should compose");
        helper.assertValueEqual(ItemPhysicsMaterial.forStack(new ItemStack(Items.BRICK), true).properties(),
                FLUTTERING, "Fluttering alone should not add slow falling");
        for (var item : List.of(Items.ICE, Items.PACKED_ICE, Items.BLUE_ICE)) {
            helper.assertValueEqual(ItemPhysicsMaterial.forStack(new ItemStack(item), true).properties(), SLIPPERY, "Dropped ice profile");
        }
        for (var item : List.of(Items.SLIME_BLOCK, Items.SLIME_BALL)) {
            helper.assertValueEqual(ItemPhysicsMaterial.forStack(new ItemStack(item), true).properties(), BOUNCY, "Slime profile");
        }
        for (var item : List.of(Items.PAPER, Items.MAP, Items.FILLED_MAP, Items.NAME_TAG, Items.FEATHER, Items.DRIED_KELP, Items.ELYTRA)) {
            helper.assertValueEqual(ItemPhysicsMaterial.forStack(new ItemStack(item), true).properties(),
                    FLUTTERING, "Shared light item profile");
        }
        for (var item : List.of(Items.PHANTOM_MEMBRANE, Items.WIND_CHARGE)) {
            helper.assertValueEqual(ItemPhysicsMaterial.forStack(new ItemStack(item), true).properties(), SLOW_MOTION, "Slow motion only");
        }
        helper.assertValueEqual(ItemPhysicsMaterial.forStack(new ItemStack(Items.HONEY_BLOCK), true).properties(), STICKY, "Honey profile");
        var item = area.drop(origin, stack, 2.5);
        var rigidBody = body(item);
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(rigidBody.isInWorld() && rigidBody.absorbsImpacts() && rigidBody.getFriction() == 4f
                    && rigidBody.getAerodynamics() != null && rigidBody.getTimeScale() == 0.5f,
                    "Sticky must take precedence while keeping flutter and slow motion");
        }).thenExecute(() -> item.setItem(new ItemStack(Items.BOOK))).thenWaitUntil(() ->
                helper.assertTrue(body(item) == rigidBody && !rigidBody.absorbsImpacts() && rigidBody.getFriction() == 1f
                        && rigidBody.getAerodynamics() == null && rigidBody.getTimeScale() == 1,
                        "An ordinary stack should reset physical properties on the same body"))
                .thenExecute(area::close).thenSucceed();
    }

    @GameTest(template = "empty", batch = "arrow_ordering", timeoutTicks = 450)
    public static void closestDropShieldsEntityAndRecoversOneArrow(GameTestHelper helper) {
        // Keep the lane above the other fixtures and their moving drops.
        var origin = new BlockPos(1110, 260, -688);
        var area = new MaterialGameTests.Fixture(helper, origin, "arrow_ordering");
        var level = helper.getLevel();
        for (int x = -1; x <= 8; x++) {
            var floor = origin.east(x);
            area.floor(floor, Blocks.STONE);
            for (int z = -1; z <= 1; z++) {
                for (int y = 1; y <= 3; y++) level.removeBlock(floor.offset(0, y, z), false);
            }
        }
        var near = area.drop(origin.east(2), Items.STONE, 1.35);
        var far = area.drop(origin.east(4), Items.POLISHED_ANDESITE, 1.35);
        var lane = new AABB(origin.west(2)).expandTowards(11, 3, 0).inflate(1);
        area.cleanOldDrops();
        level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, lane,
                entity -> entity != near && entity != far && !(entity instanceof net.minecraft.world.entity.player.Player))
                .forEach(net.minecraft.world.entity.Entity::discard);
        var victim = EntityType.PIG.create(level);
        victim.setNoAi(true);
        victim.setPos(origin.getX() + 5.5, origin.getY() + 1.0, origin.getZ() + 0.5);
        level.addFreshEntity(victim);
        var arrow = EntityType.ARROW.create(level);
        arrow.pickup = AbstractArrow.Pickup.ALLOWED;
        var flight = new net.minecraft.world.entity.projectile.Arrow[1];
        var saved = new CompoundTag();
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(body(near).isInWorld() && body(far).isInWorld(), "Drops should be ready");
            MaterialGameTests.awaitPhysics(body(near));
            helper.assertTrue(!body(near).isActive() && !body(far).isActive()
                            && near.getY() < origin.getY() + 1.28 && far.getY() < origin.getY() + 1.28,
                    "Ordering probes should be settled on the lane, at " + near.position() + " and " + far.position());
        }).thenExecute(() -> {
            // Cleaning an old host can create loose arrows while this test world loads.
            level.getEntitiesOfClass(ItemEntity.class, lane, item -> item != near && item != far)
                    .forEach(ItemEntity::discard);
        }).thenIdle(2).thenExecute(() -> {
            level.getEntitiesOfClass(ItemEntity.class, lane, item -> item != near && item != far)
                    .forEach(ItemEntity::discard);
            launch(level, origin, near, arrow);
        }).thenWaitUntil(() -> {
            var arrows = EmbeddedArrows.get(near);
            helper.assertTrue(arrow.isRemoved() && arrows != null && arrows.size() == 1,
                    "Nearest stack should intercept the arrow at " + near.position() + ", arrow " + arrow.position()
                            + ", far attachments " + EmbeddedArrows.get(far) + ", victim health " + victim.getHealth());
            helper.assertTrue(EmbeddedArrows.get(far) == null && victim.getHealth() == victim.getMaxHealth(),
                    "A stopped projectile should not strike a farther stack or living target");
            helper.assertTrue(arrows.getFirst().valid() && arrows.getFirst().recoverable(), "Attachment should be local and recoverable");
            EmbeddedArrows.save(near, saved);
        }).thenExecute(() -> {
            var loaded = new ItemEntity(level, near.getX(), near.getY(), near.getZ(), near.getItem().copy());
            EmbeddedArrows.load(loaded, saved);
            var restored = EmbeddedArrows.get(loaded);
            helper.assertTrue(restored != null && restored.size() == 1 && restored.getFirst().recoverable()
                    && restored.getFirst().stack().is(Items.ARROW), "Attachment should round-trip through NBT");
            near.discard();
            near.discard();
        }).thenWaitUntil(() -> {
            int recovered = level.getEntitiesOfClass(ItemEntity.class, new AABB(origin).inflate(8),
                    item -> item.isAlive() && item.getItem().is(Items.ARROW)).stream().mapToInt(item -> item.getItem().getCount()).sum();
            helper.assertValueEqual(recovered, 1, "Removal must release one recoverable arrow");
        }).thenExecute(() -> {
            var moved = body(far).getPhysicsLocation(new Vector3f());
            victim.setPos(origin.getX() + 1.9, origin.getY() + 1.0, moved.z);
            flight[0] = EntityType.ARROW.create(level);
            launch(level, origin, far, flight[0]);
        }).thenWaitUntil(() -> {
            helper.assertTrue(victim.getHealth() < victim.getMaxHealth() && EmbeddedArrows.get(far) == null,
                    "A living target in front of an item should receive the ordinary hit");
        }).thenExecute(() -> {
            victim.discard();
            flight[0].discard();
            level.getEntitiesOfClass(ItemEntity.class, new AABB(origin).inflate(8), item -> item.getItem().is(Items.ARROW))
                    .forEach(ItemEntity::discard);
            area.close();
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void hopperPartiallyCollectsHostAndRecoversOnlyEligibleArrows(GameTestHelper helper) {
        var origin = new BlockPos(1242, 142, -711);
        var area = new MaterialGameTests.Fixture(helper, origin, "arrow_hopper");
        area.floor(origin, Blocks.STONE);
        var item = area.drop(origin, new ItemStack(Items.WHITE_WOOL, 3), 1.7);
        area.cleanOldDrops();
        var pose = new net.minecraft.world.phys.Vec3(1, 0, 0);
        var attached = new java.util.ArrayList<>(List.of(
                new EmbeddedArrows.Attachment(new ItemStack(Items.ARROW), true, pose.scale(-0.125), pose),
                new EmbeddedArrows.Attachment(new ItemStack(Items.SPECTRAL_ARROW), false, pose.scale(-0.125), pose)));
        ((EmbeddedArrows.Holder) item).dropz$setArrows(attached);
        var hopper = new net.minecraft.world.SimpleContainer(5);
        for (int i = 0; i < 4; i++) hopper.setItem(i, new ItemStack(Items.STONE, 64));
        hopper.setItem(4, new ItemStack(Items.WHITE_WOOL, 63));
        helper.startSequence().thenExecute(() -> {
            boolean collected = net.minecraft.world.level.block.entity.HopperBlockEntity.addItem(hopper, item);
            helper.assertTrue(!collected && item.isAlive() && item.getItem().getCount() == 2
                    && EmbeddedArrows.get(item).size() == 2, "Partial automation pickup must keep both attachments");
            helper.assertValueEqual(hopper.getItem(4).getCount(), 64, "Partial pickup must transfer exactly one item");
            hopper.setItem(4, ItemStack.EMPTY);
            helper.assertTrue(net.minecraft.world.level.block.entity.HopperBlockEntity.addItem(hopper, item)
                    && item.isRemoved(), "Full pickup must remove the host");
            helper.assertValueEqual(hopper.getItem(4).getCount(), 2, "Full pickup must transfer the remainder");
        }).thenWaitUntil(() -> {
            var arrows = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(origin).inflate(3),
                    probe -> probe.getItem().is(Items.ARROW) || probe.getItem().is(Items.SPECTRAL_ARROW));
            helper.assertTrue(arrows.size() == 1 && arrows.getFirst().getItem().is(Items.ARROW)
                    && arrows.getFirst().getItem().getCount() == 1, "Automation must release one arrow and no creative-only arrow");
            arrows.getFirst().discard();
        }).thenExecute(area::close).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 450)
    public static void interceptedEggsUseVanillaHatching(GameTestHelper helper) {
        var origin = new BlockPos(1211, 144, -671);
        var area = new MaterialGameTests.Fixture(helper, origin, "intercepted_eggs");
        var level = helper.getLevel();
        for (int offset = -1; offset <= 6; offset++) {
            area.floor(origin.east(offset), Blocks.STONE);
            area.floor(origin.east(offset).south(4), Blocks.STONE);
        }
        var bounds = new AABB(origin).inflate(9);
        level.getEntitiesOfClass(net.minecraft.world.entity.animal.Chicken.class, bounds).forEach(chicken -> chicken.discard());
        var hatch = area.drop(origin.east(2), Items.WHITE_WOOL, 1.4);
        var noHatch = area.drop(origin.east(2).south(4), Items.BLACK_WOOL, 1.4);
        area.cleanOldDrops();
        var eggs = List.of(EntityType.EGG.create(level), EntityType.EGG.create(level));
        var expected = new int[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(body(hatch).isInWorld() && !body(hatch).isActive()
                        && body(noHatch).isInWorld() && !body(noHatch).isActive(), "Egg probes must be settled"))
                .thenExecute(() -> {
                    long seed;
                    var seeds = new java.util.Random(2026);
                    net.minecraft.util.RandomSource probe;
                    do {
                        seed = seeds.nextLong();
                        probe = net.minecraft.util.RandomSource.create(seed);
                    } while (probe.nextInt(8) != 0);
                    expected[0] = probe.nextInt(32) == 0 ? 4 : 1;
                    eggs.getFirst().getRandom().setSeed(seed);
                    eggs.getLast().getRandom().setSeed(42L);
                    for (int index = 0; index < eggs.size(); index++) {
                        var egg = eggs.get(index);
                        var center = body(index == 0 ? hatch : noHatch).getPhysicsLocation(new Vector3f());
                        egg.setPos(origin.getX() + 0.5, center.y, center.z);
                        egg.setDeltaMovement(4, 0, 0);
                        helper.assertTrue(level.addFreshEntity(egg), "Could not launch egg probe");
                    }
                }).thenWaitUntil(() -> {
                    helper.assertTrue(eggs.stream().allMatch(egg -> egg.isRemoved()) && hatch.isAlive() && noHatch.isAlive(),
                            "Eggs should break while conserving both dropped stacks");
                    var chickens = level.getEntitiesOfClass(net.minecraft.world.entity.animal.Chicken.class, bounds);
                    helper.assertValueEqual(chickens.size(), expected[0], "Vanilla egg draw should hatch exactly once");
                    helper.assertTrue(chickens.stream().allMatch(chicken -> chicken.isBaby() && chicken.getZ() < origin.getZ() + 2),
                            "Only the successful egg should produce chicks at the impact");
                    chickens.forEach(chicken -> chicken.discard());
                }).thenExecute(area::close).thenSucceed();
    }

    private static void launch(net.minecraft.server.level.ServerLevel level, BlockPos origin, ItemEntity host,
                               AbstractArrow arrow) {
        var center = body(host).getCurrentMinecraftBoundingBox().getCenter();
        arrow.setPos(origin.getX() + 0.6, center.y, center.z);
        arrow.setNoGravity(true);
        arrow.setDeltaMovement(7, 0, 0);
        level.addFreshEntity(arrow);
    }

    @GameTest(template = "empty", timeoutTicks = 550)
    public static void physicalImpactsActivateVanillaBlocks(GameTestHelper helper) {
        var origin = new BlockPos(1165, 144, -744);
        var area = new MaterialGameTests.Fixture(helper, origin, "interactive_blocks");
        var level = helper.getLevel();
        var center = origin.east(2).above();
        var edge = center.south(4);
        var oak = center.south(8);
        var stone = center.south(12);
        var bell = center.south(18);
        var plate = center.south(22);
        var weighted = center.south(26);
        var wire = center.south(30);
        for (var pos : List.of(center, edge, oak, stone, bell, plate, weighted, wire)) {
            for (int x = -3; x <= 2; x++) {
                for (int z = -2; z <= 2; z++) area.floor(pos.below().offset(x, 0, z), Blocks.STONE);
            }
        }
        level.setBlockAndUpdate(center, Blocks.TARGET.defaultBlockState());
        level.setBlockAndUpdate(edge, Blocks.TARGET.defaultBlockState());
        level.setBlockAndUpdate(oak, Blocks.OAK_BUTTON.defaultBlockState().setValue(ButtonBlock.FACE, AttachFace.FLOOR));
        level.setBlockAndUpdate(stone, Blocks.POLISHED_BLACKSTONE_BUTTON.defaultBlockState().setValue(ButtonBlock.FACE, AttachFace.FLOOR));
        level.setBlockAndUpdate(bell, Blocks.BELL.defaultBlockState().setValue(BellBlock.FACING, Direction.NORTH));
        level.setBlockAndUpdate(plate, Blocks.OAK_PRESSURE_PLATE.defaultBlockState());
        level.setBlockAndUpdate(weighted, Blocks.LIGHT_WEIGHTED_PRESSURE_PLATE.defaultBlockState());
        level.setBlockAndUpdate(wire, Blocks.TRIPWIRE.defaultBlockState());
        var centerDrop = area.drop(center.below().west(), Items.WHITE_WOOL, 1.56);
        var edgeDrop = area.drop(edge.below().west(), Items.WHITE_WOOL, 1.56);
        edgeDrop.setPos(edge.getX() - 0.5, edge.getY() + 0.55, edge.getZ() + 0.13);
        var oakDrop = area.drop(oak.below(), Items.WHITE_WOOL, 3.8);
        var stoneDrop = area.drop(stone.below(), Items.WHITE_WOOL, 3.8);
        var bellDrop = area.drop(bell.below().north(), Items.WHITE_WOOL, 1.48);
        var plateDrop = area.drop(plate.below(), Items.BOOK, 2);
        var weightedDrop = area.drop(weighted.below(), Items.BOOK, 2);
        var wireDrop = area.drop(wire.below(), Items.BOOK, 2);
        var bellEntity = (BellBlockEntity) level.getBlockEntity(bell);
        var probes = List.of(centerDrop, edgeDrop, oakDrop, stoneDrop, bellDrop, plateDrop, weightedDrop, wireDrop);
        // Changing supports during fixture setup can dislodge blocks left by an earlier run.
        var lanes = new AABB(origin).expandTowards(8, 6, 34).inflate(4);
        level.getEntitiesOfClass(ItemEntity.class, lanes, drop -> !probes.contains(drop)).forEach(ItemEntity::discard);
        int[] powers = new int[2];
        int[] powersAt = new int[1];
        int[] woodPulse = new int[1];
        boolean[] blackstonePowered = new boolean[1];
        helper.startSequence().thenExecuteFor(5, () ->
                level.getEntitiesOfClass(ItemEntity.class, lanes, drop -> !probes.contains(drop)).forEach(ItemEntity::discard)
        ).thenWaitUntil(() -> {
            for (var item : List.of(centerDrop, edgeDrop, bellDrop)) {
                helper.assertTrue(body(item).isInWorld(), "Impact probe needs an initialized body");
            }
        }).thenExecute(() -> {
            propel(centerDrop, 14, 0, 0);
            propel(edgeDrop, 14, 0, 0);
            propel(bellDrop, 0, 0, 12);
        }).thenExecuteFor(70, () -> {
            int a = level.getBlockState(center).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.POWER);
            int b = level.getBlockState(edge).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.POWER);
            powers[0] = Math.max(powers[0], a);
            powers[1] = Math.max(powers[1], b);
            if (a > 0) powersAt[0]++;
            if (level.getBlockState(oak).getValue(ButtonBlock.POWERED)) woodPulse[0]++;
            blackstonePowered[0] |= level.getBlockState(stone).getValue(ButtonBlock.POWERED);
        }).thenExecute(() -> {
            Dropz.LOGGER.info("DROPZ IMPACT BLOCKS: center {}, edge {}, target pulse {} ticks, bell {} from {}",
                    powers[0], powers[1], powersAt[0], bellEntity.shaking, bellEntity.clickDirection);
            Dropz.LOGGER.info("DROPZ BUTTON PROBE: {} powered ticks, item {}, oak {}, bell probe {}", woodPulse[0],
                    oakDrop.position(), level.getBlockState(oak), bellDrop.position());
            helper.assertTrue(woodPulse[0] >= 29 && woodPulse[0] <= 31, "Wooden button should press for the vanilla duration: " + woodPulse[0]);
            helper.assertTrue(powers[0] > powers[1] && powers[1] > 0, "Target should grade impact accuracy");
            helper.assertTrue(powersAt[0] >= 7 && powersAt[0] <= 9, "Target should produce one vanilla-length pulse");
            helper.assertTrue(bellEntity.clickDirection == Direction.NORTH && !bellEntity.shaking, "Bell should ring in the hit direction and stop");
            helper.assertTrue(!blackstonePowered[0], "Blackstone button should not be activated");
            helper.assertTrue(!level.getBlockState(oak).getValue(ButtonBlock.POWERED), "Wooden button should reset without resting-item retriggers");
            helper.assertTrue(level.getBlockState(plate).getValue(PressurePlateBlock.POWERED), "Wooden pressure plate should see a physical item");
            helper.assertTrue(level.getBlockState(weighted).getValue(net.minecraft.world.level.block.WeightedPressurePlateBlock.POWER) > 0,
                    "Weighted pressure plate should see a physical item");
            helper.assertTrue(level.getBlockState(wire).getValue(net.minecraft.world.level.block.TripWireBlock.POWERED),
                    "Tripwire should see a physical item");
            area.close();
        }).thenSucceed();
    }

    private static void propel(ItemEntity item, float x, float y, float z) {
        var body = body(item);
        body.getSpace().updateEntityBody(body, target -> {
            target.setLinearVelocity(new Vector3f(x, y, z));
            target.activate();
        });
    }
}
