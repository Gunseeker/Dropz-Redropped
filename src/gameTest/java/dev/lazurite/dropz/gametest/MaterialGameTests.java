package dev.lazurite.dropz.gametest;

import com.jme3.math.Vector3f;
import dev.lazurite.dropz.Dropz;
import dev.lazurite.dropz.util.Config;
import dev.lazurite.rayon.api.EntityPhysicsElement;
import dev.lazurite.rayon.impl.bullet.collision.body.EntityRigidBody;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

@GameTestHolder("dropz_test")
@PrefixGameTestTemplate(false)
public final class MaterialGameTests {
    @GameTest(template = "empty", batch = "slippery_surfaces", timeoutTicks = 1000)
    public static void measuresSlipperySurfacesAndDroppedIce(GameTestHelper helper) {
        var origin = new BlockPos(210, 139, -429);
        var floors = List.of(Blocks.STONE, Blocks.ICE, Blocks.PACKED_ICE, Blocks.BLUE_ICE,
                Blocks.STONE, Blocks.STONE, Blocks.STONE);
        var types = List.of(Items.SMOOTH_STONE, Items.SMOOTH_STONE, Items.SMOOTH_STONE, Items.SMOOTH_STONE,
                Items.ICE, Items.PACKED_ICE, Items.BLUE_ICE);
        var area = new Fixture(helper, origin, "slide");
        var drops = new ArrayList<ItemEntity>();
        for (int i = 0; i < floors.size(); i++) {
            var lane = origin.south(i * 3);
            for (int x = -2; x <= 36; x++) {
                for (int z = -1; z <= 1; z++) {
                    area.floor(lane.offset(x, 0, z), floors.get(i));
                }
            }
            drops.add(area.drop(lane, types.get(i), 1.22));
        }
        var start = new double[drops.size()];
        helper.startSequence().thenExecuteFor(14, area::cleanOldDrops).thenWaitUntil(() -> {
            for (var item : drops) {
                helper.assertTrue(body(item).isInWorld() && !body(item).isActive(), "Slide probe must start at rest");
            }
        }).thenExecute(() -> {
            for (int i = 0; i < drops.size(); i++) {
                var item = drops.get(i);
                start[i] = item.getX();
                var body = body(item);
                body.getSpace().updateEntityBody(body, target -> {
                    target.setLinearVelocity(new Vector3f(5, 0, 0));
                    target.activate();
                });
            }
        }).thenExecuteFor(53, () -> awaitPhysics(body(drops.getFirst()))).thenExecute(() -> {
            var travel = new double[drops.size()];
            for (int i = 0; i < travel.length; i++) {
                travel[i] = drops.get(i).getX() - start[i];
            }
            Dropz.LOGGER.info("DROPZ SLIDE (stone, ice, packed, blue, dropped ice, dropped packed, dropped blue) after 53 ticks: {}",
                    Arrays.toString(travel));
            helper.assertTrue(travel[1] > 2 * travel[0] && Math.abs(travel[1] - travel[2]) < 0.9
                    && travel[3] > travel[1] + 0.25, "Placed variants must retain their relative slipperiness");
            helper.assertTrue(travel[4] > 1.7 * travel[0] && Math.abs(travel[4] - travel[5]) < 0.9
                    && Math.abs(travel[6] - travel[4]) < 0.9, "Dropped ice should slide farther on the same terrain");
            area.close();
        }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 1500)
    public static void measuresPassiveSlimeAndSpecialItemBounce(GameTestHelper helper) {
        var origin = new BlockPos(310, 143, -449);
        var area = new Fixture(helper, origin, "bounce");
        var types = List.of(Items.WHITE_WOOL, Items.WHITE_WOOL, Items.WHITE_WOOL,
                Items.SLIME_BALL, Items.SLIME_BLOCK, Items.SLIME_BLOCK);
        var drops = new ArrayList<ItemEntity>();
        for (int i = 0; i < types.size(); i++) {
            var pos = origin.south(i * 10);
            var floor = i == 1 || i == 2 || i == 5 ? Blocks.SLIME_BLOCK : Blocks.STONE;
            for (int x = -4; x <= 4; x++) {
                for (int z = -4; z <= 4; z++) {
                    area.floor(pos.offset(x, 0, z), floor);
                }
            }
            drops.add(area.drop(pos, types.get(i), i == 2 ? 1.19 : 5.5));
        }

        var starts = new boolean[drops.size()];
        var peaks = new ArrayList<List<Double>>();
        var peak = new double[drops.size()];
        var settle = new int[drops.size()];
        for (int i = 0; i < drops.size(); i++) {
            peaks.add(new ArrayList<>());
        }
        var tick = new AtomicInteger();
        helper.startSequence().thenExecuteFor(560, () -> {
            int elapsed = tick.getAndIncrement();
            if (elapsed < 14) {
                area.cleanOldDrops();
            }
            for (int i = 0; i < drops.size(); i++) {
                var item = drops.get(i);
                var body = body(item);
                if (!body.isInWorld()) {
                    continue;
                }
                float vertical = body.getLinearVelocity(new Vector3f()).y;
                double height = item.getY() - origin.getY() - 1;
                if (vertical > 0.12) {
                    starts[i] = true;
                    peak[i] = Math.max(peak[i], height);
                } else if (starts[i]) {
                    if (peak[i] > 0.21) {
                        peaks.get(i).add(peak[i]);
                    }
                    peak[i] = 0;
                    starts[i] = false;
                }
                if (!body.isActive() && settle[i] == 0) {
                    settle[i] = elapsed;
                }
            }
        }).thenExecute(() -> {
            Dropz.LOGGER.info("DROPZ BOUNCE (ordinary stone, ordinary slime, gentle slime, slimeball, slime drop, slime on slime): "
                    + "peaks {}, first sleep ticks {}", peaks, Arrays.toString(settle));
            double normal = peaks.get(0).isEmpty() ? 0 : peaks.get(0).getFirst();
            helper.assertTrue(!peaks.get(1).isEmpty() && peaks.get(1).getFirst() > normal + 0.32
                    && peaks.get(2).isEmpty(), "Stationary slime should bounce hard impacts and settle gentle drops");
            helper.assertTrue(!peaks.get(3).isEmpty() && !peaks.get(4).isEmpty()
                    && peaks.get(4).getFirst() > normal + 0.9
                    && peaks.get(3).getFirst() > normal + 0.9, "Special slime drops should bounce in proportion to their materials");
            for (int i : new int[]{1, 4, 5}) {
                var heights = peaks.get(i);
                for (int j = 1; j < heights.size(); j++) {
                    helper.assertTrue(heights.get(j) < heights.get(j - 1) + 0.09, "Slime gained bounce height");
                }
            }
            helper.assertTrue(Arrays.stream(settle).allMatch(value -> value > 0), "All drop materials should eventually sleep");
            drops.get(2).setDeltaMovement(0.1, 0.18, 0);
        }).thenWaitUntil(() -> helper.assertTrue(body(drops.get(2)).isActive(), "A sleeping drop should wake when moved"))
                .thenExecute(area::close).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 1000)
    public static void measuresSlowFallingMaterials(GameTestHelper helper) {
        var origin = new BlockPos(417, 138, -421);
        var area = new Fixture(helper, origin, "fall");
        var types = List.of(Items.STONE, Items.PHANTOM_MEMBRANE, Items.POPPY, Items.FEATHER);
        var drops = new ArrayList<ItemEntity>();
        for (int i = 0; i < types.size(); i++) {
            var pos = origin.south(i * 3);
            area.floor(pos, Blocks.STONE);
            drops.add(area.drop(pos, types.get(i), 11));
        }
        int[] arrival = new int[types.size()];
        var tick = new AtomicInteger();
        helper.startSequence().thenExecuteFor(165, () -> {
            int elapsed = tick.getAndIncrement();
            if (elapsed < 14) {
                area.cleanOldDrops();
            }
            for (int i = 0; i < arrival.length; i++) {
                if (arrival[i] == 0 && drops.get(i).getY() < origin.getY() + 1.28) {
                    arrival[i] = elapsed;
                }
            }
        }).thenExecute(() -> {
            Dropz.LOGGER.info("DROPZ FALL (Normal stone, slow-motion membrane, Light poppy, Very Light feather) from 10 blocks, ticks: {}", Arrays.toString(arrival));
            helper.assertTrue(arrival[0] > 0 && arrival[1] > arrival[3] && arrival[2] > arrival[0]
                    && arrival[3] > arrival[2] + 10, "Light items should spend longer in the air");
            area.close();
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "special_item_load", timeoutTicks = 1300)
    public static void multipleSpecialItemsSettleAndKeepTheirBodies(GameTestHelper helper) {
        var origin = new BlockPos(731, 150, -581);
        var area = new Fixture(helper, origin, "material_load");
        var types = List.of(Items.SLIME_BLOCK, Items.SLIME_BALL, Items.BLUE_ICE, Items.FEATHER);
        var drops = new ArrayList<ItemEntity>();
        for (int x = 0; x <= 32; x++) {
            for (int z = 0; z <= 16; z++) {
                var floor = origin.offset(x, 0, z);
                area.floor(floor, Blocks.STONE);
                if (x % 4 == 0 || z % 4 == 0) {
                    area.floor(floor.above(), Blocks.STONE);
                    area.floor(floor.above(2), Blocks.STONE);
                }
            }
        }
        area.cleanOldDrops();
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 4; z++) {
                var item = area.drop(origin.offset(x * 4 + 2, 0, z * 4 + 2), types.get(z), 3.6);
                item.setNeverPickUp();
                drops.add(item);
            }
        }
        var tick = new AtomicInteger();
        var peak = new AtomicInteger();
        var allAsleepAt = new AtomicInteger();
        helper.startSequence().thenExecuteFor(520, () -> {
            int elapsed = tick.incrementAndGet();
            if (elapsed < 14) {
                area.cleanOldDrops();
            }
            int active = (int) drops.stream().map(MaterialGameTests::body)
                    .filter(body -> body.isInWorld() && body.isActive()).count();
            peak.accumulateAndGet(active, Math::max);
            if (peak.get() == drops.size() && active == 0) {
                allAsleepAt.compareAndSet(0, elapsed);
            }
        }).thenExecute(() -> {
            long sleeping = drops.stream().map(MaterialGameTests::body)
                    .filter(body -> body.isInWorld() && !body.isActive()).count();
            helper.assertValueEqual(peak.get(), drops.size(), "All material bodies should have been active together");
            helper.assertValueEqual(sleeping, (long) drops.size(), "All material bodies should sleep in the world: "
                    + drops.stream().filter(item -> !body(item).isInWorld() || body(item).isActive())
                    .map(item -> item.getItem().getItem() + " at " + item.position()).toList());
            Dropz.LOGGER.info("DROPZ MATERIAL LOAD: {} simultaneously active special drops, all asleep by tick {}",
                    peak.get(), allAsleepAt.get());
            area.close();
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "special_item_rules", timeoutTicks = 450)
    public static void togglesSpecialPhysicsOnAnExistingBody(GameTestHelper helper) {
        var origin = new BlockPos(447, 137, -404);
        var area = new Fixture(helper, origin, "toggle");
        area.floor(origin, Blocks.BLUE_ICE);
        var item = area.drop(origin, Items.BLUE_ICE, 1.4);
        var body = body(item);
        var previous = Config.gameplay();
        var changed = new Config.Gameplay(previous.normalDropStrength(), previous.enableSneakingThrows(),
                previous.enableChargedThrowing(), previous.chargeTickInterval(), previous.doItemCombination(), previous.doBuoyancy(),
                previous.allowPersonalPickupModes(), previous.enableEntityInteractions(), previous.enableProjectileInteractions(),
                false, previous.itemStatusEffects(), previous.projectileInterception(), previous.redstoneInteractions(), previous.extensions());
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(body.isInWorld() && body.getFriction() < 0.2,
                "Blue ice must start with the special body material")).thenExecute(() -> {
            helper.assertTrue(Config.save(changed), "Could not set the host option");
            helper.runAfterDelay(100, () -> Config.save(previous));
        }).thenWaitUntil(() -> {
            helper.assertTrue(body == body(item) && body.isInWorld() && body.getFriction() == 1,
                    "Disabling special physics must update the current body");
            var terrain = body.getSpace().getTerrainObjectAt(origin);
            helper.assertTrue(terrain.isPresent() && terrain.get().getFriction() < 0.04, "Placed ice must stay slippery");
        }).thenExecute(() -> helper.assertTrue(Config.save(previous), "Could not restore the host option"))
                .thenWaitUntil(() -> helper.assertTrue(body == body(item) && body.getFriction() < 0.2,
                        "Enabling special physics must reuse the current body"))
                .thenExecute(area::close).thenSucceed();
    }

    static void awaitPhysics(EntityRigidBody body) {
        java.util.concurrent.CompletableFuture.runAsync(() -> {}, body.getSpace().getWorkerThread())
                .orTimeout(3, java.util.concurrent.TimeUnit.SECONDS).join();
    }

    static EntityRigidBody body(ItemEntity item) {
        return EntityPhysicsElement.get(item).getRigidBody();
    }

    static final class Fixture {
        private final GameTestHelper helper;
        private final String tag;
        private final BlockPos origin;
        private final List<ChunkPos> tickets = new ArrayList<>();
        private final List<ItemEntity> drops = new ArrayList<>();

        Fixture(GameTestHelper helper, BlockPos origin, String tag) {
            this.helper = helper;
            this.origin = origin;
            this.tag = "dropz_material_" + tag;
        }

        net.minecraft.server.level.ServerLevel level() {
            return helper.getLevel();
        }

        void force(BlockPos pos) {
            var chunk = new ChunkPos(pos);
            if (helper.getLevel().setChunkForced(chunk.x, chunk.z, true)) {
                tickets.add(chunk);
            }
        }

        void floor(BlockPos pos, net.minecraft.world.level.block.Block block) {
            force(pos);
            var level = helper.getLevel();
            level.setBlockAndUpdate(pos, block.defaultBlockState());
            level.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
        }

        ItemEntity drop(BlockPos floor, Item item, double height) {
            return drop(floor, new ItemStack(item), height);
        }

        ItemEntity drop(BlockPos floor, ItemStack stack, double height) {
            var level = helper.getLevel();
            var entity = new ItemEntity(level, floor.getX() + 0.5, floor.getY() + height, floor.getZ() + 0.5, stack, 0, 0, 0);
            entity.addTag(tag);
            entity.setNoPickUpDelay();
            helper.assertTrue(level.addFreshEntity(entity), "Could not spawn material probe");
            drops.add(entity);
            return entity;
        }

        void cleanOldDrops() {
            cleanOldDrops(new AABB(origin).inflate(40));
        }

        void cleanOldDrops(AABB bounds) {
            helper.getLevel().getEntitiesOfClass(ItemEntity.class, bounds,
                            item -> item.getTags().contains(tag) && !drops.contains(item))
                    .forEach(ItemEntity::discard);
        }

        void close() {
            drops.forEach(ItemEntity::discard);
            for (var chunk : tickets) {
                helper.getLevel().setChunkForced(chunk.x, chunk.z, false);
            }
        }
    }
}
