package dev.lazurite.dropz.gametest;

import com.jme3.math.Vector3f;
import dev.lazurite.dropz.Dropz;
import dev.lazurite.rayon.api.EntityPhysicsElement;
import dev.lazurite.rayon.impl.Rayon;
import dev.lazurite.rayon.impl.model.ModelPatterns;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.concurrent.TimeUnit;

final class DropzDedicatedSmoke {
    private long started;
    private ServerPlayer player;
    private ItemEntity item;
    private PistonRenderFixture pistons;
    private ItemEntity effectSubject;
    private double surfaceY;
    private boolean settled;
    private boolean maximumThrow;
    private boolean passed;

    static void register() {
        var smoke = new DropzDedicatedSmoke();
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(smoke::start);
        bus.addListener(smoke::login);
        bus.addListener(smoke::tick);
        bus.addListener(smoke::toss);
    }

    private void start(ServerStartedEvent event) {
        started = System.nanoTime();
    }

    private void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (item != null || !(event.getEntity() instanceof ServerPlayer joined)) {
            return;
        }
        player = joined;
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        player.getInventory().selected = 0;
        player.setHealth(player.getMaxHealth());
        var level = player.serverLevel();
        level.getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(6),
                drop -> drop.getTags().contains("dropz_loopback_pickup") || drop.getTags().contains("dropz_loopback_charge")).forEach(ItemEntity::discard);
        var floor = player.blockPosition().offset(0, -1, 2);
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        surfaceY = floor.getY() + 1;
        item = new ItemEntity(level, floor.getX() + 0.5, floor.getY() + 3, floor.getZ() + 0.5,
                new ItemStack(Items.OAK_SLAB), 0, 0, 0);
        item.addTag("dropz_loopback_pickup");
        item.setNeverPickUp();
        if (!level.addFreshEntity(item)) {
            throw new IllegalStateException("Could not add the dedicated Dropz item fixture");
        }
        pistons = new PistonRenderFixture(level, player.blockPosition().offset(-6, 2, -4));
        effectSubject = ItemEffectRenderFixture.spawn(player);
        var charge = new ItemStack(Items.CLAY_BALL, 5);
        charge.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Dropz loopback charge fixture"));
        player.getInventory().setItem(0, charge);
        player.inventoryMenu.broadcastFullState();
    }

    private void toss(ItemTossEvent event) {
        if (event.getPlayer() == player && event.getEntity().getItem().is(Items.CLAY_BALL)) {
            event.getEntity().addTag("dropz_loopback_charge");
            float speed = EntityPhysicsElement.get(event.getEntity()).getRigidBody().getLinearVelocity(new Vector3f()).length();
            if (Math.abs(speed - 20f) < 0.01f && event.getEntity().getItem().getCount() == 1) {
                if (maximumThrow) {
                    throw new IllegalStateException("Duplicate maximum charge on the dedicated server");
                }
                maximumThrow = true;
            }
        }
    }

    private void tick(ServerTickEvent.Post event) {
        if (pistons != null && !player.hasDisconnected()) {
            pistons.extendWhenSettled(player.serverLevel());
        }
        if (!settled && Rayon.isSimulated(item)) {
            var position = EntityPhysicsElement.get(item).getPhysicsLocation(new Vector3f(), 1);
            if (position.y >= surfaceY && position.y < surfaceY + 0.5
                    && ModelPatterns.getItem(item.level(), Items.OAK_SLAB) != null) {
                settled = true;
                item.setNoPickUpDelay();
            }
        }

        if (!passed && settled && maximumThrow && item.isRemoved() && player.getInventory().countItem(Items.OAK_SLAB) >= 1) {
            passed = true;
            Dropz.LOGGER.info("DROPZ DEDICATED SMOKE PASS: model-derived collision, maximum charged throw, and validated use-key pickup");
        }
        if (player != null && event.getServer().getPlayerList().getPlayerCount() == 0) {
            pistons.remove(player.serverLevel());
            effectSubject.discard();
            if (!passed) {
                throw new IllegalStateException("The loopback client disconnected before completing the dedicated fixture");
            }
            event.getServer().halt(false);
        } else if (System.nanoTime() - started > TimeUnit.SECONDS.toNanos(150)) {
            throw new IllegalStateException("Dropz dedicated smoke did not finish. Settled=" + settled + ", charged=" + maximumThrow + ", pickup=" + passed);
        }
    }
}
