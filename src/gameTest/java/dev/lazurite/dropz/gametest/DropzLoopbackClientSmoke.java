package dev.lazurite.dropz.gametest;

import dev.lazurite.dropz.Dropz;
import dev.lazurite.dropz.util.ItemStorage;
import dev.lazurite.rayon.impl.Rayon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.concurrent.TimeUnit;

final class DropzLoopbackClientSmoke {
    private final long started = System.nanoTime();
    private boolean completed;
    private int settledTicks;

    static void register() {
        var smoke = new DropzLoopbackClientSmoke();
        NeoForge.EVENT_BUS.addListener(smoke::tick);
    }

    private void tick(ClientTickEvent.Post event) {
        if (completed) {
            return;
        }
        if (System.nanoTime() - started > TimeUnit.SECONDS.toNanos(90)) {
            throw new IllegalStateException("Dropz loopback client did not observe the server's settled model-derived item");
        }
        var client = Minecraft.getInstance();
        var level = client.level;
        var player = client.player;
        if (level == null || player == null || !Dropz.isEnabled(level)) {
            return;
        }

        player.setYRot(0);
        player.setXRot(15);
        var items = level.getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(6),
                item -> item.getItem().is(Items.OAK_SLAB) && Rayon.isSimulated(item) && ((ItemStorage) item).getBox() != null);
        double expectedSurface = player.blockPosition().getY();
        boolean atSurface = items.stream().anyMatch(item -> item.getY() >= expectedSurface && item.getY() < expectedSurface + 0.5);
        settledTicks = atSurface ? settledTicks + 1 : 0;
        if (settledTicks >= 25) {
            completed = true;
            Dropz.LOGGER.info("DROPZ LOOPBACK CLIENT PASS: negotiated Dropz and tracked the baked slab at the collision surface");
            level.disconnect();
            client.disconnect(new TitleScreen());
            client.stop();
        }
    }
}

