package dev.lazurite.dropz.gametest;

import com.jme3.math.Vector3f;
import dev.lazurite.dropz.Dropz;
import dev.lazurite.rayon.api.EntityPhysicsElement;
import dev.lazurite.rayon.impl.Rayon;
import dev.lazurite.rayon.impl.model.ModelPatterns;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.concurrent.TimeUnit;

final class DropzDedicatedSmoke {
    private long started;
    private ItemEntity item;
    private double surfaceY;
    private boolean passed;

    static void register() {
        var smoke = new DropzDedicatedSmoke();
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(smoke::start);
        bus.addListener(smoke::login);
        bus.addListener(smoke::tick);
    }

    private void start(ServerStartedEvent event) {
        started = System.nanoTime();
    }

    private void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (item != null) {
            return;
        }
        var player = event.getEntity();
        var level = player.level();
        var floor = player.blockPosition().offset(0, -1, 3);
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        surfaceY = floor.getY() + 1;
        item = new ItemEntity(level, floor.getX() + 0.5, floor.getY() + 3, floor.getZ() + 0.5,
                new ItemStack(Items.OAK_SLAB), 0, 0, 0);
        item.setNeverPickUp();
        if (!level.addFreshEntity(item)) {
            throw new IllegalStateException("Could not add the dedicated Dropz item fixture");
        }
    }

    private void tick(ServerTickEvent.Post event) {
        if (!passed && Rayon.isSimulated(item)) {
            var position = EntityPhysicsElement.get(item).getPhysicsLocation(new Vector3f(), 1);
            if (position.y >= surfaceY && position.y < surfaceY + 0.5
                    && ModelPatterns.getItem(item.level(), Items.OAK_SLAB) != null) {
                passed = true;
                Dropz.LOGGER.info("DROPZ DEDICATED SMOKE PASS: loopback player, model upload, and item collision");
            }
        }

        if (passed && event.getServer().getPlayerList().getPlayerCount() == 0) {
            item.discard();
            event.getServer().halt(false);
        } else if (System.nanoTime() - started > TimeUnit.SECONDS.toNanos(150)) {
            throw new IllegalStateException("Dropz dedicated smoke did not finish");
        }
    }
}

