package dev.lazurite.dropz.gametest;

import dev.lazurite.dropz.Dropz;
import dev.lazurite.dropz.effect.ItemEffects;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import dev.lazurite.dropz.pickup.PickupMode;
import dev.lazurite.dropz.pickup.ServerPickup;
import dev.lazurite.rayon.api.EntityPhysicsElement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static dev.lazurite.dropz.gametest.MaterialGameTests.body;

@GameTestHolder("dropz_test")
@PrefixGameTestTemplate(false)
public final class InteropGameTests {
    @GameTest(template = "empty", timeoutTicks = 750)
    public static void externalItemMovementHopperCollectionAndRemoval(GameTestHelper helper) {
        var origin = new BlockPos(513, 140, -418);
        var world = helper.getLevel();
        var area = new MaterialGameTests.Fixture(helper, origin, "interop");
        for (int x = -2; x <= 10; x++) {
            area.floor(origin.east(x), Blocks.STONE);
        }
        var hopperPos = origin.south(3);
        area.force(hopperPos);
        area.floor(hopperPos, Blocks.HOPPER);
        area.cleanOldDrops();
        ((HopperBlockEntity) world.getBlockEntity(hopperPos)).clearContent();
        var item = area.drop(origin, new ItemStack(Items.GOLD_INGOT, 3), 1.25);
        var hopperDrop = area.drop(hopperPos, new ItemStack(Items.IRON_NUGGET, 13), 2.4);
        var itemBody = body(item);
        var hopperBody = body(hopperDrop);
        ItemEffects.apply(hopperDrop, new MobEffectInstance(MobEffects.INVISIBILITY, 160));
        ItemEffects.apply(hopperDrop, new MobEffectInstance(MobEffects.GLOWING, 160));
        var testPlayer = new net.neoforged.neoforge.common.util.FakePlayer(world,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DropzAutomation"));
        ServerPickup.setPreference(testPlayer, PickupMode.DISABLED);
        var start = new double[1];
        helper.startSequence().thenExecuteFor(12, area::cleanOldDrops).thenWaitUntil(() -> {
            helper.assertTrue(item.onGround() && !itemBody.isActive(), "A resting item's vanilla ground state should match its body");
            helper.assertTrue(world.getEntity(item.getUUID()) == item, "The original item must remain registered");
            var center = item.getBoundingBox().getCenter();
            var pose = itemBody.getCurrentMinecraftBoundingBox().getCenter();
            helper.assertTrue(center.distanceTo(pose) < 0.004, "Vanilla bounds should follow the physical body");
            helper.assertTrue(world.getEntitiesOfClass(ItemEntity.class, item.getBoundingBox().inflate(0.01)).contains(item),
                    "Vanilla entity searches must find the same item");
        }).thenExecute(() -> {
            start[0] = item.getX();
            item.setDeltaMovement(0.18, 0.12, 0);
            item.move(MoverType.SELF, new Vec3(0.18, 0.12, 0));
        }).thenWaitUntil(() -> {
            helper.assertTrue(item.getX() > start[0] + 0.18, "An external velocity must move the physical item");
            helper.assertTrue(item.getDeltaMovement().x < 0.24, "A move following the same velocity doubled the motion");
            helper.assertTrue(hopperDrop.isRemoved() && !hopperBody.isInWorld(), "Hopper insertion must remove the consumed body");
            var hopper = (HopperBlockEntity) world.getBlockEntity(hopperPos);
            helper.assertValueEqual(hopper.countItem(Items.IRON_NUGGET), 13, "Hopper insertion conserved the item stack");
        }).thenExecute(() -> {
            item.playerTouch(testPlayer);
            helper.assertTrue(item.isAlive(), "Disabled pickup should keep direct player contact blocked");
            item.setItem(new ItemStack(Items.GOLD_INGOT, 2));
            helper.assertValueEqual(item.getItem().getCount(), 2, "The vanilla stack is authoritative after partial external collection");
            item.discard();
        }).thenWaitUntil(() -> helper.assertTrue(!itemBody.isInWorld(), "External discard left a physics body"))
                .thenExecute(() -> {
                    net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(
                            new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(testPlayer));
                    Dropz.LOGGER.info("DROPZ INTEROP PASS: original item identity, physical bounds, external movement, 13 hopper items, and body cleanup");
                    area.close();
                }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void destroysItemsInVanillaAndBurntFire(GameTestHelper helper) {
        var origin = new BlockPos(545, 140, -449);
        var world = helper.getLevel();
        var area = new MaterialGameTests.Fixture(helper, origin, "fire");
        boolean burnt = ModList.get().isLoaded("burnt");
        var a = origin;
        var b = origin.south(3);
        var c = origin.south(6);
        area.floor(a, Blocks.NETHERRACK);
        area.floor(b, Blocks.SOUL_SOIL);
        area.floor(c, burnt ? Blocks.OAK_PLANKS : Blocks.NETHERRACK);
        for (var pos : List.of(a, b, c)) {
            for (var direction : Direction.Plane.HORIZONTAL) {
                area.floor(pos.relative(direction), Blocks.STONE);
            }
        }
        var fire = area.drop(a, Items.PAPER, 1.08);
        var soul = area.drop(b, Items.STICK, 1.08);
        var variant = area.drop(c, new ItemStack(Items.PAPER, 4), 1.08);
        var netherite = area.drop(b.east(), Items.NETHERITE_SWORD, 1.25);
        var temporaryFloor = c.west();
        area.floor(temporaryFloor, burnt ? Blocks.OAK_PLANKS : Blocks.NETHERRACK);
        var temporary = area.drop(temporaryFloor, Items.PAPER, 1.12);
        ItemEffects.apply(temporary, new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 250));
        var protectedStack = new ItemStack(DropzGameTests.OFFSET_PROBE.get(), 3);
        protectedStack.set(DataComponents.FIRE_RESISTANT, net.minecraft.util.Unit.INSTANCE);
        var immune = area.drop(c.east(), protectedStack, 1.08);
        var bodies = List.of(body(fire), body(soul), body(variant));
        var seen = new boolean[1];
        helper.startSequence().thenExecuteFor(20, area::cleanOldDrops).thenWaitUntil(() -> {
            helper.assertTrue(fire.onGround() && variant.onGround() && !body(fire).isActive() && !body(variant).isActive(),
                    "Fire should reach sleeping items");
        }).thenExecute(() -> {
            for (var pos : List.of(a, b, c, b.east(), c.east(), temporaryFloor)) {
                if (burnt && (pos.equals(b) || pos.equals(b.east()))) {
                    world.setBlockAndUpdate(pos.above(), Blocks.SOUL_FIRE.defaultBlockState());
                } else {
                    light(helper, pos);
                }
            }
        }).thenExecuteFor(45, () -> {
            if (burnt && List.of(c, c.above()).stream().map(world::getBlockState)
                    .map(BlockState::getBlock).map(BuiltInRegistries.BLOCK::getKey).anyMatch(id -> id.getNamespace().equals("burnt"))) {
                seen[0] = true;
            }
        }).thenWaitUntil(() -> {
            helper.assertTrue(!burnt || seen[0], "Burnt must replace flint-and-steel fire in the oak fixture");
            helper.assertTrue(fire.isRemoved() && soul.isRemoved() && variant.isRemoved(), "All ordinary fire probes should be destroyed");
            helper.assertTrue(bodies.stream().noneMatch(dev.lazurite.rayon.impl.bullet.collision.body.EntityRigidBody::isInWorld),
                    "Fire destruction left a physics body");
            helper.assertTrue(temporary.isAlive() && temporary.fireImmune() && !temporary.getItem().has(DataComponents.FIRE_RESISTANT),
                    "Entity-only Fire Resistance did not protect the item");
            helper.assertTrue(netherite.isAlive() && immune.isAlive(), "Fire resistance must protect vanilla and component-defined items");
        }).thenExecute(() -> {
            Dropz.LOGGER.info("DROPZ FIRE PASS: vanilla fire, soul fire, Burnt replacement={}, sleeping drops and fire resistance", burnt);
            for (var pos : List.of(a, b, c, b.east(), c.east(), temporaryFloor)) {
                world.removeBlock(pos.above(), false);
                world.removeBlock(pos, false);
            }
            area.close();
        }).thenSucceed();
    }

    private static void light(GameTestHelper helper, BlockPos floor) {
        var world = helper.getLevel();
        var player = FakePlayerFactory.getMinecraft(world);
        var lighter = new ItemStack(Items.FLINT_AND_STEEL);
        var previous = player.getMainHandItem();
        player.setItemInHand(InteractionHand.MAIN_HAND, lighter);
        try {
            lighter.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atBottomCenterOf(floor.above()), Direction.UP, floor, false)));
        } finally {
            player.setItemInHand(InteractionHand.MAIN_HAND, previous);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 1050)
    public static void createBeltConsumesTransportsAndEjectsTheOriginalStack(GameTestHelper helper) {
        if (!ModList.get().isLoaded("create")) {
            helper.succeed();
            return;
        }
        var origin = new BlockPos(587, 141, -464);
        var world = helper.getLevel();
        var area = new MaterialGameTests.Fixture(helper, origin, "belt");
        var belt = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("create", "belt"));
        var path = List.of(origin, origin.east(), origin.east(2), origin.east(3), origin.east(4), origin.east(5));
        for (int i = -3; i <= 9; i++) {
            area.floor(origin.east(i).below(), Blocks.STONE);
        }
        path.forEach(pos -> world.removeBlock(pos, false));
        for (int i = 0; i < path.size(); i++) {
            var state = belt.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
            world.setBlockAndUpdate(path.get(i), setProperty(state, "part", i == 0 ? "start" : i == path.size() - 1 ? "end" : "middle"));
        }

