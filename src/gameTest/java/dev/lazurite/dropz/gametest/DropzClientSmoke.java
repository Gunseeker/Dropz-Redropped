package dev.lazurite.dropz.gametest;

import com.jme3.math.Vector3f;
import dev.lazurite.dropz.Dropz;
import dev.lazurite.dropz.util.ItemStorage;
import dev.lazurite.rayon.api.EntityPhysicsElement;
import dev.lazurite.rayon.impl.Rayon;
import dev.lazurite.rayon.impl.bullet.collision.space.MinecraftSpace;
import dev.lazurite.rayon.impl.model.ModelPatterns;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.concurrent.TimeUnit;

final class DropzClientSmoke {
    private final long started = System.nanoTime();
    private volatile int itemId = -1;
    private volatile double surfaceY;
    private volatile Vector3f serverPosition;
    private volatile boolean serverHasGeometry;
    private ClientLevel testLevel;
    private boolean disconnecting;
    private boolean completed;

    static void register() {
        var smoke = new DropzClientSmoke();
        NeoForge.EVENT_BUS.addListener(smoke::tick);
    }

    private void tick(ClientTickEvent.Post event) {
        if (completed) {
            return;
        }
        var client = Minecraft.getInstance();
        if (System.nanoTime() - started > TimeUnit.SECONDS.toNanos(90)) {
            throw new IllegalStateException("Dropz client smoke timed out. Item " + itemId
                    + ", server model " + serverHasGeometry + ", server position " + serverPosition);
        }
        if (disconnecting) {
            if (client.level == null && MinecraftSpace.get(testLevel) == null
                    && Rayon.getThread(true) == null && Rayon.getThread(false) == null) {
                completed = true;
                Dropz.LOGGER.info("DROPZ CLIENT SMOKE PASS: packaged item physics, negotiated tracking, model upload, and world cleanup");
                client.stop();
            }
            return;
        }

        var server = client.getSingleplayerServer();
        if (client.level == null || client.player == null || server == null || !Dropz.isEnabled(client.level)) {
            return;
        }
        var playerId = client.player.getUUID();
        if (testLevel == null) {
            testLevel = client.level;
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(playerId);
                var level = player.serverLevel();
                var floor = player.blockPosition().offset(2, -1, 0);
                level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
                var item = new ItemEntity(level, floor.getX() + 0.5, floor.getY() + 3, floor.getZ() + 0.5,
                        new ItemStack(Items.OAK_SLAB), 0, 0, 0);
                item.setNeverPickUp();
                if (!level.addFreshEntity(item)) {
                    throw new IllegalStateException("Could not add the Dropz item fixture");
                }
                surfaceY = floor.getY() + 1;
                itemId = item.getId();
            });
            return;
        }
        if (itemId == -1) {
            return;
        }
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            if (player != null) {
                var level = player.serverLevel();
                serverHasGeometry = ModelPatterns.getItem(level, Items.OAK_SLAB) != null;
                var item = level.getEntity(itemId);
                if (Rayon.isSimulated(item)) {
                    serverPosition = EntityPhysicsElement.get(item).getPhysicsLocation(new Vector3f(), 1);
                }
            }
        });

        var entity = client.level.getEntity(itemId);
        if (entity instanceof ItemEntity item && Rayon.isSimulated(item) && serverHasGeometry && serverPosition != null
                && ((ItemStorage) item).getBox() != null) {
            var position = EntityPhysicsElement.get(item).getPhysicsLocation(new Vector3f(), 1);
            if (position.distance(serverPosition) < 0.25f && position.y >= surfaceY && position.y < surfaceY + 0.5f) {
                disconnecting = true;
                client.level.disconnect();
                server.halt(false);
                client.disconnect(new TitleScreen());
            }
        }
    }
}

