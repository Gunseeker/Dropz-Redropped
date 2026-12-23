package dev.lazurite.dropz.gametest;

import dev.lazurite.dropz.Dropz;
import dev.lazurite.dropz.effect.ItemEffectAccess;
import dev.lazurite.dropz.effect.ItemEffects;
import dev.lazurite.dropz.util.Config;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static dev.lazurite.dropz.gametest.MaterialGameTests.body;

@GameTestHolder("dropz_perf")
@PrefixGameTestTemplate(false)
public final class DropPerformanceGameTests {
    @GameTest(template = "empty", batch = "z_performance", timeoutTicks = 4200)
    public static void measuresActiveSleepingAndAffectedPiles(GameTestHelper helper) {
        java.util.logging.Logger.getLogger("com.jme3").setLevel(java.util.logging.Level.WARNING);
        var sequence = helper.startSequence();
        var origin = new BlockPos(1180, 147, -643);
        var config = Config.gameplay();
        for (int size : new int[]{100, 500, 1000}) {
            var scenario = new Probe(helper, origin, size, "ordinary");
            sequence.thenExecute(scenario::spawn).thenIdle(8)
                    .thenExecute(scenario::begin).thenExecuteFor(70, scenario::sample)
                    .thenExecute(() -> scenario.finish("active")).thenIdle(130).thenWaitUntil(scenario::waitForSleep)
                    .thenExecute(scenario::begin).thenExecuteFor(70, scenario::sample)
                    .thenExecute(() -> scenario.finish("rested")).thenExecute(scenario::remove).thenIdle(12);
        }
        var pile = new Probe(helper, origin, 500, "dense");
        sequence.thenExecute(pile::spawn).thenExecute(pile::begin).thenExecuteFor(85, pile::sample)
                .thenExecute(() -> {
                    pile.finish("dense_merge");
                    int surviving = pile.items.stream().filter(ItemEntity::isAlive).mapToInt(item -> item.getItem().getCount()).sum();
                    helper.assertValueEqual(surviving, pile.count, "Dense pile merges must conserve all items");
                    pile.remove();
                }).thenIdle(12);
        var aerodynamics = new Probe(helper, origin, 500, "aero");
        sequence.thenExecute(aerodynamics::spawn).thenIdle(8)
                .thenExecute(aerodynamics::begin).thenExecuteFor(85, aerodynamics::sample)
                .thenExecute(() -> aerodynamics.finish("aero")).thenExecute(aerodynamics::remove).thenIdle(12);
        var mixed = new Probe(helper, origin, 500, "mixed");
        sequence.thenExecute(mixed::spawn).thenIdle(8).thenExecute(mixed::begin)
                .thenExecuteFor(70, () -> {
                    mixed.applyEffects(25);
                    mixed.sample();
                }).thenExecute(() -> mixed.finish("effects_5pct"))
                .thenExecute(mixed::begin).thenExecuteFor(70, () -> {
                    mixed.applyEffects(500);
                    mixed.sample();
                }).thenExecute(() -> mixed.finish("effects_all"))
                .thenIdle(170).thenExecute(mixed::checkReleasedEffects)
                .thenExecute(mixed::remove).thenIdle(12);
        var disabled = new Probe(helper, origin, 500, "ordinary");
        sequence.thenExecute(() -> {
            Config.save(new Config.Gameplay(config.normalDropStrength(), config.enableSneakingThrows(), config.enableChargedThrowing(),
                    config.chargeTickInterval(), config.doItemCombination(), config.doBuoyancy(), config.allowPersonalPickupModes(),
                    config.enableEntityInteractions(), config.enableProjectileInteractions(), false, false,
                    config.projectileInterception(), config.redstoneInteractions(), config.extensions()));
            disabled.spawn();
        }).thenIdle(8).thenExecute(disabled::begin).thenExecuteFor(70, disabled::sample)
                .thenExecute(() -> disabled.finish("both_disabled")).thenExecute(disabled::remove)
                .thenExecute(() -> Config.save(config));
        var varied = new Probe(helper, origin, 500, "mixed_mass");
        sequence.thenExecute(varied::spawn).thenIdle(8).thenExecute(varied::begin)
                .thenExecuteFor(85, () -> {
                    varied.releaseProjectiles();
                    varied.sample();
                }).thenExecute(() -> varied.finish("mixed_mass_projectiles")).thenExecute(varied::remove).thenIdle(12);
        sequence.thenSucceed();
    }

    static final class Probe {
        private final GameTestHelper helper;
        private final BlockPos origin;
        private final int count;
        private final String mode;
        private final long[] ticks = new long[120];
        private final float[] airborneSpeed = new float[4];
        private final com.jme3.math.Vector3f velocity = new com.jme3.math.Vector3f();
        private final List<ItemEntity> items = new ArrayList<>();
        private final List<net.minecraft.world.entity.projectile.Projectile> projectiles = new ArrayList<>();
        private final List<net.minecraft.world.entity.LivingEntity> pushers = new ArrayList<>();
        private MaterialGameTests.Fixture area;
        private int index;
        private int active;
        private int sampledActive;
        private int sampledSleeping;
        private long allocationStart;
        private long gcStart;
        private long workerCpuStart;
        private long workerAllocatedStart;
        private long workerId;
        private long serverCpuStart;

