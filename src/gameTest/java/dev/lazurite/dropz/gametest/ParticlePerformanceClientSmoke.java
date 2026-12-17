package dev.lazurite.dropz.gametest;

import dev.lazurite.dropz.Dropz;
import dev.lazurite.dropz.effect.ItemEffects;
import net.minecraft.client.Minecraft;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

final class ParticlePerformanceClientSmoke {
    private static final int FRAME_COUNT = 160;
    private final long[] frameTimes = new long[FRAME_COUNT];
    private volatile List<ItemEntity> subjects;
    private long frameStarted;
    private int phase, sample, ticks, peakParticles, oldCap;
    private boolean oldVsync;
    private float yaw, pitch;
    private final Consumer<RenderFrameEvent.Pre> before = event -> frameStarted = System.nanoTime();
    private final Consumer<RenderFrameEvent.Post> after = event -> {
        if (sample < FRAME_COUNT) {
            frameTimes[sample++] = System.nanoTime() - frameStarted;
        }
    };

    boolean tick(Minecraft client) {
        if (!Boolean.getBoolean("dropz.particleBenchmark")) return true;
        var server = client.getSingleplayerServer();
        var id = client.player.getUUID();
        if (phase == 0) {
            oldCap = client.options.framerateLimit().get();
            oldVsync = client.options.enableVsync().get();
            yaw = client.player.getYRot();
            pitch = client.player.getXRot();
            client.player.setYRot(-90);
            client.player.setXRot(13);
            client.options.framerateLimit().set(240);
            client.options.enableVsync().set(false);
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(id);
                var level = player.serverLevel();
                var start = player.blockPosition().offset(3, -1, -8);
                var items = new ArrayList<ItemEntity>(176);
                for (int x = 0; x < 11; x++) {
                    for (int z = 0; z < 16; z++) {
                        var floor = start.offset(x, 0, z);
                        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
                        level.removeBlock(floor.above(), false);
                        var item = new ItemEntity(level, floor.getX() + 0.5, floor.getY() + 1.25, floor.getZ() + 0.5,
                                new ItemStack(Items.WHITE_WOOL), 0, 0, 0);
                        item.setNeverPickUp();
                        level.addFreshEntity(item);
                        items.add(item);
                    }
                }
                subjects = List.copyOf(items);
            });
            phase = 1;
        } else if (phase == 1 && subjects != null && ++ticks >= 115) {
            beginMeasure();
            phase = 2;
        } else if (phase == 2 && sample >= FRAME_COUNT) {
            endMeasure("unchanged");
            var drops = subjects;
            server.execute(() -> {
                var fire = new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 300);
                var falling = new MobEffectInstance(MobEffects.SLOW_FALLING, 300);
                for (var item : drops) {
                    ItemEffects.apply(item, fire);
                    ItemEffects.apply(item, falling);
                }
            });
            phase = 3;
            ticks = 0;
        } else if (phase == 3 && ++ticks >= 35) {
            beginMeasure();
            phase = 4;
        } else if (phase == 4 && sample >= FRAME_COUNT) {
            endMeasure("visible_effects");
            if (peakParticles < 40) throw new IllegalStateException("Particle benchmark did not observe the affected pile");
            server.execute(() -> subjects.forEach(ItemEntity::discard));
            client.options.framerateLimit().set(oldCap);
            client.options.enableVsync().set(oldVsync);
            client.player.setYRot(yaw);
            client.player.setXRot(pitch);
            phase = 5;
        }
        if ((phase == 2 || phase == 4) && ++ticks % 8 == 0) {
            peakParticles = Math.max(peakParticles, Integer.parseInt(client.particleEngine.countParticles()));
        }
        return phase == 5;
    }

    private void beginMeasure() {
        sample = 0;
        peakParticles = 0;
        NeoForge.EVENT_BUS.addListener(before);
        NeoForge.EVENT_BUS.addListener(after);
    }

    private void endMeasure(String label) {
        NeoForge.EVENT_BUS.unregister(before);
        NeoForge.EVENT_BUS.unregister(after);
        Arrays.sort(frameTimes);
        Dropz.LOGGER.info("DROPZ PARTICLE PERF {}: {} drops, {} frames, CPU-side frame median {} ms, p95 {} ms, peak particles {}",
                label, subjects.size(), sample, frameTimes[sample / 2] / 1e6,
                frameTimes[(int) (sample * 0.95) - 1] / 1e6, peakParticles);
    }
}
