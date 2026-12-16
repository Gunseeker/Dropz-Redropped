package dev.lazurite.dropz.gametest;

import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import dev.lazurite.rayon.api.EntityPhysicsElement;
import dev.lazurite.rayon.impl.bullet.collision.body.EntityRigidBody;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.VanillaGameEvent;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

@Mod("dropz_test")
@GameTestHolder("dropz_test")
@PrefixGameTestTemplate(false)
public final class DropzGameTests {
    private static final DeferredRegister.Items TEST_ITEMS = DeferredRegister.createItems("dropz_test");
    static final Supplier<Item> OFFSET_PROBE = TEST_ITEMS.registerSimpleItem("offset_probe");

    public DropzGameTests(IEventBus modBus) {
        TEST_ITEMS.register(modBus);
        if (FMLEnvironment.dist.isClient() && Boolean.getBoolean("dropz.clientSmoke")) {
            DropzClientSmoke.register();
        } else if (Boolean.getBoolean("dropz.dedicatedSmoke")) {
            if (FMLEnvironment.dist.isClient()) {
                DropzLoopbackClientSmoke.register();
            } else {
                DropzDedicatedSmoke.register();
            }
        }
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void droppedItemFallsAndCanBePickedUp(GameTestHelper helper) {
        makeFloor(helper);
        var ground = helper.absolutePos(new BlockPos(2, 0, 2));
        var item = spawn(helper, new BlockPos(2, 4, 2), new ItemStack(Items.DIAMOND, 3));
        var body = EntityPhysicsElement.get(item).getRigidBody();
        helper.assertTrue(body != null && body.getMass() == 2.5f, "Dropz did not attach the expected Rayon body");

        helper.startSequence()
                .thenWaitUntil(() -> {
                    helper.assertTrue(body.isInWorld(), "Dropped item body was never added");
                    helper.assertTrue(item.getY() > ground.getY() + 0.95 && item.getY() < ground.getY() + 1.35,
                            "Dropped item has not reached the stone surface: " + item.getY());
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    helper.assertTrue(item.getY() > ground.getY() + 0.95 && item.getY() < ground.getY() + 1.35,
                            "Dropped item did not stay above the floor");
                    var player = FakePlayerFactory.getMinecraft(helper.getLevel());
                    int previous = player.getInventory().countItem(Items.DIAMOND);
                    player.setPos(item.position());
                    item.playerTouch(player);
                    helper.assertTrue(item.isRemoved(), "Vanilla pickup did not remove the item");
                    helper.assertValueEqual(player.getInventory().countItem(Items.DIAMOND) - previous, 3, "Picked-up diamonds");
                })
                .thenWaitUntil(() -> helper.assertTrue(!body.isInWorld(), "Pickup left a body in the space"))
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void collisionsMergeOnlyMatchingStacks(GameTestHelper helper) {
        makeFloor(helper);
        var mergePosition = new BlockPos(2, 2, 2);
        var first = spawn(helper, mergePosition, new ItemStack(Items.IRON_INGOT, 2));
        var second = spawn(helper, mergePosition, new ItemStack(Items.IRON_INGOT, 3));

        var componentPosition = new BlockPos(6, 2, 6);
        var named = new ItemStack(Items.IRON_INGOT, 2);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Marked"));
        var namedEntity = spawn(helper, componentPosition, named);
        var plainEntity = spawn(helper, componentPosition, new ItemStack(Items.IRON_INGOT, 2));

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(first.isRemoved() != second.isRemoved(), "Matching stacks did not merge"))
                .thenIdle(25)
                .thenExecute(() -> {
                    var survivor = first.isRemoved() ? second : first;
                    helper.assertValueEqual(survivor.getItem().getCount(), 5, "Merged stack count");
                    helper.assertTrue(!namedEntity.isRemoved() && !plainEntity.isRemoved(), "Stacks with different components merged");
                    helper.assertValueEqual(namedEntity.getItem().getCount() + plainEntity.getItem().getCount(), 4,
                            "Component stack count");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty")
    public static void sneakingIncreasesThrowSpeed(GameTestHelper helper) {
        var player = FakePlayerFactory.getMinecraft(helper.getLevel());
        var position = helper.absolutePos(new BlockPos(3, 4, 3));
        player.setPos(position.getX() + 0.5, position.getY(), position.getZ() + 0.5);
        player.setXRot(0);
        player.setYRot(0);
        player.setShiftKeyDown(false);
        var regular = player.drop(new ItemStack(Items.STICK), false, true);
        helper.assertTrue(regular != null, "Regular throw did not spawn an item");
        var regularVelocity = EntityPhysicsElement.get(regular).getRigidBody().getLinearVelocity(new Vector3f());
        regular.discard();

        player.setShiftKeyDown(true);
        var thrown = player.drop(new ItemStack(Items.STICK), false, true);
        player.setShiftKeyDown(false);
        helper.assertTrue(thrown != null, "Sneak throw did not spawn an item");
        var thrownVelocity = EntityPhysicsElement.get(thrown).getRigidBody().getLinearVelocity(new Vector3f());
        thrown.discard();
        helper.assertTrue(Math.abs(regularVelocity.length() - 2) < 0.01f, "Regular throw speed changed");
        helper.assertTrue(Math.abs(thrownVelocity.length() - 16) < 0.01f, "Sneak throw speed changed");
        helper.assertTrue(regularVelocity.dot(thrownVelocity) > 0, "Both throws should follow the player's aim");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 800)
    public static void settlesInStillWaterAndSplashesOnEachEntry(GameTestHelper helper) {
        var level = helper.getLevel();
        // The GameTest runner places structures millions of blocks from zero. Keep the
        // small body and waterline measurements in a chunk with sub-block Bullet precision.
        var pool = new BlockPos(-13, 85, -13);
        boolean ticket = level.setChunkForced(-1, -1, true);
        for (int x = 0; x <= 9; x++) {
            for (int z = 0; z <= 8; z++) {
                level.setBlockAndUpdate(pool.offset(x, 0, z), Blocks.STONE.defaultBlockState());
                for (int y = 1; y <= 2; y++) {
                    var block = x == 0 || x == 9 || z == 0 || z == 8 ? Blocks.STONE : Blocks.WATER;
                    level.setBlockAndUpdate(pool.offset(x, y, z), block.defaultBlockState());
                }
            }
        }
        var flat = spawnAt(helper, pool.offset(3, 5, 3), new ItemStack(Items.DIAMOND));
        var block = spawnAt(helper, pool.offset(6, 5, 5), new ItemStack(Items.COBBLESTONE));
        var flatBody = EntityPhysicsElement.get(flat).getRigidBody();
        var blockBody = EntityPhysicsElement.get(block).getRigidBody();
        var splashes = new AtomicInteger();
        Consumer<VanillaGameEvent> listener = event -> {
            if (event.getVanillaEvent().equals(GameEvent.SPLASH) && (event.getCause() == flat || event.getCause() == block)) {
                splashes.incrementAndGet();
            }
        };
        NeoForge.EVENT_BUS.addListener(listener);

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(flatBody.isInWorld() && blockBody.isInWorld(), "Water bodies not added"))
                .thenExecute(() -> flatBody.getSpace().updateEntityBody(flatBody, body ->
                {
                    body.setPhysicsRotation(new Quaternion().fromAngles(0.77f, 0.15f, 0.2f));
                    body.setLinearVelocity(new Vector3f(0.7f, -13, 0));
                    body.setAngularVelocity(new Vector3f(3, 5, 2));
                }))
                .thenWaitUntil(() -> helper.assertTrue(flatBody.getWaterImmersion() > 0.3f,
                        "Fast angled entry must reach the water"))
                .thenIdle(2)
                .thenExecute(() -> helper.assertTrue(flatBody.getAngularVelocity(new Vector3f()).length() > 2.35f,
                        "High-speed entry lost angular momentum too early"))
                .thenIdle(155)
                .thenWaitUntil(() -> {
                    assertFloating(helper, flat, pool.getY() + 2 + 8 / 9d);
                    assertFloating(helper, block, pool.getY() + 2 + 8 / 9d);
                    var normal = flatBody.getPhysicsRotation(new Quaternion()).mult(Vector3f.UNIT_Z, new Vector3f());
                    helper.assertTrue(Math.abs(normal.y) > 0.9, "Flat diamond did not settle face-up or face-down: " + normal);
                    helper.assertValueEqual(splashes.get(), 2, "Genuine initial water entries");
                })
                .thenExecute(() -> flatBody.getSpace().updateEntityBody(flatBody, body -> {
                    body.setPhysicsLocation(new Vector3f(pool.getX() + 3.5f, pool.getY() + 5, pool.getZ() + 3.5f));
                    body.setLinearVelocity(Vector3f.ZERO);
                    body.activate();
                }))
                .thenWaitUntil(() -> helper.assertValueEqual(splashes.get(), 3, "Splash rearmed after leaving water"))
                .thenIdle(60)
                .thenExecute(() -> {
                    helper.assertValueEqual(splashes.get(), 3, "Water surface must not emit repeated splashes");
                    NeoForge.EVENT_BUS.unregister(listener);
                    flat.discard();
                    block.discard();
                    if (ticket) {
                        level.setChunkForced(-1, -1, false);
                    }
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 800)
    public static void waterCurrentCarriesItems(GameTestHelper helper) {
        var level = helper.getLevel();
        var channel = new BlockPos(-29, 85, -13);
        boolean ticket = level.setChunkForced(-2, -1, true);
        for (int x = 0; x <= 9; x++) {
            for (int z = 0; z <= 4; z++) {
                level.setBlockAndUpdate(channel.offset(x, 0, z), Blocks.STONE.defaultBlockState());
                if (x == 0 || x == 9 || z == 0 || z == 4) {
                    level.setBlockAndUpdate(channel.offset(x, 1, z), Blocks.STONE.defaultBlockState());
                }
            }
        }
        level.setBlockAndUpdate(channel.offset(1, 1, 2), Blocks.WATER.defaultBlockState());
        var start = channel.offset(3, 1, 2);
        var item = new AtomicReference<ItemEntity>();
        helper.startSequence()
                .thenWaitUntil(() -> {
                    var fluid = level.getFluidState(start);
                    helper.assertTrue(fluid.is(FluidTags.WATER) && fluid.getFlow(level, start).x > 0.5, "Fixture requires a positive current");
                })
                .thenExecute(() -> item.set(spawnAt(helper, start.above(2), new ItemStack(Items.IRON_INGOT))))
                .thenWaitUntil(() -> {
                    var moving = item.get();
                    var body = EntityPhysicsElement.get(moving).getRigidBody();
                    helper.assertTrue(body.getWaterImmersion() > 0.1f && moving.getX() > start.getX() + 1.4,
                            "Current did not carry the submerged item downstream: " + moving.position());
                })
                .thenExecute(() -> {
                    item.get().discard();
                    if (ticket) {
                        level.setChunkForced(-2, -1, false);
                    }
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 1000)
    public static void wakesSleepingItemWhenSupportDisappears(GameTestHelper helper) {
        var level = helper.getLevel();
        var floor = new BlockPos(39, 85, -11);
        var chunk = new ChunkPos(floor);
        boolean ticket = level.setChunkForced(chunk.x, chunk.z, true);
        for (int x = -1; x <= 3; x++) {
            for (int z = -1; z <= 1; z++) {
                level.setBlockAndUpdate(floor.offset(x, 0, z), Blocks.STONE.defaultBlockState());
            }
        }
        var fixtureTag = "dropz_support_fixture";
        level.getEntitiesOfClass(ItemEntity.class, new AABB(floor).inflate(5), item -> item.getTags().contains(fixtureTag))
                .forEach(ItemEntity::discard);
        var support = spawnAt(helper, floor.above(), new ItemStack(Items.COBBLESTONE), 0.136);
        var upper = spawnAt(helper, floor.above(), new ItemStack(Items.DIRT), 0.398);
        var neighbor = spawnAt(helper, floor.offset(2, 1, 0), new ItemStack(Items.COBBLED_DEEPSLATE), 0.136);
        support.addTag(fixtureTag);
        upper.addTag(fixtureTag);
        neighbor.addTag(fixtureTag);
        var supportBody = EntityPhysicsElement.get(support).getRigidBody();
        var upperBody = EntityPhysicsElement.get(upper).getRigidBody();
        var neighborBody = EntityPhysicsElement.get(neighbor).getRigidBody();
        double surfaceY = floor.getY() + 1.0;

        helper.startSequence()
                .thenWaitUntil(() -> {
                    helper.assertTrue(supportBody.isInWorld() && upperBody.isInWorld() && neighborBody.isInWorld(),
                            "Stacking fixture bodies did not enter the simulation");
                    helper.assertTrue(!supportBody.isActive() && !upperBody.isActive() && !neighborBody.isActive(),
                            "Stacked bodies and the separate neighbor did not go to sleep: "
                                    + describeMotion(supportBody) + ", " + describeMotion(upperBody) + ", " + describeMotion(neighborBody));
                    helper.assertTrue(upper.getY() > surfaceY + 0.29 && upper.getY() < surfaceY + 0.44,
                            "Upper item did not sleep on the support: " + describeMotion(upperBody)
                                    + ", support " + describeMotion(supportBody));
                })
                .thenExecute(support::discard)
                .thenWaitUntil(() -> {
                    helper.assertTrue(!supportBody.isInWorld(), "Removing the supporting item left a Bullet body");
                    helper.assertTrue(upper.getY() < surfaceY + 0.22 && upper.getY() > surfaceY + 0.085,
                            "Upper item did not fall onto the floor after its support disappeared: " + upper.position());
                    helper.assertTrue(!neighborBody.isActive(), "Support removal woke a separate sleeper");
                })
                .thenIdle(70)
                .thenWaitUntil(() -> {
                    helper.assertTrue(!upperBody.isActive() && upper.getY() > surfaceY + 0.085 && upper.getY() < surfaceY + 0.165,
                            "Upper item did not go back to sleep on the floor: " + upper.position());
                })
                .thenExecute(() -> {
                    upper.discard();
                    neighbor.discard();
                    if (ticket) {
                        level.setChunkForced(chunk.x, chunk.z, false);
                    }
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 2400)
    public static void restoresItemBodyAfterChunkReload(GameTestHelper helper) {
        var level = helper.getLevel();
        var floor = new BlockPos(267, 85, -263);
        var chunk = new ChunkPos(floor);
        helper.assertTrue(level.setChunkForced(chunk.x, chunk.z, true), "Reload fixture needs its own chunk ticket");
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        var item = spawnAt(helper, floor.above(3), new ItemStack(Items.AMETHYST_SHARD, 7));
        var original = EntityPhysicsElement.get(item).getRigidBody();
        var uuid = item.getUUID();
        double floorY = floor.getY() + 1;

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(original.isInWorld() && item.getY() >= floorY && item.getY() < floorY + 0.3,
                        "Item did not reach the fixture surface before chunk unload"))
                .thenExecute(() -> level.setChunkForced(chunk.x, chunk.z, false))
                .thenWaitUntil(() -> {
                    helper.assertTrue(level.getEntity(uuid) == null, "Item was not unloaded with its chunk");
                    helper.assertTrue(!original.isInWorld(), "Chunk unload left a Bullet body behind");
                })
                .thenExecute(() -> level.setChunkForced(chunk.x, chunk.z, true))
                .thenWaitUntil(() -> {
                    var entity = level.getEntity(uuid);
                    helper.assertTrue(entity instanceof ItemEntity && entity != item, "Item was not reloaded from the chunk");
                    var restored = (ItemEntity) entity;
                    var body = EntityPhysicsElement.get(restored).getRigidBody();
                    helper.assertTrue(body != original && body.isInWorld(), "Chunk reload did not create a fresh Bullet body");
                    helper.assertValueEqual(restored.getItem().getCount(), 7, "Item count after reload");
                    helper.assertTrue(restored.getY() >= floorY && restored.getY() < floorY + 0.3, "Restored item did not stay supported");
                })
                .thenExecute(() -> {
                    level.getEntity(uuid).discard();
                    level.setChunkForced(chunk.x, chunk.z, false);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 800)
    public static void fastThinDropsDoNotEnterTerrain(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = new BlockPos(53, 100, -14);
        var chunk = new ChunkPos(origin);
        boolean ticket = level.setChunkForced(chunk.x, chunk.z, true);
        level.getEntitiesOfClass(ItemEntity.class, new AABB(origin).inflate(14),
                item -> item.getTags().contains("dropz_fast_collision_fixture")).forEach(ItemEntity::discard);
        for (int y = -2; y <= 2; y++) {
            for (int z = 0; z <= 5; z++) {
                level.setBlockAndUpdate(origin.offset(0, y, z), Blocks.GLASS.defaultBlockState());
            }
        }
        var pane = Blocks.GLASS_PANE.defaultBlockState()
                .setValue(net.minecraft.world.level.block.IronBarsBlock.NORTH, true)
                .setValue(net.minecraft.world.level.block.IronBarsBlock.SOUTH, true);
        for (int y = -2; y <= 2; y++) {
            level.setBlockAndUpdate(origin.offset(0, y, 8), pane);
        }
        var button = fastDrop(helper, origin, 0.5, 0.5, Items.STONE_BUTTON, 0.034, 0.06, 0.10);
        var plate = fastDrop(helper, origin, 2.0, 0.5, Items.STONE_PRESSURE_PLATE, 0.015, 0.13, 0.13);
        var wall = fastDrop(helper, origin, 4.0, 0.025, Items.COBBLESTONE_WALL, 0.055, 0.12, 0.11);
        var paneDrop = fastDrop(helper, origin, 8.5, 0.5, Items.OAK_BUTTON, 0.02, 0.06, 0.10);
        var items = java.util.List.of(button, plate, wall, paneDrop);
        helper.startSequence()
                .thenExecuteFor(60, () -> {
                    for (var item : items) {
                        double plane = origin.getX() + (item == paneDrop ? 0.4375 : 0);
                        helper.assertTrue(item.getX() <= plane + 0.03, "Fast item crossed the contact plane: "
                                + item.getItem() + " at " + item.position() + " vs " + plane);
                    }
                })
                .thenExecute(() -> {
                    for (var item : items) {
                        var body = EntityPhysicsElement.get(item).getRigidBody();
                        helper.assertTrue(body.getLinearVelocity(new Vector3f()).x < 6,
                                "Terrain did not stop the forward throw: " + item.getItem());
                        item.discard();
                    }
                    if (ticket) {
                        level.setChunkForced(chunk.x, chunk.z, false);
                    }
                })
                .thenSucceed();
    }

    private static ItemEntity fastDrop(GameTestHelper helper, BlockPos origin, double z, double y,
                                       Item item, double halfX, double halfY, double halfZ) {
        var entity = new ItemEntity(helper.getLevel(), origin.getX() - 1.86, origin.getY() + y + 0.05, origin.getZ() + z,
                new ItemStack(item), 1, 0, 0);
        entity.addTag("dropz_fast_collision_fixture");
        var body = EntityPhysicsElement.get(entity).getRigidBody();
        body.setCollisionShape(dev.lazurite.rayon.impl.bullet.collision.body.shape.MinecraftShape.box(
                new AABB(-halfX, -halfY, -halfZ, halfX, halfY, halfZ)));
        helper.assertTrue(helper.getLevel().addFreshEntity(entity), "Could not add high-speed fixture");
        return entity;
    }

    private static String describeMotion(EntityRigidBody body) {
        return body.getPhysicsLocation(new Vector3f()) + " state=" + body.getActivationState()
                + " timer=" + body.getDeactivationTime() + " velocity=" + body.getLinearVelocity(new Vector3f())
                + " spin=" + body.getAngularVelocity(new Vector3f());
    }

    private static void assertFloating(GameTestHelper helper, ItemEntity item, double surface) {
        var body = EntityPhysicsElement.get(item).getRigidBody();
        helper.assertTrue(Math.abs(item.getY() - surface) < 0.15, "Item sank or bounced away from the surface: " + item.position());
        helper.assertTrue(body.getWaterImmersion() > 0.25f && body.getWaterImmersion() < 0.85f,
                "Item did not stay partially immersed: " + body.getWaterImmersion());
        helper.assertTrue(body.getLinearVelocity(new Vector3f()).length() < 0.12f, "Item retained linear momentum");
        helper.assertTrue(body.getAngularVelocity(new Vector3f()).length() < 0.2f, "Item retained spin");
    }

    private static void makeFloor(GameTestHelper helper) {
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 9; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
    }

    private static ItemEntity spawn(GameTestHelper helper, BlockPos position, ItemStack stack) {
        return spawnAt(helper, helper.absolutePos(position), stack);
    }

    private static ItemEntity spawnAt(GameTestHelper helper, BlockPos absolute, ItemStack stack) {
        return spawnAt(helper, absolute, stack, 0);
    }

    private static ItemEntity spawnAt(GameTestHelper helper, BlockPos absolute, ItemStack stack, double offsetY) {
        var item = new ItemEntity(helper.getLevel(), absolute.getX() + 0.5, absolute.getY() + offsetY, absolute.getZ() + 0.5,
                stack, 0, 0, 0);
        item.setNoPickUpDelay();
        helper.assertTrue(helper.getLevel().addFreshEntity(item), "Could not spawn item fixture");
        return item;
    }
}