        Probe(GameTestHelper helper, BlockPos origin, int count, String mode) {
            this.helper = helper;
            this.origin = origin;
            this.count = count;
            this.mode = mode;
        }

        void spawn() {
            area = new MaterialGameTests.Fixture(helper, origin, "benchmark");
            int width = (int) Math.ceil(Math.sqrt(count));
            for (int x = -2; x <= width * 2 + 1; x++) {
                for (int z = -2; z <= width * 2 + 1; z++) {
                    area.floor(origin.offset(x, 0, z), Blocks.STONE);
                }
            }
            if (mode.equals("water")) preparePool(2 * width);
            area.cleanOldDrops();
            var light = mode.equals("mixed_mass") || mode.equals("mixed_contact") || mode.equals("water")
                    ? List.of(Items.SHORT_GRASS, Items.POPPY, Items.PAPER, Items.COBWEB, Items.SHIELD, Items.STONE,
                            Items.IRON_BLOCK, Items.GOLD_BLOCK, Items.WIND_CHARGE, Items.PHANTOM_MEMBRANE)
                    : List.of(Items.PAPER, Items.ELYTRA, Items.FEATHER, Items.PHANTOM_MEMBRANE);
            for (int i = 0; i < count; i++) {
                boolean dense = mode.equals("dense");
                var type = mode.equals("ordinary") || mode.equals("sleeping") || dense ? Items.WHITE_WOOL
                        : mode.equals("entities") ? Items.STONE : light.get(i % light.size());
                int column = dense ? i / 10 : mode.equals("mixed_contact") ? i / 5 : i;
                var pos = origin.offset(column % width * 2, 0, column / width * 2);
                double height = switch (mode) {
                    case "dense" -> 1.55 + i % 10 * 0.035;
                    case "mixed_contact" -> 2 + i % 5 * 0.28;
                    case "ordinary" -> 12;
                    case "sleeping", "entities" -> 1.24;
                    case "water" -> 4;
                    default -> 24;
                };
                var item = area.drop(pos, type, height);
                if (!dense) item.setNeverPickUp();
                items.add(item);
                if (mode.equals("entities") && i % 6 == 0) addPusher(pos);
            }
        }

        private void preparePool(int size) {
            var level = helper.getLevel();
            for (int x = -1; x <= size; x++) {
                for (int z = -1; z <= size; z++) {
                    for (int y = 1; y <= 2; y++) {
                        var at = origin.offset(x, y, z);
                        area.force(at);
                        var wall = x == -1 || z == -1 || x == size || z == size;
                        level.setBlock(at, (wall ? Blocks.STONE : Blocks.WATER).defaultBlockState(), 2);
                    }
                }
            }
        }

        private void addPusher(BlockPos pos) {
            var level = helper.getLevel();
            var pig = net.minecraft.world.entity.EntityType.PIG.create(level);
            pig.setNoAi(true);
            pig.setPersistenceRequired();
            pig.setPos(pos.getX() + 0.2, pos.getY() + 1, pos.getZ() + 0.5);
            helper.assertTrue(level.addFreshEntity(pig), "Could not spawn a benchmark entity");
            pushers.add(pig);
        }

        void moveEntities() {
            for (var pig : pushers) {
                pig.setPos(pig.getX() + (index % 12 < 6 ? 0.10 : -0.10), pig.getY(), pig.getZ());
            }
        }

        void begin() {
            active = 0;
            sampledActive = 0;
            sampledSleeping = 0;
            index = 0;
            workerId = body(items.getFirst()).getSpace().getWorkerThread().threadId();
            allocationStart = allocatedBytes(Thread.currentThread().threadId());
            serverCpuStart = ManagementFactory.getThreadMXBean().getCurrentThreadCpuTime();
            workerAllocatedStart = allocatedBytes(workerId);
            workerCpuStart = ManagementFactory.getThreadMXBean().getThreadCpuTime(workerId);
            gcStart = gcMillis();
        }

        void awaitPhysics() {
            MaterialGameTests.awaitPhysics(body(items.getFirst()));
        }

        void waitForSleep() {
            helper.assertTrue(items.stream().allMatch(item -> body(item).isInWorld() && !body(item).isActive()),
                    "The rested benchmark should sample only sleeping bodies");
        }