        var motor = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("create", "creative_motor"));
        var motorPos = origin.north();
        world.removeBlock(motorPos, false);
        var charged = new AtomicReference<ItemEntity>();
        var label = Component.literal("Dropz Create transfer probe");
        // An oversized fixture exercises the real Create handler's partial-insertion path.
        var marker = new ItemStack(Items.DIAMOND, 75);
        marker.set(DataComponents.CUSTOM_NAME, label);
        var bound = new AABB(origin).inflate(9);
        var ejected = new java.util.ArrayList<ItemEntity>();
        helper.startSequence().thenExecuteFor(12, area::cleanOldDrops).thenWaitUntil(() -> {
            var handler = world.getCapability(Capabilities.ItemHandler.BLOCK, path.get(2), null);
            helper.assertTrue(handler != null && kineticSpeed(world.getBlockEntity(origin)) == 0,
                    "Belt should be initialized and stopped");
        }).thenExecute(() -> {
            world.getEntitiesOfClass(ItemEntity.class, bound, item -> item.getItem().getHoverName().equals(label)).forEach(ItemEntity::discard);
            var handler = world.getCapability(Capabilities.ItemHandler.BLOCK, path.get(2), null);
            helper.assertTrue(handler.insertItem(0, new ItemStack(Items.BRICK), false).isEmpty(),
                    "Could not occupy the stopped belt with a native stack");
            charged.set(area.drop(path.get(2), marker.copy(), 3.2));
            ItemEffects.apply(charged.get(), new MobEffectInstance(MobEffects.INVISIBILITY, 475));
        }).thenWaitUntil(() -> {
            var item = charged.get();
            helper.assertTrue(item.isAlive() && !body(item).isActive(), "A stationary occupied belt must leave the drop in the world");
            helper.assertValueEqual(item.getItem().getCount(), 75, "A full belt must preserve the original count");
        }).thenExecute(() -> world.setBlockAndUpdate(motorPos,
                motor.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.SOUTH)))
        .thenWaitUntil(() -> {
            var item = charged.get();
            helper.assertTrue(Math.abs(kineticSpeed(world.getBlockEntity(origin))) > 0, "The real Create motor must drive the belt");
            helper.assertTrue(item.isAlive() && body(item).isInWorld() && item.getItem().getCount() == 11
                    && ItemStack.isSameItemSameComponents(item.getItem(), marker) && ItemEffects.has(item, ItemEffects.INVISIBLE),
                    "The first insertion must leave the original 11-item remainder, body, and temporary effect");
        }).thenWaitUntil(() -> {
            var item = charged.get();
            helper.assertTrue(item.isRemoved() && !body(item).isInWorld(), "Create must consume the original entity and release its body");
        }).thenWaitUntil(() -> {
            var escaped = world.getEntitiesOfClass(ItemEntity.class, bound, item -> item != charged.get()
                    && item.getItem().getHoverName().equals(label) && body(item).isInWorld());
            helper.assertTrue(escaped.stream().noneMatch(item -> ItemEffects.has(item, ItemEffects.INVISIBLE)),
                    "Ejected stacks picked up a transient effect from inventory");
            helper.assertTrue(escaped.stream().allMatch(item -> ItemStack.isSameItemSameComponents(item.getItem(), marker)),
                    "Create transport must retain the original stack components");
            helper.assertValueEqual(escaped.stream().mapToInt(item -> item.getItem().getCount()).sum(), 75,
                    "Create belt must eject exactly the accepted item count");
            ejected.addAll(escaped);
        }).thenExecute(() -> {
            Dropz.LOGGER.info("DROPZ CREATE PASS: stopped occupied belt preserved the drop, then native insertion and ejection conserved 75 named diamonds");
            ejected.forEach(ItemEntity::discard);
            world.removeBlock(motorPos, false);
            path.forEach(pos -> world.removeBlock(pos, false));
            area.close();
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 850)
    public static void createFanMovesTheOriginalSleepingItem(GameTestHelper helper) {
        if (!ModList.get().isLoaded("create")) {
            helper.succeed();
            return;
        }
        var origin = new BlockPos(618, 141, -489);
        var world = helper.getLevel();
        var area = new MaterialGameTests.Fixture(helper, origin, "fan");
        var fan = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("create", "encased_fan"));
        var motor = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("create", "creative_motor"));
        for (int x = -2; x <= 12; x++) {
            area.floor(origin.east(x).below(), Blocks.ICE);
        }
        world.removeBlock(origin.west(), false);
        world.setBlockAndUpdate(origin, fan.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST));
        area.cleanOldDrops();
        var item = area.drop(origin.east().below(), Items.PAPER, 1.4);
        var rigidBody = body(item);
        var start = new double[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(rigidBody.isInWorld() && !rigidBody.isActive(),
                "The unpowered fan should leave its item asleep")).thenExecute(() -> {
            start[0] = item.getX();
            world.setBlockAndUpdate(origin.west(), motor.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST));
        }).thenWaitUntil(() -> {
            helper.assertTrue(Math.abs(kineticSpeed(world.getBlockEntity(origin))) > 0, "The native motor must run the encased fan");
            helper.assertTrue(Math.abs(item.getX() - start[0]) > 0.35 && rigidBody.isInWorld()
                    && world.getEntity(item.getUUID()) == item, "The powered fan should move the original item: current velocity "
                    + item.getDeltaMovement() + " and speed " + kineticSpeed(world.getBlockEntity(origin)) + " RPM");
        }).thenExecute(() -> {
            Dropz.LOGGER.info("DROPZ CREATE FAN PASS: native air current moved a sleeping drop {} blocks", Math.abs(item.getX() - start[0]));
            world.removeBlock(origin.west(), false);
            world.removeBlock(origin, false);
            area.close();
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 850)
    public static void enderIoVacuumChestAttractsAndCollectsAnItemEntity(GameTestHelper helper) {
        if (!ModList.get().isLoaded("enderio")) {
            helper.succeed();
            return;
        }
        var origin = new BlockPos(640, 140, -440);
        var world = helper.getLevel();
        var area = new MaterialGameTests.Fixture(helper, origin, "vacuum");
        var chest = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("enderio", "vacuum_chest"));
        area.force(origin);
        area.cleanOldDrops();
        for (int x = -1; x <= 5; x++) {
            area.floor(origin.east(x).below(), Blocks.STONE);
        }
        var stack = new ItemStack(Items.LAPIS_LAZULI, 19);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Dropz vacuum collection probe"));
        var item = area.drop(origin.east(3).below(), stack.copy(), 1.6);
        ItemEffects.apply(item, new MobEffectInstance(MobEffects.GLOWING, 400));
        var rigidBody = body(item);
        var start = new double[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(rigidBody.isInWorld() && !rigidBody.isActive(),
                "Vacuum probe should start asleep")).thenExecute(() -> {
            start[0] = item.getX();
            world.setBlockAndUpdate(origin, chest.defaultBlockState());
        }).thenWaitUntil(() -> {
            helper.assertTrue(item.getX() < start[0] - 0.25, "The vacuum must move the original entity toward the chest");
            helper.assertTrue(item.isRemoved() && !rigidBody.isInWorld(), "The vacuum must consume the entity and release its body");
            var inventory = world.getCapability(Capabilities.ItemHandler.BLOCK, origin, Direction.NORTH);
            helper.assertTrue(inventory != null, "The vacuum chest should expose its normal inventory");
            int received = 0;
            for (int slot = 0; slot < inventory.getSlots(); slot++) {
                var entry = inventory.getStackInSlot(slot);
                if (ItemStack.isSameItemSameComponents(entry, stack)) {
                    received += entry.getCount();
                }
            }
            helper.assertValueEqual(received, 19, "Ender IO should retain the vacuumed stack and its name");
        }).thenExecute(() -> {
            Dropz.LOGGER.info("DROPZ ENDER IO PASS: native vacuum chest attracted a sleeping drop and retained 19 named items");
            world.removeBlock(origin, false);
            area.close();
        }).thenSucceed();
    }

    private static <T extends Comparable<T>> BlockState setProperty(BlockState state, String name, String value) {
        @SuppressWarnings("unchecked")
        var property = (Property<T>) state.getBlock().getStateDefinition().getProperty(name);
        return state.setValue(property, property.getValue(value).orElseThrow());
    }

    private static float kineticSpeed(net.minecraft.world.level.block.entity.BlockEntity segment) {
        try {
            return (Float) segment.getClass().getMethod("getSpeed").invoke(segment);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Could not inspect the optional Create test belt", error);
        }
    }
}
