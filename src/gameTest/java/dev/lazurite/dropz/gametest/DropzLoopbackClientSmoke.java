package dev.lazurite.dropz.gametest;

import dev.lazurite.dropz.Dropz;
import dev.lazurite.dropz.client.DropzConfigScreen;
import dev.lazurite.dropz.network.DropzNetwork;
import dev.lazurite.dropz.pickup.ItemTargeting;
import dev.lazurite.dropz.pickup.PickupMode;
import dev.lazurite.dropz.util.ClientConfig;
import dev.lazurite.dropz.util.ItemStorage;
import dev.lazurite.rayon.impl.Rayon;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.concurrent.TimeUnit;

final class DropzLoopbackClientSmoke {
    private final long started = System.nanoTime();
    private final ChargeClientSmoke charge = new ChargeClientSmoke();
    private final CreativeDropClientSmoke creative = new CreativeDropClientSmoke();
    private final PistonFrameClientSmoke piston = new PistonFrameClientSmoke();
    private final ItemEffectClientSmoke effects = new ItemEffectClientSmoke();
    private boolean pickupVerified;
    private boolean completed;
    private int settledTicks;
    private int aimTicks;
    private int originalSlabs;
    private ClientConfig.Preferences original;
    private com.mojang.blaze3d.platform.InputConstants.Key originalUse;
    private ItemEntity target;

    static void register() {
        var smoke = new DropzLoopbackClientSmoke();
        NeoForge.EVENT_BUS.addListener(smoke::tick);
    }

    private void tick(ClientTickEvent.Post event) {
        if (completed) {
            return;
        }
        if (System.nanoTime() - started > TimeUnit.SECONDS.toNanos(90)) {
            throw new IllegalStateException("Dropz loopback client did not finish. Settled ticks=" + settledTicks + ", target=" + target
                    + ", aim ticks=" + aimTicks);
        }
        var client = Minecraft.getInstance();
        var level = client.level;
        var player = client.player;
        if (level == null || player == null || !Dropz.isEnabled(level) || DropzNetwork.serverRules() == null) {
            return;
        }
        boolean pistonVerified = piston.tick(client);
        boolean effectsVerified = effects.tick(client);
        if (original == null) {
            original = ClientConfig.preferences();
            originalSlabs = player.getInventory().countItem(Items.OAK_SLAB);
            originalUse = client.options.keyUse.getKey();
            client.options.keyUse.setKey(com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM.getOrCreate(org.lwjgl.glfw.GLFW.GLFW_KEY_K));
            KeyMapping.resetMapping();
            if (!ClientConfig.save(new ClientConfig.Preferences(true, true, PickupMode.USE))) {
                throw new IllegalStateException("Could not set the loopback pickup profile");
            }
            var menu = new DropzConfigScreen(null);
            client.setScreen(menu);
            if (menu.children().stream().filter(AbstractSliderButton.class::isInstance)
                    .map(AbstractSliderButton.class::cast).anyMatch(slider -> slider.active)) {
                throw new IllegalStateException("A remote client could edit server gameplay sliders");
            }
            menu.onClose();
            return;
        }
        if (settledTicks < 25) {
            var items = level.getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(6),
                    item -> item.getItem().is(Items.OAK_SLAB) && Rayon.isSimulated(item) && ((ItemStorage) item).getBox() != null);
            double expectedSurface = player.blockPosition().getY();
            target = items.stream().filter(item -> item.getY() >= expectedSurface && item.getY() < expectedSurface + 0.5)
                    .findFirst().orElse(null);
            settledTicks = target != null ? settledTicks + 1 : 0;
            if (settledTicks == 25) {
                player.setYRot(90);
                player.setXRot(0);
            }
            return;
        }
        if (!charge.tick(client)) {
            return;
        }
        if (player.getInventory().countItem(Items.OAK_SLAB) > originalSlabs && level.getEntity(target.getId()) == null) {
            pickupVerified = true;
        }
        if (pickupVerified) {
            if (!creative.tick(client) || !pistonVerified || !effectsVerified) {
                return;
            }
            completed = true;
            client.options.keyUse.setKey(originalUse);
            KeyMapping.resetMapping();
            if (!ClientConfig.save(original)) {
                throw new IllegalStateException("Could not restore the loopback pickup profile");
            }
            Dropz.LOGGER.info("DROPZ LOOPBACK CLIENT PASS: synced collision, throw inventory, and physical use-key pickup");
            level.disconnect();
            client.disconnect(new TitleScreen());
            client.stop();
            return;
        }
        if (target.isAlive()) {
            player.lookAt(EntityAnchorArgument.Anchor.EYES, target.position());
            var hit = ItemTargeting.find(player);
            if (hit != null && hit.item() == target && ++aimTicks % 5 == 0) {
                KeyMapping.click(client.options.keyUse.getKey());
            }
        }
    }
}