        void sample() {
            var server = helper.getLevel().getServer();
            var buffer = server.getTickTimesNanos();
            int previousTick = Math.floorMod(server.getTickCount() - 1, buffer.length);
            ticks[index++] = buffer[previousTick];
            if (index == 1 || index % 14 == 0) {
                int awake = 0;
                int sleeping = 0;
                for (var item : items) {
                    var body = body(item);
                    if (body.isInWorld()) {
                        if (body.isActive()) awake++;
                        else sleeping++;
                    }
                }
                active = Math.max(active, awake);
                sampledActive = awake;
                sampledSleeping = sleeping;
                if (mode.equals("aero")) {
                    for (int i = 0; i < airborneSpeed.length; i++) {
                        var item = items.get(i);
                        if (item.getY() > origin.getY() + 3 && item.getY() < origin.getY() + 21) {
                            airborneSpeed[i] = Math.min(airborneSpeed[i], body(item).getLinearVelocity(velocity).y);
                        }
                    }
                }
            }
        }

        void releaseProjectiles() {
            if (index % 14 != 0) return;
            var level = helper.getLevel();
            for (int i = 0; i < 10; i++) {
                var target = items.get((index * 7 + i * 23) % items.size());
                if (!target.isAlive()) continue;
                var shot = net.minecraft.world.entity.EntityType.SNOWBALL.create(level);
                if (shot == null) continue;
                shot.setPos(target.getX() - 1.5, target.getY(), target.getZ());
                shot.setDeltaMovement(2.3, 0, 0);
                if (level.addFreshEntity(shot)) projectiles.add(shot);
            }
        }

        void applyEffects(int limit) {
            if (index != 0 && index != 37) return;
            var levitation = new MobEffectInstance(MobEffects.LEVITATION, 24);
            var glowing = new MobEffectInstance(MobEffects.GLOWING, 28);
            var slow = new MobEffectInstance(MobEffects.SLOW_FALLING, 32);
            for (int i = 0; i < limit; i++) {
                ItemEffects.apply(items.get(i), i % 3 == 0 ? levitation : i % 3 == 1 ? glowing : slow);
            }
        }

        void checkReleasedEffects() {
            helper.assertTrue(items.stream().noneMatch(item -> ((ItemEffectAccess) item).dropz$getEffectState() != null),
                    "Expired effects retained their containers");
        }

        void finish(String label) {
            long bytes = allocatedBytes(Thread.currentThread().threadId()) - allocationStart;
            long workerBytes = allocatedBytes(workerId) - workerAllocatedStart;
            long workerCpu = ManagementFactory.getThreadMXBean().getThreadCpuTime(workerId) - workerCpuStart;
            long gc = gcMillis() - gcStart;
            Arrays.sort(ticks, 0, index);
            double mean = Arrays.stream(ticks, 0, index).average().orElse(0) / 1e6;
            double p95 = ticks[(int) (index * 0.95) - 1] / 1e6;
            Dropz.LOGGER.info("DROPZ PERF {} {} drops: mean {} ms, p95 {} ms, server-thread bytes/tick {}, worker bytes/tick {}, worker CPU ms/tick {}, GC {} ms, peak active {}, end active/sleeping {}/{}",
                    label, count, mean, p95, bytes / index, workerBytes / index, workerCpu / (index * 1e6),
                    gc, active, sampledActive, sampledSleeping);
            if (mode.equals("aero")) {
                Dropz.LOGGER.info("DROPZ PERF descent m/s (paper, elytra, feather, membrane): {}", Arrays.toString(airborneSpeed));
            }
        }

        void finishSample(String workload, int round, int substeps) {
            var bean = ManagementFactory.getThreadMXBean();
            long serverCpu = bean.getCurrentThreadCpuTime() - serverCpuStart;
            long workerCpu = bean.getThreadCpuTime(workerId) - workerCpuStart;
            long serverBytes = allocatedBytes(Thread.currentThread().threadId()) - allocationStart;
            long workerBytes = allocatedBytes(workerId) - workerAllocatedStart;
            long gc = gcMillis() - gcStart;
            Arrays.sort(ticks, 0, index);
            double median = (ticks[(index - 1) / 2] + ticks[index / 2]) / 2e6;
            double p95 = ticks[(int) Math.ceil(index * 0.95) - 1] / 1e6;
            Dropz.LOGGER.info("DROPZ SAMPLE {} round={} ticks={} median={} p95={} serverCpu={} workerCpu={} serverBytes={} workerBytes={} gc={} active={} sleeping={} substeps={}",
                    workload, round, index, median, p95, serverCpu / (index * 1e6), workerCpu / (index * 1e6),
                    serverBytes / index, workerBytes / index, gc, sampledActive, sampledSleeping, substeps);
        }

        void remove() {
            pushers.forEach(net.minecraft.world.entity.Entity::discard);
            projectiles.forEach(net.minecraft.world.entity.Entity::discard);
            area.close();
        }

        private static long allocatedBytes(long threadId) {
            return ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean bean
                    ? bean.getThreadAllocatedBytes(threadId) : 0;
        }

        private static long gcMillis() {
            return ManagementFactory.getGarbageCollectorMXBeans().stream().mapToLong(bean -> Math.max(0, bean.getCollectionTime())).sum();
        }
    }
}
