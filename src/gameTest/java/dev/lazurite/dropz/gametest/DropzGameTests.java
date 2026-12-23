package dev.lazurite.dropz.gametest;

import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import dev.lazurite.dropz.network.DropzNetwork.ThrowAction;
import dev.lazurite.dropz.pickup.ItemTargeting;
import dev.lazurite.dropz.pickup.PickupMode;
import dev.lazurite.dropz.pickup.ServerPickup;
import dev.lazurite.dropz.throwing.ServerThrowing;
import dev.lazurite.dropz.throwing.ThrowStrength;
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
    private static final java.util.logging.Logger BULLET_BODY_LOGGER =
            java.util.logging.Logger.getLogger("com.jme3.bullet.objects.PhysicsRigidBody");

    public DropzGameTests(IEventBus modBus) {
        BULLET_BODY_LOGGER.setLevel(java.util.logging.Level.WARNING);
        TEST_ITEMS.register(modBus);
        if (Boolean.getBoolean("dropz.clientSmoke") || Boolean.getBoolean("dropz.dedicatedSmoke")) {
            CreativeDropSmokeObserver.register();
        }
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
        helper.assertTrue(regularVelocity.length() > 4 && regularVelocity.length() < 6, "Normal drop must use the calibrated range");
        helper.assertTrue(Math.abs(thrownVelocity.length() - 16) < 0.01f, "Sneak throw speed changed");
        helper.assertTrue(regularVelocity.dot(thrownVelocity) > 0, "Both throws should follow the player's aim");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 500)
    public static void chargesOnServerAndDropsExactlyOnce(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = new net.neoforged.neoforge.common.util.FakePlayer(level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DropzThrowTest"));
        player.setPos(helper.absolutePos(new BlockPos(2, 4, 2)).getCenter());
        player.getInventory().selected = 0;
        player.setShiftKeyDown(true);
        player.getInventory().setItem(0, new ItemStack(Items.SNOWBALL, 16));
        helper.assertValueEqual(ThrowStrength.levelAt(4, 5), 1, "Initial charge window");
        helper.assertValueEqual(ThrowStrength.levelAt(20, 5), 5, "Maximum charge after one second");
        helper.assertValueEqual(ThrowStrength.levelAt(39, 10), 4, "Configured slower charge");
        helper.assertValueEqual(ThrowStrength.levelAt(10000, 5), 5, "Charge saturation");

        var launches = new java.util.ArrayList<Float>();
        Consumer<net.neoforged.neoforge.event.entity.item.ItemTossEvent> listener = event -> {
            if (event.getPlayer() == player) {
                var body = EntityPhysicsElement.get(event.getEntity()).getRigidBody();
                launches.add(body.getLinearVelocity(new Vector3f()).length());
                event.getEntity().setNeverPickUp();
            }
        };
        NeoForge.EVENT_BUS.addListener(listener);
        var sequence = helper.startSequence();
        for (int charge = 1; charge <= 5; charge++) {
            int expectedLevel = charge;
            sequence = sequence.thenExecute(() -> ServerThrowing.handle(player, begin(expectedLevel)));
            if (expectedLevel > 1) {
                sequence = sequence.thenIdle((expectedLevel - 1) * 5);
            }
            sequence = sequence.thenExecute(() -> {
                var finish = new ThrowAction(ThrowAction.Action.RELEASE, expectedLevel, 0, expectedLevel == 5, expectedLevel);
                ServerThrowing.handle(player, finish);
                ServerThrowing.handle(player, finish);
                ServerThrowing.handle(player, begin(expectedLevel));
                ServerThrowing.handle(player, finish);
                helper.assertValueEqual(launches.size(), expectedLevel, "Completed charges and replay rejection");
                helper.assertTrue(Math.abs(launches.getLast() - 4f * expectedLevel) < 0.01f,
                        "Server chose an incorrect throw speed for level " + expectedLevel + ": " + launches.getLast());
                helper.assertValueEqual(player.getMainHandItem().getCount(), expectedLevel == 5 ? 0 : 16 - expectedLevel,
                        "Inventory count after charge");
            });
        }
        sequence.thenExecute(() -> {
            player.getInventory().setItem(0, new ItemStack(Items.SNOWBALL, 4));
            ServerThrowing.handle(player, begin(6));
            player.getInventory().selected = 1;
            ServerThrowing.handle(player, new ThrowAction(ThrowAction.Action.RELEASE, 6, 0, true, 1));
            player.getInventory().selected = 0;
            ServerThrowing.handle(player, begin(7));
            player.setShiftKeyDown(false);
            ServerThrowing.handle(player, new ThrowAction(ThrowAction.Action.RELEASE, 7, 0, true, 1));
            helper.assertValueEqual(player.getMainHandItem().getCount(), 4, "Interrupted charges preserved inventory");
            NeoForge.EVENT_BUS.unregister(listener);
            NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(player));
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 1600)
    public static void launchVelocityMatchesDisplayedLevelThroughoutIntervals(GameTestHelper helper) {
        var world = helper.getLevel();
        var player = new net.neoforged.neoforge.common.util.FakePlayer(world,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DropzChargeIntervals"));
        player.setPos(helper.absolutePos(new BlockPos(3, 4, 3)).getCenter());
        player.setYRot(0);
        player.setXRot(0);
        player.setYHeadRot(0);
        player.setShiftKeyDown(true);
        player.getInventory().setItem(0, new ItemStack(Items.CLAY_BALL, 32));
        var launches = new java.util.ArrayList<Vector3f>();
        Consumer<net.neoforged.neoforge.event.entity.item.ItemTossEvent> listener = event -> {
            if (event.getPlayer() == player) {
                launches.add(EntityPhysicsElement.get(event.getEntity()).getRigidBody().getLinearVelocity(new Vector3f()));
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(listener);
        var sequence = helper.startSequence();
        for (int id = 1; id <= 16; id++) {
            int packetId = id;
            int selected = id == 16 ? 2 : 1 + (id - 1) / 3;
            int elapsed = id == 16 ? 28 : (selected - 1) * 5 + 2 * ((id - 1) % 3);
            sequence = sequence.thenExecute(() -> ServerThrowing.handle(player, begin(packetId)));
            if (elapsed != 0) {
                sequence = sequence.thenIdle(elapsed);
            }
            sequence = sequence.thenExecute(() -> {
                ServerThrowing.handle(player, new ThrowAction(ThrowAction.Action.RELEASE, packetId, 0, false, selected));
                helper.assertValueEqual(launches.size(), packetId, "Accepted selected charge levels");
                var velocity = launches.getLast();
                var aim = player.getViewVector(1).scale(selected * 4);
                helper.assertTrue(velocity.distance(new Vector3f((float) aim.x, (float) aim.y, (float) aim.z)) < 0.001f,
                        "Incorrect launch velocity for level " + selected + ": " + velocity);
            });
        }
        sequence.thenExecute(() -> {
            ServerThrowing.handle(player, begin(17));
            ServerThrowing.handle(player, new ThrowAction(ThrowAction.Action.RELEASE, 17, 0, false, 5));
            helper.assertValueEqual(launches.size(), 16, "Server rejects an unearned level");
            NeoForge.EVENT_BUS.unregister(listener);
            NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(player));
        }).thenSucceed();
    }

    private static ThrowAction begin(int sequence) {
        return new ThrowAction(ThrowAction.Action.BEGIN, sequence, 0, false, 0);
    }

    @GameTest(template = "empty", batch = "normal_drop_range", timeoutTicks = 600)
    public static void comparesNormalDropWithVanillaTrajectory(GameTestHelper helper) {
        var origin = new BlockPos(70, 92, 25);
        var world = helper.getLevel();
        var chunk = new ChunkPos(origin);
        boolean ticket = world.setChunkForced(chunk.x, chunk.z, true);
        for (int x = -1; x < 5; x++) {
            for (int z = -1; z < 7; z++) {
                world.setBlockAndUpdate(origin.offset(x, 0, z), Blocks.STONE.defaultBlockState());
            }
        }
        world.getEntitiesOfClass(ItemEntity.class, new AABB(origin).expandTowards(5, 4, 7).inflate(2),
                item -> item.getItem().is(Items.EMERALD)).forEach(ItemEntity::discard);
        var player = new net.neoforged.neoforge.common.util.FakePlayer(world,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DropzRange"));
        player.getRandom().setSeed(42);
        player.setPos(origin.getX() + 0.5, origin.getY() + 1, origin.getZ() + 0.5);
        player.setYRot(0);
        player.setYHeadRot(0);
        player.setXRot(0);
        player.setShiftKeyDown(false);
        var drop = player.drop(new ItemStack(Items.EMERALD), false, true);
        helper.assertTrue(drop != null, "Could not drop a normal item");
        var vanilla = new VanillaDrop(world, drop.getX() + 2, drop.getY(), drop.getZ());
        vanilla.setDeltaMovement(drop.getDeltaMovement().scale(1 / 0.72));
        double startZ = drop.getZ();
        helper.assertTrue(world.addFreshEntity(vanilla), "Could not drop the vanilla baseline item");
        double[] distance = { -1, -1 };
        helper.startSequence().thenWaitUntil(() -> {
            var body = EntityPhysicsElement.get(drop).getRigidBody();
            if (body.isInWorld()) MaterialGameTests.awaitPhysics(body);
            if (distance[0] < 0 && body.isInWorld() && body.getCurrentMinecraftBoundingBox().minY <= origin.getY() + 1.045
                    && drop.getY() >= origin.getY() + 1) {
                distance[0] = drop.getZ() - startZ;
            }
            if (distance[1] < 0 && vanilla.onGround()) {
                distance[1] = vanilla.getZ() - startZ;
            }
            helper.assertTrue(distance[0] >= 0 && distance[1] >= 0, "Both drops must reach the floor: physics="
                    + drop.position() + ", vanilla=" + vanilla.position() + ", measurements=" + java.util.Arrays.toString(distance));
        }).thenExecute(() -> {
            helper.assertTrue(distance[0] >= 2.0 && distance[0] <= 4.2 && Math.abs(distance[0] - distance[1]) < 0.65,
                    "Expected a comparable landing distance, Dropz=" + distance[0] + ", vanilla=" + distance[1]);
            dev.lazurite.dropz.Dropz.LOGGER.info("DROPZ DROP RANGE: calibrated={} blocks, vanilla={} blocks", distance[0], distance[1]);
            drop.discard();
            vanilla.discard();
            if (ticket) {
                world.setChunkForced(chunk.x, chunk.z, false);
            }
        }).thenSucceed();
    }

    private static final class VanillaDrop extends ItemEntity {
        private VanillaDrop(net.minecraft.world.level.Level level, double x, double y, double z) {
            super(level, x, y, z, new ItemStack(Items.EMERALD));
        }

        public EntityRigidBody getRigidBody() {
            return null;
        }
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
                .thenExecute(() -> {
                    dev.lazurite.dropz.effect.ItemEffects.apply(item, new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.GLOWING, 120));
                    dev.lazurite.dropz.effect.ItemEffects.apply(item, new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.INVISIBILITY, 1400));
                    level.setChunkForced(chunk.x, chunk.z, false);
                })
                .thenWaitUntil(() -> {
                    helper.assertTrue(level.getEntity(uuid) == null, "Item was not unloaded with its chunk");
                    helper.assertTrue(!original.isInWorld(), "Chunk unload left a Bullet body behind");
                })
                .thenIdle(145)
                .thenExecute(() -> level.setChunkForced(chunk.x, chunk.z, true))
                .thenWaitUntil(() -> {
                    var entity = level.getEntity(uuid);
                    helper.assertTrue(entity instanceof ItemEntity && entity != item, "Item was not reloaded from the chunk");
                    var restored = (ItemEntity) entity;
                    var body = EntityPhysicsElement.get(restored).getRigidBody();
                    helper.assertTrue(body != original && body.isInWorld(), "Chunk reload did not create a fresh Bullet body");
                    helper.assertValueEqual(restored.getItem().getCount(), 7, "Item count after reload");
                    helper.assertTrue(dev.lazurite.dropz.effect.ItemEffects.has(restored, dev.lazurite.dropz.effect.ItemEffects.INVISIBLE)
                            && !dev.lazurite.dropz.effect.ItemEffects.has(restored, dev.lazurite.dropz.effect.ItemEffects.GLOWING),
                            "Chunk reload must retain live effects and expire elapsed effects");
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

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void validatesPersonalPickupModesAndPhysicalReach(GameTestHelper helper) {
        var world = helper.getLevel();
        var floor = new BlockPos(89, 95, 25);
        var chunk = new ChunkPos(floor);
        boolean ticket = world.setChunkForced(chunk.x, chunk.z, true);
        for (int z = -1; z <= 5; z++) {
            world.setBlockAndUpdate(floor.offset(0, 0, z), Blocks.STONE.defaultBlockState());
        }
        var player = new net.neoforged.neoforge.common.util.FakePlayer(world,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DropzPickupTest"));

        var automatic = spawnAt(helper, floor.above(), new ItemStack(Items.COAL, 2), 0.12);
        automatic.playerTouch(player);
        helper.assertTrue(automatic.isRemoved(), "Automatic mode must use vanilla touch pickup");

        ServerPickup.setPreference(player, PickupMode.SNEAK);
        var sneak = spawnAt(helper, floor.above(), new ItemStack(Items.COAL, 3), 0.12);
        player.setShiftKeyDown(false);
        sneak.playerTouch(player);
        helper.assertTrue(!sneak.isRemoved(), "Sneak mode accepted a standing player");
        player.setShiftKeyDown(true);
        sneak.playerTouch(player);
        helper.assertTrue(sneak.isRemoved(), "Sneak mode rejected a crouching player");

        ServerPickup.setPreference(player, PickupMode.USE);
        var clicked = spawnAt(helper, floor.offset(0, 1, 3), new ItemStack(Items.COAL, 4), 0.12);
        clicked.setPickUpDelay(100);
        clicked.playerTouch(player);
        helper.assertTrue(!clicked.isRemoved(), "Click-only mode allowed touch pickup");
        var body = EntityPhysicsElement.get(clicked).getRigidBody();
        var blocking = floor.offset(0, 1, 2);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(body.isInWorld() && clicked.getY() >= floor.getY() + 1,
                        "Click target did not enter the physics space"))
                .thenExecute(() -> {
                    aimAtItem(player, clicked, 8);
                    helper.assertTrue(ItemTargeting.find(player) == null, "A far item was targetable");
                    aimAtItem(player, clicked, 2.25);
                    var hit = ItemTargeting.find(player);
                    helper.assertTrue(hit != null && hit.item() == clicked, "Visible physical bounds were not targetable");
                    ServerPickup.request(player, clicked.getId());
                    helper.assertTrue(!clicked.isRemoved(), "Direct pickup ignored the pickup delay");
                    clicked.setNoPickUpDelay();
                    clicked.setTarget(java.util.UUID.randomUUID());
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    aimAtItem(player, clicked, 2.25);
                    ServerPickup.request(player, clicked.getId());
                    helper.assertTrue(!clicked.isRemoved(), "Direct pickup ignored the item owner");
                    clicked.setTarget(null);
                    world.setBlockAndUpdate(blocking, Blocks.GLASS.defaultBlockState());
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    aimAtItem(player, clicked, 2.25);
                    helper.assertTrue(ItemTargeting.find(player) == null, "A solid glass block did not occlude the item");
                    ServerPickup.request(player, clicked.getId());
                    helper.assertTrue(!clicked.isRemoved(), "Accepted a right click through blocked sight");
                    world.setBlockAndUpdate(blocking, Blocks.AIR.defaultBlockState());
                    for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
                        player.getInventory().setItem(slot, new ItemStack(Items.STONE, 64));
                    }
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    aimAtItem(player, clicked, 2.25);
                    ServerPickup.request(player, clicked.getId());
                    helper.assertTrue(!clicked.isRemoved() && clicked.getItem().getCount() == 4,
                            "Direct pickup ignored inventory capacity");
                    player.getInventory().clearContent();
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    aimAtItem(player, clicked, 2.25);
                    ServerPickup.request(player, clicked.getId());
                    helper.assertTrue(clicked.isRemoved(), "A valid use-key did not pick up the item");
                    helper.assertValueEqual(player.getInventory().countItem(Items.COAL), 4, "Direct pickup count");
                    ServerPickup.setPreference(player, PickupMode.SNEAK_OR_USE);
                    var either = spawnAt(helper, floor.above(), new ItemStack(Items.COAL, 2), 0.12);
                    player.setShiftKeyDown(false);
                    either.playerTouch(player);
                    helper.assertTrue(!either.isRemoved() && PickupMode.SNEAK_OR_USE.allowsUse(false),
                            "Combined mode did not preserve both options");
                    player.setShiftKeyDown(true);
                    either.playerTouch(player);
                    helper.assertTrue(either.isRemoved(), "Combined mode rejected crouching pickup");
                    helper.assertValueEqual(player.getInventory().countItem(Items.COAL), 6, "Combined pickup count");
                    NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(player));
                    if (ticket) {
                        world.setChunkForced(chunk.x, chunk.z, false);
                    }
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void validatesCombinedAndDisabledPickupModes(GameTestHelper helper) {
        var world = helper.getLevel();
        var floor = new BlockPos(124, 119, -117);
        var chunk = new ChunkPos(floor);
        boolean ticket = world.setChunkForced(chunk.x, chunk.z, true);
        for (int z = -4; z <= 0; z++) {
            world.setBlockAndUpdate(floor.offset(0, 0, z), Blocks.STONE.defaultBlockState());
        }
        var player = new net.neoforged.neoforge.common.util.FakePlayer(world,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DropzPickupModes"));
        for (var mode : PickupMode.values()) {
            helper.assertValueEqual(PickupMode.fromId(mode.id()), mode, "Pickup preference round trip");
        }
        var item = spawnAt(helper, floor.above(), new ItemStack(Items.AMETHYST_SHARD, 3), 0.15);
        item.setNoPickUpDelay();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(EntityPhysicsElement.get(item).getRigidBody().isInWorld(),
                        "Pickup fixture body was not initialized"))
                .thenExecute(() -> {
                    ServerPickup.setPreference(player, PickupMode.SNEAK_AND_USE);
                    aimAtItem(player, item, 2.1);
                    ServerPickup.request(player, item.getId());
                    helper.assertTrue(!item.isRemoved(), "Use without crouching picked up an item");
                    player.setShiftKeyDown(true);
                    item.playerTouch(player);
                    helper.assertTrue(!item.isRemoved(), "Crouching without Use picked up an item");
                    ServerPickup.request(player, item.getId());
                    helper.assertTrue(item.isRemoved(), "Crouching and using together failed");
                    helper.assertValueEqual(player.getInventory().countItem(Items.AMETHYST_SHARD), 3, "Combined pickup count");
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    var blocked = spawnAt(helper, floor.above(), new ItemStack(Items.AMETHYST_SHARD, 4), 0.15);
                    blocked.setNoPickUpDelay();
                    ServerPickup.setPreference(player, PickupMode.DISABLED);
                    aimAtItem(player, blocked, 2.1);
                    blocked.playerTouch(player);
                    ServerPickup.request(player, blocked.getId());
                    player.setShiftKeyDown(true);
                    blocked.playerTouch(player);
                    ServerPickup.request(player, blocked.getId());
                    helper.assertTrue(!blocked.isRemoved(), "Disabled mode allowed direct pickup");
                    var container = new net.minecraft.world.SimpleContainer(5);
                    helper.assertTrue(net.minecraft.world.level.block.entity.HopperBlockEntity.addItem(container, blocked),
                            "Disabled player pickup interfered with hopper collection");
                    helper.assertValueEqual(container.getItem(0).getCount(), 4, "Hopper pickup count");
                    NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(player));
                    if (ticket) {
                        world.setChunkForced(chunk.x, chunk.z, false);
                    }
                })
                .thenSucceed();
    }

    private static void aimAtItem(net.minecraft.server.level.ServerPlayer player, ItemEntity item, double distance) {
        player.setShiftKeyDown(false);
        player.setPos(item.getX(), item.getY() - 0.22, item.getZ() - distance);
        player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, item.position());
    }

    @GameTest(template = "empty", batch = "host_pickup_policy")
    public static void readsCurrentRulesAndHonorsHostPickupPolicy(GameTestHelper helper) {
        var document = com.google.gson.JsonParser.parseString("""
                {"enableSneakingThrows":false,"doItemCombination":false,"doBuoyancy":false,"slowMotionSpeed":0.75}
                """).getAsJsonObject();
        var configured = dev.lazurite.dropz.util.Config.Gameplay.read(document);
        helper.assertTrue(!configured.enableSneakingThrows() && !configured.doItemCombination() && !configured.doBuoyancy(),
                "Explicit current settings must survive loading");
        helper.assertValueEqual(configured.chargeTickInterval(), 5, "Missing fields use current defaults");
        helper.assertValueEqual(configured.extensions().slowMotionSpeed(), 0.75f, "Current extension settings survive loading");
        var rules = new dev.lazurite.dropz.network.DropzNetwork.Rules(configured);
        var buffer = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        try {
            dev.lazurite.dropz.network.DropzNetwork.Rules.CODEC.encode(buffer, rules);
            helper.assertValueEqual(dev.lazurite.dropz.network.DropzNetwork.Rules.CODEC.decode(buffer), rules,
                    "All gameplay rules and extensions round-trip in one payload");
        } finally {
            buffer.release();
        }

        var host = dev.lazurite.dropz.util.Config.gameplay();
        var restricted = new dev.lazurite.dropz.util.Config.Gameplay(host.normalDropStrength(), host.enableSneakingThrows(),
                host.enableChargedThrowing(), host.chargeTickInterval(), host.doItemCombination(), host.doBuoyancy(), false,
                host.enableEntityInteractions(), host.enableProjectileInteractions(), host.specialItemPhysics(),
                host.itemStatusEffects(), host.projectileInterception(), host.redstoneInteractions(), host.extensions());
        var world = helper.getLevel();
        var player = new net.neoforged.neoforge.common.util.FakePlayer(world,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DropzRulesTest"));
        try {
            helper.assertTrue(dev.lazurite.dropz.util.Config.save(restricted), "Could not apply the fixture's host policy");
            var saved = dev.lazurite.dropz.util.Config.readDocument(dev.lazurite.dropz.util.Config.getPath());
            helper.assertTrue(saved.size() == 24 && !saved.has("yeetMultiplier"), "Only current settings and effect state are serialized");
            helper.assertValueEqual(dev.lazurite.dropz.util.Config.Gameplay.read(saved), restricted, "The current config round-trips");
            ServerPickup.setPreference(player, PickupMode.USE);
            var item = spawn(helper, new BlockPos(2, 2, 2), new ItemStack(Items.GRAVEL, 3));
            item.playerTouch(player);
            helper.assertTrue(item.isRemoved(), "Host pickup policy must force automatic pickup");
            helper.assertValueEqual(player.getInventory().countItem(Items.GRAVEL), 3, "Automatic count with host lock");
        } finally {
            dev.lazurite.dropz.util.Config.save(host);
            NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(player));
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 1100)
    public static void lavaFloatsFireImmuneItemsAndBurnsOrdinaryItems(GameTestHelper helper) {
        var world = helper.getLevel();
        var pool = new BlockPos(-125, 109, -27);
        var chunk = new ChunkPos(pool);
        boolean ticket = world.setChunkForced(chunk.x, chunk.z, true);
        fillLiquidPool(helper, pool, Blocks.LAVA);
        var immune = spawnAt(helper, pool.offset(3, 5, 2), new ItemStack(Items.NETHERITE_INGOT, 3));
        var custom = new ItemStack(OFFSET_PROBE.get(), 2);
        custom.set(DataComponents.FIRE_RESISTANT, net.minecraft.util.Unit.INSTANCE);
        var modded = spawnAt(helper, pool.offset(6, 5, 2), custom);
        var ordinary = spawnAt(helper, pool.offset(8, 5, 2), new ItemStack(Items.PAPER));
        var body = EntityPhysicsElement.get(immune).getRigidBody();
        var customBody = EntityPhysicsElement.get(modded).getRigidBody();
        double surface = pool.getY() + 3 + 8 / 9d;
        helper.startSequence()
                .thenWaitUntil(() -> {
                    helper.assertTrue(ordinary.isRemoved(), "An ordinary item must be destroyed in lava: "
                            + ordinary.position() + ", in lava=" + ordinary.isInLava() + ", age=" + ordinary.getAge());
                    helper.assertTrue(body.getLavaImmersion() > 0 && customBody.getLavaImmersion() > 0, "Fire-immune items did not enter lava");
                })
                .thenIdle(120)
                .thenWaitUntil(() -> {
                    for (var item : java.util.List.of(immune, modded)) {
                        var floating = EntityPhysicsElement.get(item).getRigidBody();
                        helper.assertTrue(item.isAlive() && Math.abs(item.getY() - surface) < 0.15,
                                "A fire-resistant item did not float: " + item.position() + " vs " + surface);
                        helper.assertTrue(floating.getAngularVelocity(new Vector3f()).length() < 0.35f, "Lava did not settle spin");
                        helper.assertTrue(floating.getWaterImmersion() == 0, "Lava immersion must not trigger water splashes");
                    }
                })
                .thenExecute(() -> {
                    var previous = immune.getX();
                    body.getSpace().updateEntityBody(body, moving -> moving.applyCentralImpulse(new Vector3f(5, 0, 0)));
                    helper.runAfterDelay(12, () -> {
                        helper.assertTrue(immune.getX() > previous + 0.11, "Impact did not displace the lava floater");
                        helper.assertValueEqual(immune.getItem().getCount(), 3, "Netherite count");
                        helper.assertValueEqual(modded.getItem().getCount(), 2, "Modded item count");
                    });
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    for (int x = 1; x < 10; x++) {
                        for (int z = 1; z < 4; z++) {
                            for (int y = 1; y <= 3; y++) {
                                world.setBlockAndUpdate(pool.offset(x, y, z), Blocks.AIR.defaultBlockState());
                            }
                        }
                    }
                })
                .thenWaitUntil(() -> {
                    helper.assertTrue(body.getLavaImmersion() == 0 && customBody.getLavaImmersion() == 0
                                    && immune.getY() < pool.getY() + 1.25 && modded.getY() < pool.getY() + 1.25,
                            "Items should leave the drained lava and land on the floor");
                    helper.assertTrue(immune.getY() >= pool.getY() + 1 && modded.getY() >= pool.getY() + 1,
                            "Both fire-resistant stacks must still be supported by terrain");
                })
                .thenExecute(() -> {
                    immune.discard();
                    modded.discard();
                    if (ticket) {
                        world.setChunkForced(chunk.x, chunk.z, false);
                    }
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 1000)
    public static void measuresViscousLavaAscentAndBothBubbleDirections(GameTestHelper helper) {
        var world = helper.getLevel();
        var pool = new BlockPos(-267, 110, -205);
        var tickets = new java.util.ArrayList<ChunkPos>();
        var bases = java.util.List.of(Blocks.STONE, Blocks.SOUL_SAND, Blocks.MAGMA_BLOCK, Blocks.STONE, Blocks.STONE);
        for (int i = 0; i < bases.size(); i++) {
            var center = pool.east(i * 3);
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    var chunk = new ChunkPos(center.offset(x, 0, z));
                    if (world.setChunkForced(chunk.x, chunk.z, true)) {
                        tickets.add(chunk);
                    }
                    for (int y = 0; y <= 5; y++) {
                        var block = y == 0 ? x == 0 && z == 0 ? bases.get(i) : Blocks.STONE
                                : x != 0 || z != 0 ? Blocks.GLASS
                                : y == 5 ? Blocks.AIR : i >= 3 ? Blocks.LAVA : Blocks.WATER;
                        world.setBlockAndUpdate(center.offset(x, y, z), block.defaultBlockState());
                    }
                }
            }
            if (i == 1 || i == 2) {
                net.minecraft.world.level.block.BubbleColumnBlock.updateColumn(world, center.above(), bases.get(i).defaultBlockState());
                helper.assertTrue(world.getBlockState(center.above(4)).is(Blocks.BUBBLE_COLUMN)
                                && world.getBlockState(center.above(4)).getValue(net.minecraft.world.level.block.BubbleColumnBlock.DRAG_DOWN) == (i == 2),
                        "Expected vanilla to generate a complete directed column");
            }
        }

        var items = java.util.List.of(
                spawnAt(helper, pool.above(2), new ItemStack(Items.STONE), 0.2),
                spawnAt(helper, pool.offset(3, 2, 0), new ItemStack(Items.STONE), 0.2),
                spawnAt(helper, pool.offset(6, 5, 0), new ItemStack(Items.STONE), 0.05),
                spawnAt(helper, pool.offset(9, 2, 0), new ItemStack(Items.STONE), 0.2),
                spawnAt(helper, pool.offset(12, 4, 0), new ItemStack(Items.IRON_SWORD), 0.08));
        var tag = "dropz_liquid_calibration";
        items.forEach(item -> { item.addTag(tag); protectCalibrationItem(item); });
        var equipment = EntityPhysicsElement.get(items.getLast()).getRigidBody();
        equipment.getSpace().updateEntityBody(equipment, body -> {
            body.setLinearVelocity(new Vector3f(0.8f, -5.5f, -0.5f));
            body.setAngularVelocity(new Vector3f(1.2f, 0.3f, 0.8f));
        });
        var peak = new float[bases.size()];
        var highest = new double[bases.size()];
        var lowest = new double[bases.size()];
        boolean[] wet = new boolean[bases.size()];
        java.util.Arrays.fill(lowest, Double.POSITIVE_INFINITY);
        double surface = pool.getY() + 4 + 8 / 9d;
        helper.startSequence().thenExecuteFor(240, () -> {
            if (helper.getTick() < 25) {
                world.getEntitiesOfClass(ItemEntity.class, new AABB(pool).inflate(15),
                                item -> item.getTags().contains(tag) && !items.contains(item))
                        .forEach(ItemEntity::discard);
            }
            for (int i = 0; i < items.size(); i++) {
                var item = items.get(i);
                var body = EntityPhysicsElement.get(item).getRigidBody();
                float vy = body.getLinearVelocity(new Vector3f()).y;
                if (i >= 3) {
                    if (body.getLavaImmersion() > 0.8f) {
                        wet[i] = true;
                        peak[i] = Math.max(peak[i], vy);
                    }
                } else if (body.getWaterImmersion() > 0.55f) {
                    wet[i] = true;
                    peak[i] = Math.max(peak[i], i == 2 ? -vy : vy);
                }
                lowest[i] = Math.min(lowest[i], item.getY());
                highest[i] = Math.max(highest[i], item.getY());
            }
        }).thenExecute(() -> {
            dev.lazurite.dropz.Dropz.LOGGER.info("Liquid calibration (still water, up column, down column, lava block, lava sword): "
                            + "peak immersed m/s {}, min Y {}, max Y {}, surface {}",
                    java.util.Arrays.toString(peak), java.util.Arrays.toString(lowest), java.util.Arrays.toString(highest), surface);
            helper.assertTrue(wet[0] && wet[1] && wet[2] && wet[3], "Calibration bodies did not enter the sampled liquids");
            helper.assertTrue(peak[1] > peak[0] + 1 && highest[1] > surface + 0.22,
                    "Upward bubbles must accelerate and eject the item noticeably above the surface");
            helper.assertTrue(peak[2] > 1.1 && lowest[2] < pool.getY() + 1.45 && items.get(2).getY() < pool.getY() + 1.45,
                    "Downward bubbles must overpower buoyancy and hold an item near the bottom");
            helper.assertTrue(peak[3] < 1.25 && peak[3] > 0.3 && peak[3] < peak[0] * 0.65,
                    "Submerged lava ascent must be gradual");
            for (int i = 3; i < items.size(); i++) {
                var item = items.get(i);
                helper.assertTrue(item.isAlive() && Math.abs(item.getY() - surface) < 0.2,
                        "Fire-resistant item failed to settle near the lava surface " + item.position());
            }
        }).thenWaitUntil(() -> helper.assertTrue(!EntityPhysicsElement.get(items.getFirst()).getRigidBody().isActive(),
                "The still-water control should sleep at equilibrium"))
                .thenExecute(() -> {
                    highest[0] = items.getFirst().getY();
                    world.setBlockAndUpdate(pool, Blocks.SOUL_SAND.defaultBlockState());
                    net.minecraft.world.level.block.BubbleColumnBlock.updateColumn(world, pool.above(), Blocks.SOUL_SAND.defaultBlockState());
                    helper.assertTrue(world.getBlockState(pool.above(4)).is(Blocks.BUBBLE_COLUMN), "Sleeping control needs a real bubble column");
                })
                .thenWaitUntil(() -> helper.assertTrue(items.getFirst().getY() > highest[0] + 0.035
                                && EntityPhysicsElement.get(items.getFirst()).getRigidBody().isActive(),
                        "The new column did not wake and lift the sleeping control: " + items.getFirst().position()))
                .thenExecute(() -> {
                    items.forEach(ItemEntity::discard);
                    tickets.forEach(chunk -> world.setChunkForced(chunk.x, chunk.z, false));
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 700)
    public static void measuresForcesOnTheFirstVerticalFluidContact(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = new BlockPos(-313, 113, -231);
        var bases = java.util.List.of(Blocks.STONE, Blocks.STONE, Blocks.STONE, Blocks.SOUL_SAND, Blocks.MAGMA_BLOCK);
        var tickets = new java.util.ArrayList<ChunkPos>();
        var items = new java.util.ArrayList<ItemEntity>();
        var tag = "dropz_vertical_fluid_entry";
        for (int i = 0; i < bases.size(); i++) {
            var column = origin.east(i * 3);
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    var wall = column.offset(x, 0, z);
                    var chunk = new ChunkPos(wall);
                    if (level.setChunkForced(chunk.x, chunk.z, true)) {
                        tickets.add(chunk);
                    }
                    level.setBlockAndUpdate(wall, (x == 0 && z == 0 ? bases.get(i) : Blocks.STONE).defaultBlockState());
                    for (int y = 1; y <= 2; y++) {
                        var liquid = i == 1 ? Blocks.LAVA : Blocks.WATER;
                        level.setBlockAndUpdate(wall.above(y), (x == 0 && z == 0 ? liquid : Blocks.GLASS).defaultBlockState());
                    }
                    level.setBlockAndUpdate(wall.above(3), Blocks.AIR.defaultBlockState());
                }
            }
            if (i >= 3) {
                net.minecraft.world.level.block.BubbleColumnBlock.updateColumn(level, column.above(), bases.get(i).defaultBlockState());
            }
            var item = spawnAt(helper, column.above(3), new ItemStack(Items.STONE), 0.06);
            item.addTag(tag);
            protectCalibrationItem(item);
            items.add(item);
        }

        var bodies = items.stream().map(item -> EntityPhysicsElement.get(item).getRigidBody()).toList();
        var liquidEntryY = new float[items.size()];
        for (int i = 0; i < items.size(); i++) {
            var cell = origin.offset(i * 3, 2, 0);
            liquidEntryY[i] = cell.getY() + level.getFluidState(cell).getHeight(level, cell) + 0.131f;
        }
        var result = new AtomicReference<float[][]>();
        helper.startSequence()
                .thenExecuteFor(15, () -> level.getEntitiesOfClass(ItemEntity.class, new AABB(origin).inflate(15),
                                item -> item.getTags().contains(tag) && !items.contains(item))
                        .forEach(ItemEntity::discard))
                .thenWaitUntil(() -> helper.assertTrue(bodies.stream().allMatch(EntityRigidBody::isInWorld), "Fluid probes must join the space"))
                .thenExecute(() -> {
                    var first = bodies.getFirst();
                    var space = first.getSpace();
                    space.updateEntityBody(first, ignored -> {
                        for (int i = 0; i < bodies.size(); i++) {
                            var body = bodies.get(i);
                            body.setPhysicsRotation(new Quaternion());
                            body.setPhysicsLocation(new Vector3f(origin.getX() + i * 3 + 0.5f, liquidEntryY[i], origin.getZ() + 0.5f));
                            body.setLinearVelocity(new Vector3f(0.5f, i < 2 ? -24 : -2, 0));
                            body.setAngularVelocity(new Vector3f(0, 2, 0));
                            body.setGravity(Vector3f.ZERO);
                            body.activate();
                        }
                        space.addTickListener(new com.jme3.bullet.PhysicsTickListener() {
                            @Override
                            public void prePhysicsTick(com.jme3.bullet.PhysicsSpace physics, float dt) {}

                            @Override
                            public void physicsTick(com.jme3.bullet.PhysicsSpace physics, float dt) {
                                if (result.get() != null) {
                                    return;
                                }
                                var measurements = new float[bodies.size()][4];
                                for (int i = 0; i < bodies.size(); i++) {
                                    var body = bodies.get(i);
                                    var velocity = body.getLinearVelocity(new Vector3f());
                                    measurements[i][0] = velocity.y;
                                    measurements[i][1] = body.getWaterImmersion() + body.getLavaImmersion();
                                    measurements[i][2] = velocity.x;
                                    measurements[i][3] = body.getAngularVelocity(new Vector3f()).y;
                                }
                                result.set(measurements);
                                space.getWorkerThread().execute(() -> space.removeTickListener(this));
                            }
                        });
                    });
                })
                .thenWaitUntil(() -> helper.assertTrue(result.get() != null, "Entry probes did not complete a substep"))
                .thenExecute(() -> {
                    var first = result.get();
                    dev.lazurite.dropz.Dropz.LOGGER.info("DROPZ FIRST FLUID CONTACT (fast water, fast lava, slow water, up, down; "
                                    + "vertical m/s, initial immersion, horizontal m/s, spin rad/s): {}",
                            java.util.Arrays.deepToString(first));
                    for (var probe : first) {
                        helper.assertTrue(probe[1] < 0.001f, "Measure the first substep, before static immersion begins");
                    }
                    helper.assertTrue(first[0][0] < -23.8f && first[1][0] > first[0][0] + 1.5 && first[1][0] < -15,
                            "The first lava contact should brake the vertical entry without advancing the ordinary water response");
                    helper.assertTrue(first[3][0] > first[2][0] + 0.015f && first[4][0] < first[2][0] - 0.008f,
                            "The two column directions should affect the first contact in opposite directions");
                    helper.assertTrue(Math.abs(first[1][2] - first[0][2]) < 0.002f && Math.abs(first[1][3] - first[0][3]) < 0.002f,
                            "The swept entry should leave the initially dry sideways speed and spin alone");
                    items.forEach(ItemEntity::discard);
                    tickets.forEach(chunk -> level.setChunkForced(chunk.x, chunk.z, false));
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void measuresDeepPoolEntryAndResurfacing(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = new BlockPos(-351, 104, -269);
        var tickets = new java.util.ArrayList<ChunkPos>();
        var items = new java.util.ArrayList<ItemEntity>();
        var stacks = java.util.List.of(Items.STONE, Items.STONE, Items.DIAMOND,
                Items.STONE, Items.STONE, Items.IRON_SWORD);
        int[] heights = {2, 8, 2, 2, 8, 2};
        var tag = "dropz_deep_fluid_entry";
        for (int i = 0; i < heights.length; i++) {
            var center = origin.east(i * 4);
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    var pos = center.offset(x, 0, z);
                    var chunk = new ChunkPos(pos);
                    if (level.setChunkForced(chunk.x, chunk.z, true)) {
                        tickets.add(chunk);
                    }
                    level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
                    for (int y = 1; y <= 6; y++) {
                        var liquid = i < 3 ? Blocks.WATER : Blocks.LAVA;
                        level.setBlockAndUpdate(pos.above(y), (x == 0 && z == 0 ? liquid : Blocks.GLASS).defaultBlockState());
                    }
                    level.setBlockAndUpdate(pos.above(7), Blocks.AIR.defaultBlockState());
                }
            }
            var item = new ItemEntity(level, center.getX() + 0.5, center.getY() + 6 + 8.0 / 9 + heights[i], center.getZ() + 0.5,
                    new ItemStack(stacks.get(i)), 0, 0, 0);
            item.setNeverPickUp();
            item.addTag(tag);
            helper.assertTrue(level.addFreshEntity(item), "Could not spawn pool entry probe");
            protectCalibrationItem(item);
            items.add(item);
        }
        var bodies = items.stream().map(item -> EntityPhysicsElement.get(item).getRigidBody()).toList();
        double surface = origin.getY() + 6 + 8d / 9;
        var samples = new AtomicReference<double[][]>();
        helper.startSequence()
                .thenExecuteFor(15, () -> level.getEntitiesOfClass(ItemEntity.class, new AABB(origin).inflate(24),
                                item -> item.getTags().contains(tag) && !items.contains(item))
                        .forEach(ItemEntity::discard))
                .thenWaitUntil(() -> helper.assertTrue(bodies.stream().allMatch(EntityRigidBody::isInWorld), "Pool entry probes must join"))
                .thenExecute(() -> {
                    var first = bodies.getFirst();
                    var space = first.getSpace();
                    space.updateEntityBody(first, ignored -> {
                        for (int i = 0; i < bodies.size(); i++) {
                            var body = bodies.get(i);
                            body.setPhysicsLocation(new Vector3f(origin.getX() + i * 4 + 0.5f, (float) surface + heights[i], origin.getZ() + 0.5f));
                            body.setPhysicsRotation(new Quaternion());
                            body.setLinearVelocity(new Vector3f(0, i % 3 == 2 ? -16 : 0, 0));
                            body.setAngularVelocity(Vector3f.ZERO);
                            body.activate();
                        }
                        space.addTickListener(new com.jme3.bullet.PhysicsTickListener() {
                            private final double[][] metrics = new double[bodies.size()][3];
                            private final double[] entryTime = new double[bodies.size()];
                            private final Vector3f point = new Vector3f();
                            private double seconds;

                            @Override
                            public void prePhysicsTick(com.jme3.bullet.PhysicsSpace physics, float dt) {
                                for (int i = 0; i < bodies.size(); i++) {
                                    var body = bodies.get(i);
                                    if (metrics[i][0] == 0 && body.getPhysicsLocation(point).y < surface + 0.13) {
                                        metrics[i][0] = -body.getLinearVelocity(point).y;
                                        entryTime[i] = seconds;
                                    }
                                }
                            }

                            @Override
                            public void physicsTick(com.jme3.bullet.PhysicsSpace physics, float dt) {
                                if (samples.get() != null) {
                                    return;
                                }
                                seconds += dt;
                                for (int i = 0; i < bodies.size(); i++) {
                                    double depth = surface - bodies.get(i).getPhysicsLocation(point).y;
                                    if (metrics[i][2] == 0) {
                                        metrics[i][1] = Math.max(metrics[i][1], depth);
                                        if (metrics[i][1] > 0.15 && depth < 0.09) {
                                            metrics[i][2] = seconds - entryTime[i];
                                        }
                                    }
                                }
                                if (seconds >= 9 || java.util.Arrays.stream(metrics).allMatch(values -> values[2] > 0)) {
                                    samples.set(metrics);
                                    space.getWorkerThread().execute(() -> space.removeTickListener(this));
                                }
                            }
                        });
                    });
                })
                .thenWaitUntil(() -> helper.assertTrue(samples.get() != null, "Deep pool measurements did not complete"))
                .thenExecute(() -> {
                    var measured = samples.get();
                    dev.lazurite.dropz.Dropz.LOGGER.info("DROPZ DEEP FLUID ENTRY (water then lava, short drop, high drop, downward throw; "
                                    + "entry m/s, depth blocks, return seconds): {}", java.util.Arrays.deepToString(measured));
                    helper.assertTrue(measured[1][1] > 1.35 && measured[1][1] < 2.35
                                    && measured[4][1] > 0.85 && measured[4][1] < 1.8,
                            "The high drop should visibly penetrate both liquids");
                    helper.assertTrue(measured[0][1] < measured[1][1] && measured[3][1] < measured[4][1]
                                    && measured[1][1] > measured[4][1] && measured[4][2] > 1.0,
                            "Entry speed and the higher viscosity of lava should affect depth and recovery");
                    for (int i = 0; i < items.size(); i++) {
                        helper.assertTrue(items.get(i).isAlive() && measured[i][2] > 0, "A probe failed to resurface");
                        items.get(i).discard();
                    }
                    tickets.forEach(chunk -> level.setChunkForced(chunk.x, chunk.z, false));
                })
                .thenSucceed();
    }

    private static void protectCalibrationItem(ItemEntity item) {
        dev.lazurite.dropz.effect.ItemEffects.apply(item, new net.minecraft.world.effect.MobEffectInstance(
                net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, 1200, 0, false, false));
    }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void measuresSubmergedVelocityDecay(GameTestHelper helper) {
        var world = helper.getLevel();
        var water = new BlockPos(-147, 99, -22);
        var lava = new BlockPos(-147, 99, -38);
        var waterChunk = new ChunkPos(water);
        var lavaChunk = new ChunkPos(lava);
        boolean waterTicket = world.setChunkForced(waterChunk.x, waterChunk.z, true);
        boolean lavaTicket = world.setChunkForced(lavaChunk.x, lavaChunk.z, true);
        fillLiquidPool(helper, water, Blocks.WATER);
        fillLiquidPool(helper, lava, Blocks.LAVA);
        var swimmer = spawnAt(helper, water.offset(3, 2, 2), new ItemStack(Items.NETHERITE_SCRAP), 0.3);
        var floater = spawnAt(helper, lava.offset(3, 2, 2), new ItemStack(Items.NETHERITE_SCRAP), 0.3);
        var w = EntityPhysicsElement.get(swimmer).getRigidBody();
        var l = EntityPhysicsElement.get(floater).getRigidBody();
        var result = new AtomicReference<float[]>();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(w.isInWorld() && l.isInWorld(), "Liquid drag probes did not join"))
                .thenExecute(() -> w.getSpace().updateEntityBody(w, ignored -> {
                    for (var body : java.util.List.of(w, l)) {
                        body.setGravity(Vector3f.ZERO);
                        body.setBuoyancyType(dev.lazurite.rayon.impl.bullet.collision.body.ElementRigidBody.BuoyancyType.NONE);
                        body.setLinearVelocity(new Vector3f(8, 0, 0));
                        body.setAngularVelocity(new Vector3f(0, 6, 0));
                    }
                    var space = w.getSpace();
                    space.addTickListener(new com.jme3.bullet.PhysicsTickListener() {
                        private int steps;

                        @Override
                        public void prePhysicsTick(com.jme3.bullet.PhysicsSpace physics, float dt) {}

                        @Override
                        public void physicsTick(com.jme3.bullet.PhysicsSpace physics, float dt) {
                            if (++steps == 15) {
                                result.set(new float[] {w.getLinearVelocity(new Vector3f()).x,
                                        w.getAngularVelocity(new Vector3f()).y, l.getLinearVelocity(new Vector3f()).x,
                                        l.getAngularVelocity(new Vector3f()).y});
                                space.getWorkerThread().execute(() -> space.removeTickListener(this));
                            }
                        }
                    });
                }))
                .thenWaitUntil(() -> helper.assertTrue(result.get() != null, "Submerged drag probes did not finish"))
                .thenExecute(() -> {
                    var speeds = result.get();
                    helper.assertTrue(speeds[0] > 4.8f && speeds[0] < 6.1f && speeds[1] > 3.7f && speeds[1] < 4.6f,
                            "Unexpected water drag after 0.25 seconds: " + java.util.Arrays.toString(speeds));
                    helper.assertTrue(speeds[2] > 0.5f && speeds[2] < speeds[0] * 0.52f
                                    && speeds[3] > 0.4f && speeds[3] < speeds[1] * 0.55f,
                            "Lava must resist forward motion and spin more than water: " + java.util.Arrays.toString(speeds));
                    dev.lazurite.dropz.Dropz.LOGGER.info("DROPZ FLUID DECAY, 15 steps from 8 m/s and 6 rad/s: {}", speeds);
                    swimmer.discard();
                    floater.discard();
                    if (waterTicket) {
                        world.setChunkForced(waterChunk.x, waterChunk.z, false);
                    }
                    if (lavaTicket) {
                        world.setChunkForced(lavaChunk.x, lavaChunk.z, false);
                    }
                })
                .thenSucceed();
    }

    private static void fillLiquidPool(GameTestHelper helper, BlockPos origin, net.minecraft.world.level.block.Block liquid) {
        var world = helper.getLevel();
        for (int x = 0; x <= 10; x++) {
            for (int z = 0; z <= 4; z++) {
                world.setBlockAndUpdate(origin.offset(x, 0, z), Blocks.STONE.defaultBlockState());
                var block = x == 0 || x == 10 || z == 0 || z == 4 ? Blocks.STONE : liquid;
                for (int y = 1; y <= 3; y++) {
                    world.setBlockAndUpdate(origin.offset(x, y, z), block.defaultBlockState());
                }
            }
        }
    }

    @GameTest(template = "empty", timeoutTicks = 1400)
    public static void recoversSleepingItemsFromNewBlockCollisionShapes(GameTestHelper helper) {
        var world = helper.getLevel();
        var base = new BlockPos(110, 102, -126);
        var chunk = new ChunkPos(base);
        boolean ticket = world.setChunkForced(chunk.x, chunk.z, true);
        for (int x = -2; x <= 2; x++) {
            for (int z = -1; z <= 13; z++) {
                world.setBlockAndUpdate(base.offset(x, 0, z), Blocks.STONE.defaultBlockState());
            }
        }
        var room = new BlockPos[] {base.above(), base.offset(0, 1, 3), base.offset(0, 1, 6),
                base.offset(0, 1, 9), base.offset(0, 1, 12)};
        for (var pos : room) {
            world.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            world.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1.2),
                    item -> item.getTags().contains("dropz_recovery")).forEach(ItemEntity::discard);
        }
        world.setBlockAndUpdate(room[0].east(), Blocks.GLASS.defaultBlockState());
        world.setBlockAndUpdate(room[0].west(), Blocks.GLASS.defaultBlockState());
        var states = java.util.List.of(Blocks.STONE.defaultBlockState(), Blocks.STONE_SLAB.defaultBlockState(),
                Blocks.OAK_STAIRS.defaultBlockState(), Blocks.COBBLESTONE_WALL.defaultBlockState(),
                Blocks.STONE_SLAB.defaultBlockState().setValue(net.minecraft.world.level.block.SlabBlock.TYPE,
                        net.minecraft.world.level.block.state.properties.SlabType.TOP));
        var items = new java.util.ArrayList<ItemEntity>();
        for (var pos : room) {
            var item = spawnAt(helper, pos, new ItemStack(Items.DIAMOND, 4), 0.23);
            item.addTag("dropz_recovery");
            items.add(item);
        }
        var pile = java.util.List.of(
                new ItemEntity(world, room[0].getX() + 0.5, room[0].getY() + 0.23, room[0].getZ() + 0.18,
                        new ItemStack(Items.EMERALD, 2), 0, 0, 0),
                new ItemEntity(world, room[0].getX() + 0.5, room[0].getY() + 0.23, room[0].getZ() + 0.82,
                        new ItemStack(Items.AMETHYST_SHARD, 3), 0, 0, 0));
        for (var item : pile) {
            item.setNeverPickUp();
            item.addTag("dropz_recovery");
            helper.assertTrue(world.addFreshEntity(item), "Could not add the placement pile fixture");
        }
        var started = new java.util.ArrayList<net.minecraft.world.phys.Vec3>();
        helper.startSequence()
                .thenWaitUntil(() -> {
                    for (var item : items) {
                        var body = EntityPhysicsElement.get(item).getRigidBody();
                        helper.assertTrue(body.isInWorld() && !body.isActive(), "Placement fixture must sleep before the block appears");
                    }
                    for (var item : pile) {
                        var body = EntityPhysicsElement.get(item).getRigidBody();
                        helper.assertTrue(body.isInWorld() && !body.isActive(), "Crowded placement fixture must start at rest");
                    }
                })
                .thenExecute(() -> {
                    for (int index = 0; index < room.length; index++) {
                        started.add(items.get(index).position());
                        world.setBlockAndUpdate(room[index], states.get(index));
                    }
                })
                .thenWaitUntil(() -> {
                    float fastest = 0;
                    for (int index = 0; index < room.length; index++) {
                        var item = items.get(index);
                        var pos = room[index];
                        var body = EntityPhysicsElement.get(item).getRigidBody();
                        var box = body.getCurrentMinecraftBoundingBox().deflate(0.008);
                        for (var part : world.getBlockState(pos).getCollisionShape(world, pos).toAabbs()) {
                            helper.assertTrue(!box.intersects(part.move(pos)), "Item is still embedded in "
                                    + world.getBlockState(pos) + " at " + item.position());
                        }
                        double traveled = item.position().distanceTo(started.get(index));
                        helper.assertTrue(traveled < 1.85, "Placement caused excessive travel before clearing the pile: " + traveled);
                        if (index == room.length - 1) {
                            helper.assertTrue(traveled < 0.04, "An item under the empty half of a slab moved");
                        }
                        if (index < room.length - 1) {
                            fastest = Math.max(fastest, body.getLinearVelocity(new Vector3f()).length());
                        }
                        helper.assertValueEqual(item.getItem().getCount(), 4, "Placement conserved item count");
                    }
                    for (var item : pile) {
                        var box = EntityPhysicsElement.get(item).getRigidBody().getCurrentMinecraftBoundingBox().deflate(0.008);
                        helper.assertTrue(item.isAlive() && !box.intersects(new AABB(room[0])),
                                "Placement must clear the pile without removing any of its drops");
                    }
                    helper.assertValueEqual(pile.stream().mapToInt(item -> item.getItem().getCount()).sum(), 5, "Crowded placement kept both stacks");
                    helper.assertTrue(fastest > 1.34f, "Placed shapes should leave drops moving after their overlap has cleared");
                    dev.lazurite.dropz.Dropz.LOGGER.info("DROPZ PLACEMENT RECOVERY: fastest drop after clearance {} m/s", fastest);
                    helper.assertTrue(Math.abs(items.getFirst().getX() - started.getFirst().x) < 0.2,
                            "Recovery crossed a neighboring glass block");
                })
                .thenExecute(() -> {
                    items.forEach(ItemEntity::discard);
                    pile.forEach(ItemEntity::discard);
                    if (ticket) {
                        world.setChunkForced(chunk.x, chunk.z, false);
                    }
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 1500)
    public static void playersMobsAndVehiclesDisplaceItemsAndMobsCarryThem(GameTestHelper helper) {
        var world = helper.getLevel();
        var floor = new BlockPos(421, 123, 419);
        var chunk = new ChunkPos(floor);
        boolean ticket = world.setChunkForced(chunk.x, chunk.z, true);
        for (int x = -2; x <= 7; x++) {
            for (int z = -1; z <= 11; z++) {
                world.setBlockAndUpdate(floor.offset(x, 0, z), Blocks.STONE.defaultBlockState());
            }
        }
        var fixtureTag = "dropz_entity_proxy_fixture";
        world.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new AABB(floor).inflate(13),
                e -> e.getTags().contains(fixtureTag)).forEach(net.minecraft.world.entity.Entity::discard);
        var player = new net.neoforged.neoforge.common.util.FakePlayer(world,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DropzPusher"));
        ServerPickup.setPreference(player, PickupMode.USE);
        var pig = net.minecraft.world.entity.EntityType.PIG.create(world);
        var boat = net.minecraft.world.entity.EntityType.BOAT.create(world);
        var cart = net.minecraft.world.entity.EntityType.MINECART.create(world);
        var carrier = net.minecraft.world.entity.EntityType.SHEEP.create(world);
        var pushers = java.util.List.of(player, pig, boat, cart);
        var items = new java.util.ArrayList<ItemEntity>();
        for (int index = 0; index < pushers.size(); index++) {
            var entity = pushers.get(index);
            entity.setNoGravity(true);
            if (entity instanceof net.minecraft.world.entity.Mob mob) {
                mob.setNoAi(true);
            }
            entity.setPos(floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 0.5 + index * 2);
            if (entity == player) {
                world.addNewPlayer(player);
            } else {
                entity.addTag(fixtureTag);
                helper.assertTrue(world.addFreshEntity(entity), "Could not spawn a pusher");
            }
            var item = spawnAt(helper, floor.offset(2, 1, index * 2), new ItemStack(Items.DIAMOND, index + 1), 0.18);
            item.addTag(fixtureTag);
            items.add(item);
        }
        carrier.addTag(fixtureTag);
        carrier.setNoAi(true);
        carrier.setNoGravity(true);
        carrier.setPos(floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 9.5);
        helper.assertTrue(world.addFreshEntity(carrier), "Could not spawn the carrier");
        double platformY = carrier.getBoundingBox().maxY;
        var riding = new ItemEntity(world, carrier.getX(), platformY + 0.135, carrier.getZ(), new ItemStack(Items.OAK_PLANKS), 0, 0, 0);
        riding.setNeverPickUp();
        riding.addTag(fixtureTag);
        helper.assertTrue(world.addFreshEntity(riding), "Could not spawn the item on a mob");
        double ridingX = riding.getX();
        double itemX = items.getFirst().getX();
        double initialPusherX = player.getX();

        helper.startSequence()
                .thenExecuteFor(25, () -> world.getEntitiesOfClass(net.minecraft.world.entity.Entity.class,
                                new AABB(floor).inflate(13), entity -> entity.getTags().contains(fixtureTag)
                                        && !pushers.contains(entity) && !items.contains(entity) && entity != carrier && entity != riding)
                        .forEach(net.minecraft.world.entity.Entity::discard))
                .thenWaitUntil(() -> {
                    for (var item : items) {
                        var body = EntityPhysicsElement.get(item).getRigidBody();
                        helper.assertTrue(body.isInWorld() && !body.isActive(), "Pusher fixture must settle before contact");
                    }
                    var rideBody = EntityPhysicsElement.get(riding).getRigidBody();
                    helper.assertTrue(rideBody.isInWorld() && rideBody.getLinearVelocity(new Vector3f()).length() < 0.08f,
                            "Carried stack did not settle before its support started moving");
                    helper.assertTrue(riding.getY() >= platformY && riding.getY() < platformY + 0.27,
                            "Mob box did not support the item: " + riding.position() + " vs " + platformY);
                })
                .thenExecuteFor(53, () -> {
                    for (var entity : pushers) {
                        double x = Math.min(initialPusherX + 2.4, entity.getX() + 0.05);
                        entity.setPos(x, entity.getY(), entity.getZ());
                    }
                    carrier.setPos(Math.min(ridingX + 0.62, carrier.getX() + 0.02), carrier.getY(), carrier.getZ());
                })
                .thenWaitUntil(() -> {
                    for (int index = 0; index < pushers.size(); index++) {
                        var item = items.get(index);
                        helper.assertTrue(item.getX() > itemX + 0.22, pushers.get(index).getType()
                                + " did not push its sleeping item: " + item.position());
                        helper.assertValueEqual(item.getItem().getCount(), index + 1, "Pushing conserved the stack");
                    }
                    helper.assertTrue(riding.getX() > ridingX + 0.18 && riding.getY() >= platformY - 0.05
                                    && Math.abs(riding.getX() - carrier.getX()) < 0.43,
                            "Moving sheep did not carry a resting item: " + riding.position());
                    helper.assertTrue(player.getInventory().countItem(Items.DIAMOND) == 0 && player.getX() > initialPusherX + 2.3,
                            "Use-mode contact interfered with player movement or collected the stack");
                })
                .thenIdle(80)
                .thenExecute(carrier::discard)
                .thenWaitUntil(() -> helper.assertTrue(riding.getY() < platformY - 0.5,
                        "A stack must fall when its entity support disappears"))
                .thenExecute(() -> {
                    items.forEach(ItemEntity::discard);
                    riding.discard();
                    for (var pusher : pushers) {
                        if (pusher != player) {
                            pusher.discard();
                        }
                    }
                    world.removePlayerImmediately(player, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
                    NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(player));
                    if (ticket) {
                        world.setChunkForced(chunk.x, chunk.z, false);
                    }
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "entity_momentum", timeoutTicks = 3000)
    public static void measuresEntityMomentumAndStationarySupport(GameTestHelper helper) {
        var world = helper.getLevel();
        var floor = new BlockPos(461, 139, 389);
        var tickets = new java.util.ArrayList<ChunkPos>();
        for (int x = 0; x <= 38; x++) {
            for (int z = 0; z <= 13; z++) {
                var pos = floor.offset(x, 0, z);
                var chunk = new ChunkPos(pos);
                if (world.setChunkForced(chunk.x, chunk.z, true)) {
                    tickets.add(chunk);
                }
                world.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            }
        }
        var tag = "dropz_contact_calibration";
        world.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new AABB(floor).inflate(45),
                entity -> entity.getTags().contains(tag)).forEach(net.minecraft.world.entity.Entity::discard);
        var pushers = new java.util.ArrayList<net.minecraft.server.level.ServerPlayer>();
        var targets = new java.util.ArrayList<ItemEntity>();
        double[] speeds = {0.065, 0.216, 0.281, 0, 0, 0.84};
        float[] peak = new float[speeds.length];
        double initialX = floor.getX() + 0.60;
        double finishX = floor.getX() + 3.8;
        for (int i = 0; i < speeds.length; i++) {
            var player = new net.neoforged.neoforge.common.util.FakePlayer(world,
                    new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DropzPace" + i));
            player.setNoGravity(true);
            player.setShiftKeyDown(i == 0);
            player.setSprinting(i >= 2);
            if (i == 3 || i == 4) {
                double base = player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
                player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED,
                        1200, i == 3 ? 0 : 4));
                speeds[i] = speeds[2] * player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) / base;
            }
            player.setPos(initialX, floor.getY() + 1, floor.getZ() + 0.5 + i * 2);
            world.addNewPlayer(player);
            ServerPickup.setPreference(player, PickupMode.DISABLED);
            pushers.add(player);
            var target = spawnAt(helper, floor.offset(2, 1, i * 2), new ItemStack(Items.SMOOTH_STONE, i + 1), 0.2);
            target.addTag(tag);
            targets.add(target);
        }

        var types = java.util.List.of(net.minecraft.world.entity.EntityType.GHAST, net.minecraft.world.entity.EntityType.SHEEP,
                net.minecraft.world.entity.EntityType.BOAT, net.minecraft.world.entity.EntityType.MINECART);
        var platforms = new java.util.ArrayList<net.minecraft.world.entity.Entity>();
        var supported = new java.util.ArrayList<ItemEntity>();
        for (int i = 0; i < types.size(); i++) {
            var support = types.get(i).create(world);
            support.setNoGravity(true);
            if (support instanceof net.minecraft.world.entity.Mob mob) {
                mob.setNoAi(true);
                mob.setPersistenceRequired();
            }
            support.setPos(floor.getX() + 34.5, floor.getY() + 1, floor.getZ() + 1 + i * 2.8);
            support.addTag(tag);
            helper.assertTrue(world.addFreshEntity(support), "Could not spawn stationary " + types.get(i));
            platforms.add(support);
            var item = new ItemEntity(world, support.getX(), support.getBoundingBox().maxY + 0.55, support.getZ(),
                    new ItemStack(Items.OAK_PLANKS, i + 1), 0, 0, 0);
            item.setNeverPickUp();
            item.addTag(tag);
            helper.assertTrue(world.addFreshEntity(item), "Could not spawn support fixture");
            supported.add(item);
        }
        var settled = new java.util.ArrayList<net.minecraft.world.phys.Vec3>();
        double[] startingX = new double[speeds.length];
        helper.startSequence()
                .thenExecuteFor(35, () -> world.getEntitiesOfClass(net.minecraft.world.entity.Entity.class,
                                new AABB(floor).inflate(45), entity -> entity.getTags().contains(tag)
                                        && !platforms.contains(entity) && !supported.contains(entity) && !targets.contains(entity))
                        .forEach(net.minecraft.world.entity.Entity::discard))
                .thenWaitUntil(() -> {
                    for (int i = 0; i < supported.size(); i++) {
                        var item = supported.get(i);
                        var body = EntityPhysicsElement.get(item).getRigidBody();
                        double top = platforms.get(i).getBoundingBox().maxY;
                        double bottom = body.getCurrentMinecraftBoundingBox().minY;
                        helper.assertTrue(body.isInWorld() && !body.isActive() && bottom >= top - 0.04
                                && bottom < top + 0.10, "Did not settle on " + types.get(i) + ": " + item.position()
                                + " bounds bottom " + bottom + " top " + top);
                    }
                    for (var item : targets) {
                        helper.assertTrue(!EntityPhysicsElement.get(item).getRigidBody().isActive(),
                                "Side contact target must start asleep");
                    }
                })
                .thenExecute(() -> {
                    supported.forEach(item -> settled.add(item.position()));
                    for (int i = 0; i < speeds.length; i++) {
                        startingX[i] = targets.get(i).getX();
                    }
                })
                .thenExecuteFor(45, () -> {
                    // The GameTest server sprints ticks. Sample each completed physics frame
                    // while the players approach and cross the contact plane at their configured speeds.
                    var worker = EntityPhysicsElement.get(targets.getFirst()).getRigidBody().getSpace().getWorkerThread();
                    java.util.concurrent.CompletableFuture.runAsync(() -> {}, worker)
                            .orTimeout(2, java.util.concurrent.TimeUnit.SECONDS).join();
                    for (int i = 0; i < speeds.length; i++) {
                        var player = pushers.get(i);
                        player.setPos(Math.min(finishX, player.getX() + speeds[i]), player.getY(), player.getZ());
                        var velocity = EntityPhysicsElement.get(targets.get(i)).getRigidBody().getLinearVelocity(new Vector3f());
                        peak[i] = Math.max(peak[i], velocity.x);
                    }
                })
                .thenIdle(180)
                .thenExecute(() -> {
                    double[] travel = new double[speeds.length];
                    double[] drift = new double[types.size()];
                    for (int i = 0; i < speeds.length; i++) {
                        travel[i] = targets.get(i).getX() - startingX[i];
                        helper.assertValueEqual(targets.get(i).getItem().getCount(), i + 1, "Player contact count");
                    }
                    for (int i = 0; i < types.size(); i++) {
                        drift[i] = supported.get(i).position().distanceTo(settled.get(i));
                    }
                    dev.lazurite.dropz.Dropz.LOGGER.info("Entity calibration (sneak, walk, sprint, Speed I sprint, Speed V sprint, faster movement): "
                                    + "incoming m/s {}, body peak m/s {}, travel blocks {}; support drift over 225 ticks {}",
                            java.util.Arrays.toString(java.util.Arrays.stream(speeds).map(speed -> speed * 20).toArray()),
                            java.util.Arrays.toString(peak), java.util.Arrays.toString(travel), java.util.Arrays.toString(drift));
                    helper.assertTrue(peak[0] > 0.5 && peak[1] > peak[0] * 1.5 && peak[2] > peak[1] * 1.025,
                            "Natural movement speeds should produce ordered kicks: " + java.util.Arrays.toString(peak));
                    helper.assertTrue(peak[3] > peak[2] * 1.06 && peak[4] > peak[3] * 1.30 && peak[5] > peak[4] * 1.15,
                            "Faster paces should keep transferring more momentum: " + java.util.Arrays.toString(peak));
                    helper.assertTrue(java.util.Arrays.stream(drift).allMatch(value -> value < 0.04),
                            "Stationary surfaces should not make sleeping items drift");
                    platforms.forEach(net.minecraft.world.entity.Entity::discard);
                })
                .thenWaitUntil(() -> {
                    for (int i = 0; i < supported.size(); i++) {
                        helper.assertTrue(supported.get(i).getY() < settled.get(i).y - 0.25,
                                "Item failed to fall after removing " + types.get(i));
                    }
                })
                .thenExecute(() -> {
                    targets.forEach(ItemEntity::discard);
                    supported.forEach(ItemEntity::discard);
                    for (var player : pushers) {
                        world.removePlayerImmediately(player, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
                        NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(player));
                    }
                    tickets.forEach(chunk -> world.setChunkForced(chunk.x, chunk.z, false));
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "piston_contacts", timeoutTicks = 1000)
    public static void liftsAndLaunchesDropsWithMovingPistonShapes(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = new BlockPos(-536, 118, -352);
        var directions = java.util.List.of(net.minecraft.core.Direction.UP, net.minecraft.core.Direction.EAST,
                net.minecraft.core.Direction.UP, net.minecraft.core.Direction.EAST);
        var movingBlocks = java.util.List.of(Blocks.STONE, Blocks.STONE, Blocks.SLIME_BLOCK, Blocks.SLIME_BLOCK);
        var tickets = new java.util.ArrayList<ChunkPos>();
        var pistons = new java.util.ArrayList<BlockPos>();
        var drops = new java.util.ArrayList<ItemEntity>();
        var tag = "dropz_moving_piston";
        for (int i = 0; i < directions.size(); i++) {
            var piston = origin.south(i * 5);
            var direction = directions.get(i);
            for (int x = -3; x <= 12; x++) {
                for (int z = -2; z <= 2; z++) {
                    var ground = piston.offset(x, -1, z);
                    var chunk = new ChunkPos(ground);
                    if (level.setChunkForced(chunk.x, chunk.z, true)) {
                        tickets.add(chunk);
                    }
                    level.setBlockAndUpdate(ground, Blocks.WHITE_GLAZED_TERRACOTTA.defaultBlockState());
                    for (int y = 1; y <= 4; y++) {
                        level.setBlockAndUpdate(ground.above(y), Blocks.AIR.defaultBlockState());
                    }
                }
            }
            pistons.add(piston);
        }
        var initial = new java.util.ArrayList<net.minecraft.world.phys.Vec3>();
        var travel = new double[directions.size() + 1];
        var peak = new float[travel.length];
        helper.startSequence()
                .thenExecuteFor(16, () -> level.getEntitiesOfClass(ItemEntity.class, new AABB(origin).inflate(31),
                                item -> item.getTags().contains(tag))
                        .forEach(ItemEntity::discard))
                .thenExecute(() -> {
                    for (int i = 0; i < pistons.size(); i++) {
                        var piston = pistons.get(i);
                        var direction = directions.get(i);
                        var pistonBlock = i % 2 == 0 ? Blocks.PISTON : Blocks.STICKY_PISTON;
                        level.setBlockAndUpdate(piston, pistonBlock.defaultBlockState()
                                .setValue(net.minecraft.world.level.block.piston.PistonBaseBlock.FACING, direction));
                        level.setBlockAndUpdate(piston.relative(direction), movingBlocks.get(i).defaultBlockState());
                        // Initially park the vertical slime probe beside the mechanism.
                        // Its highly elastic static collider would bounce a drop placed on it.
                        var start = i == 2 ? piston.east(3) : piston.relative(direction, 2);
                        var item = spawnAt(helper, start, new ItemStack(Items.WHITE_WOOL, i + 1),
                                direction == net.minecraft.core.Direction.UP ? 0.126 : 0.16);
                        item.setNeverPickUp();
                        item.addTag(tag);
                        drops.add(item);
                    }
                    var extra = new ItemEntity(level, origin.getX() + 0.22, origin.getY() + 2.05, origin.getZ() + 0.24,
                            new ItemStack(Items.EMERALD, 3), 0, 0, 0);
                    extra.setNeverPickUp();
                    extra.addTag(tag);
                    helper.assertTrue(level.addFreshEntity(extra), "Could not spawn the second item on a piston");
                    drops.add(extra);
                })
                .thenWaitUntil(() -> {
                    for (var item : drops) {
                        var body = EntityPhysicsElement.get(item).getRigidBody();
                        helper.assertTrue(body.isInWorld() && !body.isActive(), "Piston item must begin asleep");
                    }
                })
                .thenExecute(() -> {
                    var oldProbe = drops.get(2);
                    var slimeDrop = spawnAt(helper, pistons.get(2).above(2), oldProbe.getItem().copy(), 0.31);
                    slimeDrop.setNeverPickUp();
                    slimeDrop.addTag(tag);
                    drops.set(2, slimeDrop);
                    oldProbe.discard();
                    drops.forEach(item -> initial.add(item.position()));
                    for (int i = 0; i < pistons.size(); i++) {
                        helper.assertTrue(level.getBlockState(pistons.get(i).relative(directions.get(i))).is(movingBlocks.get(i)),
                                "Piston fixture must contain its payload before extension");
                        level.setBlockAndUpdate(pistons.get(i).relative(directions.get(i).getOpposite()),
                                Blocks.REDSTONE_BLOCK.defaultBlockState());
                    }
                })
                .thenExecuteFor(28, () -> {
                    MaterialGameTests.awaitPhysics(EntityPhysicsElement.get(drops.getFirst()).getRigidBody());
                    for (int i = 0; i < drops.size(); i++) {
                        var item = drops.get(i);
                        var velocity = EntityPhysicsElement.get(item).getRigidBody().getLinearVelocity(new Vector3f());
                        boolean vertical = i % 2 == 0;
                        travel[i] = Math.max(travel[i], vertical ? item.getY() - initial.get(i).y : item.getX() - initial.get(i).x);
                        peak[i] = Math.max(peak[i], vertical ? velocity.y : velocity.x);
                    }
                })
                .thenExecute(() -> {
                    dev.lazurite.dropz.Dropz.LOGGER.info("DROPZ PISTONS (up normal, across sticky, up slime, across slime, second up item): "
                                    + "peak m/s {}, movement blocks {}", java.util.Arrays.toString(peak), java.util.Arrays.toString(travel));
                    helper.assertTrue(travel[0] > 0.8 && travel[0] < 1.8 && travel[1] > 0.4 && travel[1] < 2.1 && travel[4] > 0.65,
                            "Normal pistons should lift or push drops with the moving face");
                    helper.assertTrue(peak[2] > peak[0] + 2 && peak[3] > peak[1] + 2 && travel[2] > travel[0] + 0.45,
                            "Slime should launch drops with extra directional momentum");
                    for (int i = 0; i < pistons.size(); i++) {
                        level.removeBlock(pistons.get(i).relative(directions.get(i).getOpposite()), false);
                    }
                })
                .thenIdle(12)
                .thenExecute(() -> {
                    helper.assertTrue(level.getBlockState(pistons.get(1).east()).is(Blocks.STONE)
                                    && level.getBlockState(pistons.get(3).east()).is(Blocks.SLIME_BLOCK),
                            "Sticky pistons must retract their moved blocks");
                    for (int i = 0; i < drops.size(); i++) {
                        var item = drops.get(i);
                        helper.assertTrue(item.isAlive(), "Piston removed a drop");
                        helper.assertValueEqual(item.getItem().getCount(), i == 4 ? 3 : i + 1, "Piston conserved the dropped stack");
                        item.discard();
                    }
                    for (int i = 0; i < pistons.size(); i++) {
                        var pos = pistons.get(i);
                        level.removeBlock(pos, false);
                        level.removeBlock(pos.relative(directions.get(i)), false);
                        level.removeBlock(pos.relative(directions.get(i), 2), false);
                    }
                    tickets.forEach(chunk -> level.setChunkForced(chunk.x, chunk.z, false));
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 1100)
    public static void followsMovingEntitySurfacesAndFallsWhenSupportEnds(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = new BlockPos(478, 121, 448);
        var types = java.util.List.of(net.minecraft.world.entity.EntityType.PIG, net.minecraft.world.entity.EntityType.GHAST,
                net.minecraft.world.entity.EntityType.BOAT, net.minecraft.world.entity.EntityType.MINECART);
        var supports = new java.util.ArrayList<net.minecraft.world.entity.Entity>();
        var items = new java.util.ArrayList<ItemEntity>();
        var tickets = new java.util.ArrayList<ChunkPos>();
        var tag = "dropz_moving_support";
        for (int i = 0; i < types.size(); i++) {
            var start = origin.south(i * 6);
            for (int x = -2; x <= 7; x++) {
                for (int z = -2; z <= 3; z++) {
                    var pos = start.offset(x, 0, z);
                    var chunk = new ChunkPos(pos);
                    if (level.setChunkForced(chunk.x, chunk.z, true)) {
                        tickets.add(chunk);
                    }
                    level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
                }
            }
            var entity = types.get(i).create(level);
            entity.setNoGravity(true);
            if (entity instanceof net.minecraft.world.entity.Mob mob) {
                mob.setNoAi(true);
                mob.setPersistenceRequired();
            }
            entity.setPos(start.getX() + 0.5, start.getY() + 1, start.getZ() + 0.5);
            entity.addTag(tag);
            helper.assertTrue(level.addFreshEntity(entity), "Could not spawn moving support");
            supports.add(entity);
            var item = new ItemEntity(level, entity.getX(), entity.getBoundingBox().maxY + 0.6, entity.getZ(),
                    new ItemStack(Items.OAK_PLANKS, i + 1), 0, 0, 0);
            item.setNeverPickUp();
            item.addTag(tag);
            helper.assertTrue(level.addFreshEntity(item), "Could not spawn the moving support drop");
            items.add(item);
        }
        var touched = new double[items.size()];
        var starts = new double[items.size()];
        var carriedDistances = new double[items.size()];
        var ticks = new AtomicInteger();
        helper.startSequence()
                .thenExecuteFor(24, () -> level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new AABB(origin).inflate(25),
                                entity -> entity.getTags().contains(tag) && !supports.contains(entity) && !items.contains(entity))
                        .forEach(net.minecraft.world.entity.Entity::discard))
                .thenWaitUntil(() -> {
                    for (int i = 0; i < items.size(); i++) {
                        var item = items.get(i);
                        double top = supports.get(i).getBoundingBox().maxY;
                        helper.assertTrue(!EntityPhysicsElement.get(item).getRigidBody().isActive() && item.getY() >= top - 0.025,
                                "Item should settle on " + types.get(i));
                        starts[i] = item.getX();
                        touched[i] = top;
                    }
                })
                .thenExecuteFor(36, () -> {
                    int tick = ticks.getAndIncrement();
                    double step = Math.min(0.06, 0.012 * (tick + 1));
                    for (var entity : supports) {
                        entity.setPos(entity.getX() + step, entity.getY(), entity.getZ() + (tick >= 22 ? 0.026 : 0));
                    }
                })
                .thenIdle(14)
                .thenExecute(() -> {
                    for (int i = 0; i < items.size(); i++) {
                        var item = items.get(i);
                        carriedDistances[i] = item.getX() - starts[i];
                        var support = supports.get(i).getBoundingBox();
                        var drop = item.getBoundingBox();
                        boolean overSupport = drop.maxX > support.minX && drop.minX < support.maxX
                                && drop.maxZ > support.minZ && drop.minZ < support.maxZ;
                        helper.assertTrue(carriedDistances[i] > 1.45 && item.getY() > touched[i] - 0.1 && overSupport,
                                types.get(i) + " did not carry its item through moving, turning, then stopping: " + item.position());
                    }
                    dev.lazurite.dropz.Dropz.LOGGER.info("DROPZ MOVING SUPPORT (pig, ghast, boat, minecart): {} blocks",
                            java.util.Arrays.toString(carriedDistances));
                    supports.forEach(net.minecraft.world.entity.Entity::discard);
                })
                .thenWaitUntil(() -> {
                    for (int i = 0; i < items.size(); i++) {
                        helper.assertTrue(items.get(i).getY() < touched[i] - 0.24, "Item stayed attached after removing " + types.get(i));
                    }
                })
                .thenExecute(() -> {
                    items.forEach(ItemEntity::discard);
                    tickets.forEach(chunk -> level.setChunkForced(chunk.x, chunk.z, false));
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 1600)
    public static void boundsProxyCountWithManyDropsAndMobs(GameTestHelper helper) {
        var world = helper.getLevel();
        var floor = new BlockPos(180, 101, 183);
        var chunk = new ChunkPos(floor);
        boolean ticket = world.setChunkForced(chunk.x, chunk.z, true);
        // Keep the entire fixture in one ticking chunk. The four far mobs are
        // loaded above it but must never get proxies.
        var drops = new java.util.ArrayList<ItemEntity>();
        var mobs = new java.util.ArrayList<net.minecraft.world.entity.Mob>();
        var tag = "dropz_many_drop_fixture";
        world.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new AABB(floor).inflate(20),
                entity -> entity.getTags().contains(tag)).forEach(net.minecraft.world.entity.Entity::discard);
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 12; z++) {
                var pos = floor.offset(x, 0, z - 6);
                world.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
                var stack = new ItemStack(Items.CLAY_BALL);
                stack.set(DataComponents.CUSTOM_NAME, Component.literal(x + "," + z));
                var item = spawnAt(helper, pos.above(), stack, 0.23);
                item.addTag(tag);
                drops.add(item);
            }
        }
        for (int index = 0; index < 12; index++) {
            var mob = net.minecraft.world.entity.EntityType.PIG.create(world);
            mob.setNoGravity(true);
            mob.setNoAi(true);
            mob.addTag(tag);
            mob.setPos(floor.getX() + 0.5 + (index % 4) * 2, floor.getY() + (index < 8 ? 1 : 13),
                    floor.getZ() + (index % 8 >= 4 ? 4.5 : -3.5));
            helper.assertTrue(world.addFreshEntity(mob), "Could not spawn a benchmark mob");
            mobs.add(mob);
        }
        var space = EntityPhysicsElement.get(drops.getFirst()).getRigidBody().getSpace();
        helper.startSequence().thenWaitUntil(() -> {
            long simulated = drops.stream().filter(item -> EntityPhysicsElement.get(item).getRigidBody().isInWorld()).count();
            helper.assertValueEqual(simulated, 96L, "Bulk item count");
            long proxies = space.getRigidBodyList().stream()
                    .filter(body -> body.getCollisionGroup() == com.jme3.bullet.collision.PhysicsCollisionObject.COLLISION_GROUP_16)
                    .filter(body -> {
                        var at = body.getPhysicsLocation(new Vector3f());
                        return Math.abs(at.x - floor.getX()) < 10 && Math.abs(at.z - floor.getZ()) < 10;
                    }).count();
            helper.assertValueEqual(proxies, 8L, "One proxy per nearby mob and zero for distant mobs");
        }).thenExecute(() -> {
            dev.lazurite.dropz.Dropz.LOGGER.info("DROPZ PROXY LOAD: 96 drops, 12 loaded mobs, 8 nearby kinematic proxies");
            drops.forEach(ItemEntity::discard);
            mobs.forEach(net.minecraft.world.entity.Entity::discard);
            if (ticket) {
                world.setChunkForced(chunk.x, chunk.z, false);
            }
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 1400)
    public static void interceptsSupportedProjectilesAndLetsTridentsThrough(GameTestHelper helper) {
        var world = helper.getLevel();
        var floor = new BlockPos(205, 111, -237);
        var chunk = new ChunkPos(floor);
        boolean ticket = world.setChunkForced(chunk.x, chunk.z, true);
        var kinds = java.util.List.of(net.minecraft.world.entity.EntityType.ARROW, net.minecraft.world.entity.EntityType.SPECTRAL_ARROW,
                net.minecraft.world.entity.EntityType.TRIDENT, net.minecraft.world.entity.EntityType.SNOWBALL, net.minecraft.world.entity.EntityType.EGG);
        for (int z = 0; z <= 10; z++) {
            for (int x = 0; x <= 7; x++) {
                world.setBlockAndUpdate(floor.offset(x, 0, z), Blocks.STONE.defaultBlockState());
            }
            world.setBlockAndUpdate(floor.offset(6, 1, z), Blocks.STONE.defaultBlockState());
        }
        var tag = "dropz_projectile_fixture";
        world.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new AABB(floor).inflate(11),
                entity -> entity.getTags().contains(tag)).forEach(net.minecraft.world.entity.Entity::discard);
        var items = new java.util.ArrayList<ItemEntity>();
        for (int index = 0; index <= kinds.size(); index++) {
            var item = spawnAt(helper, floor.offset(3, 1, index * 2), new ItemStack(Items.DIAMOND, index + 1), 0.15);
            item.addTag(tag);
            items.add(item);
        }
        world.setBlockAndUpdate(floor.offset(2, 1, 10), Blocks.GLASS.defaultBlockState());
        var control = items.getLast();
        var projectiles = new java.util.ArrayList<net.minecraft.world.entity.projectile.Projectile>();
        helper.startSequence()
                .thenExecuteFor(20, () -> world.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new AABB(floor).inflate(13),
                                entity -> entity.getTags().contains(tag) && !items.contains(entity))
                        .forEach(net.minecraft.world.entity.Entity::discard))
                .thenWaitUntil(() -> {
                    for (var item : items) {
                        var body = EntityPhysicsElement.get(item).getRigidBody();
                        helper.assertTrue(body.isInWorld() && !body.isActive(), "Target must be asleep when struck");
                    }
                })
                .thenExecute(() -> {
                    for (int index = 0; index < items.size(); index++) {
                        var item = items.get(index);
                        var type = index == kinds.size() ? net.minecraft.world.entity.EntityType.SNOWBALL : kinds.get(index);
                        var shot = type.create(world);
                        var at = EntityPhysicsElement.get(item).getRigidBody().getPhysicsLocation(new Vector3f());
                        shot.setPos(floor.getX() + 0.8, at.y, at.z);
                        // Cross both the item and the wall in one vanilla tick.
                        shot.setDeltaMovement(6, 0, 0);
                        shot.addTag(tag);
                        helper.assertTrue(world.addFreshEntity(shot), "Could not launch " + type);
                        projectiles.add(shot);
                    }
                })
                .thenWaitUntil(() -> {
                    for (int index = 0; index < kinds.size(); index++) {
                        var item = items.get(index);
                        var body = EntityPhysicsElement.get(item).getRigidBody();
                        helper.assertTrue(item.getX() > floor.getX() + 3.56 || body.getLinearVelocity(new Vector3f()).x > 0.5,
                                kinds.get(index) + " missed its physical target: " + item.position());
                        helper.assertValueEqual(item.getItem().getCount(), index + 1, "Projectile impact conserved the item stack");
                    }
                    helper.assertTrue(Math.abs(control.getX() - (floor.getX() + 3.5)) < 0.04,
                            "A projectile displaced a stack through glass");
                    helper.assertTrue(projectiles.get(3).isRemoved() && projectiles.get(4).isRemoved(),
                            "Thrown items must still break on their normal block collision");
                    for (int index = 0; index < 2; index++) {
                        var attachments = dev.lazurite.dropz.physics.EmbeddedArrows.get(items.get(index));
                        helper.assertTrue(projectiles.get(index).isRemoved() && attachments != null && attachments.size() == 1,
                                "Arrow did not embed exactly once");
                    }
                    var trident = projectiles.get(2);
                    helper.assertTrue(!trident.isRemoved() && trident.getX() > floor.getX() + 5.55,
                            "Trident did not reach its normal block collision");
                })
                .thenExecute(() -> {
                    projectiles.forEach(net.minecraft.world.entity.Entity::discard);
                    items.forEach(ItemEntity::discard);
                    if (ticket) {
                        world.setChunkForced(chunk.x, chunk.z, false);
                    }
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 1400)
    public static void measuresRepresentativeProjectileMomentum(GameTestHelper helper) {
        var world = helper.getLevel();
        var floor = new BlockPos(-251, 112, 222);
        var tickets = new java.util.ArrayList<ChunkPos>();
        for (int x = -2; x <= 82; x++) {
            for (int z = 0; z <= 11; z++) {
                var pos = floor.offset(x, 0, z);
                var chunk = new ChunkPos(pos);
                if (world.setChunkForced(chunk.x, chunk.z, true)) {
                    tickets.add(chunk);
                }
                world.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
                world.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
            }
        }
        var types = java.util.List.of(net.minecraft.world.entity.EntityType.ARROW, net.minecraft.world.entity.EntityType.ARROW,
                net.minecraft.world.entity.EntityType.TRIDENT, net.minecraft.world.entity.EntityType.SNOWBALL,
                net.minecraft.world.entity.EntityType.EGG, net.minecraft.world.entity.EntityType.ARROW);
        double[] launch = {3, 1.5, 2.5, 1.5, 1.5, 4.2};
        var items = new java.util.ArrayList<ItemEntity>();
        var shots = new java.util.ArrayList<net.minecraft.world.entity.projectile.Projectile>();
        var tag = "dropz_projectile_calibration";
        world.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new AABB(floor).inflate(30),
                entity -> entity.getTags().contains(tag)).forEach(net.minecraft.world.entity.Entity::discard);
        var calibrationLane = new AABB(floor).expandTowards(82, 8, 11).inflate(2);
        Runnable clearCalibrationLane = () -> {
            world.getEntitiesOfClass(ItemEntity.class, calibrationLane, item -> !items.contains(item)).forEach(ItemEntity::discard);
            world.getEntitiesOfClass(net.minecraft.world.entity.animal.Chicken.class, calibrationLane)
                    .forEach(net.minecraft.world.entity.Entity::discard);
        };
        clearCalibrationLane.run();
        for (int i = 0; i < launch.length; i++) {
            var item = spawnAt(helper, floor.offset(1, 1, i * 2), new ItemStack(Items.SMOOTH_STONE, i + 1), 0.25);
            item.addTag(tag);
            items.add(item);
        }
        double[] initial = new double[launch.length];
        float[] peak = new float[launch.length];
        float[] firstImpact = new float[launch.length];
        helper.startSequence()
                .thenExecuteFor(6, clearCalibrationLane)
                .thenWaitUntil(() -> {
                    for (var item : items) {
                        helper.assertTrue(!EntityPhysicsElement.get(item).getRigidBody().isActive(), "Wool must settle before impact");
                    }
                })
                .thenExecute(() -> {
                    for (int i = 0; i < launch.length; i++) {
                        var item = items.get(i);
                        var location = EntityPhysicsElement.get(item).getRigidBody().getPhysicsLocation(new Vector3f());
                        initial[i] = item.getX();
                        var shot = types.get(i).create(world);
                        shot.setPos(location.x - 1.05, location.y, location.z);
                        shot.setDeltaMovement(launch[i], 0, 0);
                        // Keep chicks from changing the distance recorded for the momentum control.
                        if (shot instanceof net.minecraft.world.entity.projectile.ThrownEgg) shot.getRandom().setSeed(42L);
                        shot.addTag(tag);
                        helper.assertTrue(world.addFreshEntity(shot), "Could not spawn calibration projectile");
                        shots.add(shot);
                    }
                })
                .thenExecuteFor(120, () -> {
                    clearCalibrationLane.run();
                    for (int i = 0; i < launch.length; i++) {
                        float speed = EntityPhysicsElement.get(items.get(i)).getRigidBody().getLinearVelocity(new Vector3f()).x;
                        if (firstImpact[i] == 0 && speed > 0.25f) {
                            firstImpact[i] = speed;
                        }
                        peak[i] = Math.max(peak[i], speed);
                    }
                })
                .thenExecute(() -> {
                    var distance = new double[launch.length];
                    for (int i = 0; i < launch.length; i++) {
                        distance[i] = items.get(i).getX() - initial[i];
                        helper.assertValueEqual(items.get(i).getItem().getCount(), i + 1, "Impact must conserve the target stack");
                    }
                    org.slf4j.LoggerFactory.getLogger("DropzGameTests").info(
                            "Projectile calibration (full arrow, half speed arrow, trident, snowball, egg, faster arrow): incoming m/s {}, first observed Normal probe velocity m/s {}, peak m/s {}, travel blocks {}",
                            java.util.Arrays.toString(java.util.Arrays.stream(launch).map(speed -> speed * 20).toArray()),
                            java.util.Arrays.toString(firstImpact), java.util.Arrays.toString(peak), java.util.Arrays.toString(distance));
                    helper.assertTrue(peak[0] > 22 && peak[0] < 26 && distance[0] > 20, "Full arrow carried wool " + distance[0] + " blocks");
                    helper.assertTrue(distance[3] > 2.7 && distance[3] < 4.8 && distance[4] > 2.7 && distance[4] < 4.8
                            && Math.abs(peak[3] - peak[4]) < 0.25,
                            "Snowballs and eggs should transfer equivalent momentum and move wool about 3 to 4 blocks");
                    helper.assertTrue(peak[0] > peak[1] * 1.65 && peak[0] > peak[3] * 1.65
                            && peak[2] > peak[0] * 1.06 && peak[5] > peak[0] * 1.2,
                            "Impacts should reflect projectile speed and effective mass");
                    helper.assertTrue(distance[0] > distance[1] * 2 && distance[1] > distance[3]
                            && distance[5] > distance[1] * 2, "Fast shots should produce substantially greater travel than a partial shot");
                })
                .thenExecute(() -> {
                    items.forEach(ItemEntity::discard);
                    shots.forEach(net.minecraft.world.entity.Entity::discard);
                    tickets.forEach(chunk -> world.setChunkForced(chunk.x, chunk.z, false));
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void windChargesKeepOnlyTheirExplosionInteraction(GameTestHelper helper) {
        var world = helper.getLevel();
        var floor = new BlockPos(228, 112, 210);
        var chunk = new ChunkPos(floor);
        boolean ticket = world.setChunkForced(chunk.x, chunk.z, true);
        for (int x = 0; x <= 8; x++) {
            world.setBlockAndUpdate(floor.east(x), Blocks.STONE.defaultBlockState());
        }
        world.setBlockAndUpdate(floor.offset(8, 1, 0), Blocks.STONE.defaultBlockState());
        var transit = spawnAt(helper, floor.offset(2, 1, 0), new ItemStack(Items.DIAMOND, 2), 0.15);
        var blast = spawnAt(helper, floor.offset(6, 1, 0), new ItemStack(Items.EMERALD, 3), 0.15);
        var charge = net.minecraft.world.entity.EntityType.WIND_CHARGE.create(world);
        helper.startSequence()
                .thenWaitUntil(() -> {
                    for (var item : java.util.List.of(transit, blast)) {
                        var body = EntityPhysicsElement.get(item).getRigidBody();
                        helper.assertTrue(body.isInWorld() && !body.isActive(), "Wind charge target must settle");
                    }
                })
                .thenExecute(() -> {
                    charge.setPos(floor.getX() + 0.5, transit.getY() + 0.02, transit.getZ());
                    charge.setDeltaMovement(1.8, 0, 0);
                    helper.assertTrue(world.addFreshEntity(charge), "Could not spawn the wind charge");
                })
                .thenWaitUntil(() -> {
                    helper.assertTrue(charge.isRemoved(), "Wind charge did not reach the wall");
                    helper.assertTrue(Math.abs(blast.getX() - (floor.getX() + 6.5)) > 0.13,
                            "Wind charge explosion did not move the nearby item");
                    helper.assertTrue(Math.abs(transit.getX() - (floor.getX() + 2.5)) < 0.045,
                            "Wind charge applied a duplicate direct impulse on its way to the wall");
                    helper.assertValueEqual(blast.getItem().getCount(), 3, "Explosion conserved the stack");
                })
                .thenExecute(() -> {
                    transit.discard();
                    blast.discard();
                    if (ticket) {
                        world.setChunkForced(chunk.x, chunk.z, false);
                    }
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 1300)
    public static void auditsCreativeDropThrottlingAndDropLifecycle(GameTestHelper helper) {
        var world = helper.getLevel();
        var floor = new BlockPos(-187, 112, 181);
        var chunk = new ChunkPos(floor);
        boolean ticket = world.setChunkForced(chunk.x, chunk.z, true);
        for (int x = -7; x <= 7; x++) {
            for (int z = -7; z <= 7; z++) {
                world.setBlockAndUpdate(floor.offset(x, 0, z), Blocks.STONE.defaultBlockState());
            }
        }
        var dropping = new java.util.ArrayList<ItemEntity>();
        var tag = "dropz_creative_audit";
        world.getEntitiesOfClass(ItemEntity.class, new AABB(floor).inflate(10),
                item -> item.getTags().contains(tag)).forEach(ItemEntity::discard);
        var player = new net.neoforged.neoforge.common.util.FakePlayer(world,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DropzCreativeAudit"));
        player.setPos(floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 0.5);
        player.gameMode.changeGameModeForPlayer(net.minecraft.world.level.GameType.CREATIVE);
        player.getInventory().selected = 0;
        var handler = new net.minecraft.server.network.ServerGamePacketListenerImpl(world.getServer(),
                new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND), player,
                net.minecraft.server.network.CommonListenerCookie.createInitial(player.getGameProfile(), false));
        Consumer<net.neoforged.neoforge.event.entity.item.ItemTossEvent> observer = event -> {
            if (event.getPlayer() == player) {
                var entity = event.getEntity();
                entity.addTag(tag);
                entity.setNeverPickUp();
                dropping.add(entity);
            }
        };
        NeoForge.EVENT_BUS.addListener(observer);

        // The Creative selection tab writes slot -1. Its inventory tab adds a
        // positive slot write to the same negative-slot drop packet.
        for (int i = 0; i < 20; i++) {
            int damage = i;
            var gear = new ItemStack(i % 2 == 0 ? Items.NETHERITE_SWORD : Items.TRIDENT);
            gear.setDamageValue(damage);
            handler.handleSetCreativeModeSlot(new net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket(-1, gear));
        }
        helper.assertValueEqual(dropping.size(), 10, "Vanilla Creative negative-slot burst acceptance");
        handler.handleSetCreativeModeSlot(new net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket(36, new ItemStack(Items.CLAY_BALL, 21)));
        handler.handleSetCreativeModeSlot(new net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket(-1, new ItemStack(Items.CLAY_BALL)));
        handler.handleSetCreativeModeSlot(new net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket(36, new ItemStack(Items.CLAY_BALL, 20)));
        helper.assertValueEqual(dropping.size(), 10, "Creative inventory uses the same drop throttle");
        helper.assertValueEqual(player.getMainHandItem().getCount(), 20, "Creative slot edits are an independent vanilla operation");

        var single = new net.minecraft.network.protocol.game.ServerboundPlayerActionPacket(
                net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.DROP_ITEM, BlockPos.ZERO, net.minecraft.core.Direction.DOWN);
        var stack = new net.minecraft.network.protocol.game.ServerboundPlayerActionPacket(
                net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.DROP_ALL_ITEMS, BlockPos.ZERO, net.minecraft.core.Direction.DOWN);
        for (int i = 0; i < 3; i++) {
            handler.handlePlayerAction(single);
        }
        handler.handlePlayerAction(stack);
        helper.assertValueEqual(dropping.size(), 14, "Creative hotbar singles and stack bypass the inventory packet throttle");
        player.gameMode.changeGameModeForPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        player.getInventory().setItem(0, new ItemStack(Items.SNOWBALL, 16));
        handler.handleSetCreativeModeSlot(new net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket(-1, new ItemStack(Items.CLAY_BALL)));
        helper.assertValueEqual(dropping.size(), 14, "Survival rejects a Creative inventory packet");
        for (int i = 0; i < 12; i++) {
            handler.handlePlayerAction(single);
        }
        handler.handlePlayerAction(stack);
        helper.assertValueEqual(dropping.size(), 27, "Survival hotbar drops were all accepted");
        helper.assertTrue(player.getMainHandItem().isEmpty(), "Survival stack drop emptied the selected slot");
        player.getInventory().setItem(0, new ItemStack(Items.SNOWBALL, 16));
        for (int i = 0; i <= 12; i++) {
            int remaining = i == 12 ? 0 : 15 - i;
            var changed = new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<ItemStack>();
            changed.put(36, remaining == 0 ? ItemStack.EMPTY : new ItemStack(Items.SNOWBALL, remaining));
            var menu = player.inventoryMenu;
            handler.handleContainerClick(new net.minecraft.network.protocol.game.ServerboundContainerClickPacket(
                    menu.containerId, menu.getStateId(), 36, i == 12 ? 1 : 0, net.minecraft.world.inventory.ClickType.THROW,
                    ItemStack.EMPTY, changed));
        }
        NeoForge.EVENT_BUS.unregister(observer);
        helper.assertValueEqual(dropping.size(), 40, "Survival inventory singles and stack were all accepted");
        helper.assertTrue(player.getMainHandItem().isEmpty(), "Survival inventory stack drop emptied its slot");

        helper.startSequence().thenWaitUntil(() -> {
            int physical = 0;
            int total = 0;
            for (var item : dropping) {
                if (!item.isRemoved()) {
                    if (EntityPhysicsElement.get(item).getRigidBody().isInWorld()) {
                        physical++;
                    }
                    total += item.getItem().getCount();
                } else {
                    helper.assertTrue(item.getRemovalReason() == net.minecraft.world.entity.Entity.RemovalReason.DISCARDED,
                            "Unexpected removal reason " + item.getRemovalReason());
                }
            }
            helper.assertTrue(physical >= 10, "Unstackable equipment bodies must join");
            helper.assertValueEqual(total, 62, "Accepted Creative and Survival stack counts are conserved");
        }).thenIdle(110).thenExecute(() -> {
            int equipment = 0;
            for (var item : dropping.subList(0, 10)) {
                helper.assertTrue(item.isAlive() && world.getEntity(item.getUUID()) == item
                                && EntityPhysicsElement.get(item).getRigidBody().isInWorld(),
                        "Accepted equipment disappeared: " + item.getRemovalReason());
                equipment++;
            }
            dev.lazurite.dropz.Dropz.LOGGER.info(
                    "DROPZ CREATIVE AUDIT: selection 20 requested / 10 accepted, saturated inventory 1 / 0, Creative hotbar 4 / 4, Survival hotbar and inventory each 13 / 13, equipment {} / 10 retained",
                    equipment);
            dropping.forEach(ItemEntity::discard);
            if (ticket) {
                world.setChunkForced(chunk.x, chunk.z, false);
            }
        }).thenWaitUntil(() -> {
            for (var item : dropping) {
                helper.assertTrue(!EntityPhysicsElement.get(item).getRigidBody().isInWorld(), "Removal leaked a rigid body");
            }
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 500)
    public static void distinguishesCreativePickupFromDisappearingEquipment(GameTestHelper helper) {
        var world = helper.getLevel();
        var floor = new BlockPos(-198, 116, 169);
        boolean ticket = world.setChunkForced(floor.getX() >> 4, floor.getZ() >> 4, true);
        for (int x = -2; x <= 2; x++) {
            for (int z = -5; z <= 5; z++) {
                world.setBlockAndUpdate(floor.offset(x, 0, z), Blocks.STONE.defaultBlockState());
            }
        }
        var marker = "dropz_creative_pickup_control";
        world.getEntitiesOfClass(ItemEntity.class, new AABB(floor).inflate(7), item -> item.getTags().contains(marker))
                .forEach(ItemEntity::discard);
        var player = new net.neoforged.neoforge.common.util.FakePlayer(world,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DropzCreativePickup"));
        player.setPos(floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 0.5);
        player.gameMode.changeGameModeForPlayer(net.minecraft.world.level.GameType.CREATIVE);
        var handler = new net.minecraft.server.network.ServerGamePacketListenerImpl(world.getServer(),
                new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND), player,
                net.minecraft.server.network.CommonListenerCookie.createInitial(player.getGameProfile(), false));
        var thrown = new AtomicReference<ItemEntity>();
        var stack = new ItemStack(Items.NETHERITE_SWORD);
        stack.setDamageValue(47);
        Consumer<net.neoforged.neoforge.event.entity.item.ItemTossEvent> observer = event -> {
            if (event.getPlayer() == player) {
                var item = event.getEntity();
                item.addTag(marker);
                thrown.set(item);
            }
        };
        NeoForge.EVENT_BUS.addListener(observer);
        try {
            handler.handleSetCreativeModeSlot(new net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket(-1, stack));
        } finally {
            NeoForge.EVENT_BUS.unregister(observer);
        }
        var item = thrown.get();
        helper.assertTrue(item != null, "The Creative slot packet produced no authoritative sword");
        var body = EntityPhysicsElement.get(item).getRigidBody();
        helper.assertTrue(item.hasPickUpDelay(), "Creative toss must retain the vanilla pickup delay");
        item.playerTouch(player);
        helper.assertTrue(!item.isRemoved(), "Pickup must not remove equipment during the vanilla delay");
        helper.assertValueEqual(player.getInventory().countItem(Items.NETHERITE_SWORD), 0, "Player inventory before collection");

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(body.isInWorld() && !item.hasPickUpDelay(), "The pickup delay did not expire"))
                .thenExecute(() -> {
                    helper.assertTrue(item.isAlive() && world.getEntity(item.getId()) == item, "Sword vanished before pickup");
                    player.setPos(item.position());
                    item.playerTouch(player);
                    helper.assertTrue(item.getRemovalReason() == net.minecraft.world.entity.Entity.RemovalReason.DISCARDED,
                            "An accepted Creative pickup should remove the world entity");
                    helper.assertValueEqual(player.getInventory().countItem(Items.NETHERITE_SWORD), 1, "The accepted pickup conserved the sword");
                    helper.assertValueEqual(player.getInventory().getItem(0).getDamageValue(), 47, "Pickup preserved equipment components");
                })
                .thenWaitUntil(() -> helper.assertTrue(!body.isInWorld(), "Creative pickup left an orphaned physics body"))
                .thenExecute(() -> {
                    dev.lazurite.dropz.Dropz.LOGGER.info("DROPZ CREATIVE PICKUP CONTROL: one sword spawned, survived the delay, "
                            + "entered the inventory, and left no world entity or physics body");
                    if (ticket) {
                        world.setChunkForced(floor.getX() >> 4, floor.getZ() >> 4, false);
                    }
                })
                .thenSucceed();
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

