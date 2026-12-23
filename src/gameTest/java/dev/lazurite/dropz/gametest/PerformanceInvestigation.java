package dev.lazurite.dropz.gametest;

import dev.lazurite.rayon.api.event.collision.PhysicsSpaceEvents;
import jdk.jfr.Event;
import jdk.jfr.Label;
import jdk.jfr.Name;
import jdk.jfr.StackTrace;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

@GameTestHolder("dropz_profile")
@PrefixGameTestTemplate(false)
public final class PerformanceInvestigation {
    private static final List<Workload> WORKLOADS = List.of(
            new Workload("active_500", "ordinary", 500, 70),
            new Workload("active_1000", "ordinary", 1000, 70),
            new Workload("sleeping_1000", "sleeping", 1000, 70),
            new Workload("mixed_snowballs_500", "mixed_mass", 500, 85),
            new Workload("mixed_air_500", "mixed_mass", 500, 85),
            new Workload("mixed_contacts_500", "mixed_contact", 500, 85),
            new Workload("water_144", "water", 144, 100),
            new Workload("moving_entities_240", "entities", 240, 100));

    @GameTest(template = "empty", timeoutTicks = 18000)
    public static void repeatAfterWarmup(GameTestHelper helper) {
        var sequence = helper.startSequence();
        var level = helper.getLevel();
        var substeps = new AtomicInteger();
        PhysicsSpaceEvents.STEP.register(space -> {
            if (space.getLevel() == level) substeps.incrementAndGet();
        });
        int offset = Integer.getInteger("dropz.perf.order", 0);
        boolean completeSteps = Boolean.getBoolean("dropz.perf.completeSteps");
        for (int round = -2; round < 3; round++) {
            int sample = round;
            for (int order = 0; order < WORKLOADS.size(); order++) {
                int slot = Math.floorMod(offset + round * 3 + order, WORKLOADS.size());
                var workload = WORKLOADS.get(slot);
                var origin = new BlockPos(1500 + slot * 160, 146, -920);
                var probe = new DropPerformanceGameTests.Probe(helper, origin, workload.count(), workload.mode());
                var marker = new Sample();
                marker.workload = workload.name();
                marker.round = round;
                sequence.thenExecute(probe::spawn).thenIdle(8);
                if (workload.mode().equals("sleeping")) {
                    sequence.thenIdle(130).thenWaitUntil(probe::waitForSleep);
                }
                sequence.thenExecute(() -> {
                    marker.begin();
                    substeps.set(0);
                    probe.begin();
                }).thenExecuteFor(workload.ticks(), () -> {
                    if (workload.name().equals("mixed_snowballs_500")) probe.releaseProjectiles();
                    if (workload.mode().equals("entities")) probe.moveEntities();
                    if (completeSteps) {
                        // Keep the GameTest sprint from starting the next level tick before this step ends.
                        probe.awaitPhysics();
                    }
                    probe.sample();
                }).thenExecute(() -> {
                    marker.end();
                    probe.finishSample(workload.name(), sample, substeps.get());
                    marker.commit();
                    probe.remove();
                }).thenIdle(18);
            }
        }
        sequence.thenSucceed();
    }

    private record Workload(String name, String mode, int count, int ticks) {}

    @Name("dropz.BenchmarkSample")
    @Label("Dropz benchmark sample")
    @StackTrace(false)
    private static final class Sample extends Event {
        String workload;
        int round;
    }
}
