package dev.lazurite.dropz.gametest;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.lazurite.dropz.Dropz;
import dev.lazurite.dropz.pickup.PickupMode;
import dev.lazurite.dropz.util.ClientConfig;
import dev.lazurite.rayon.impl.Rayon;
import dev.lazurite.rayon.impl.model.ClientModelCapture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class CreativeDropClientSmoke {
    private final String prefix = CreativeDropSmokeObserver.NAME + Long.toUnsignedString(System.nanoTime(), 36);
    private final Set<Integer> tracked = new HashSet<>();
    private int phase;
    private int ticks;
    private ClientConfig.Preferences original;

    boolean tick(Minecraft client) {
        var player = client.player;
        if (phase == 0) {
            original = ClientConfig.preferences();
            if (!ClientConfig.save(new ClientConfig.Preferences(original.showChargeIndicator(), original.playChargeSounds(), PickupMode.DISABLED))) {
                throw new IllegalStateException("Could not set the Creative smoke pickup preference");
            }
            player.connection.sendCommand("gamemode creative");
            phase++;
            return false;
        }
        if (phase == 1) {
            if (!player.isCreative()) {
                return false;
            }
            var screen = new Inventory(player);
            client.setScreen(screen);
            screen.select(CreativeModeTab.Type.CATEGORY);
            var sample = screen.getMenu().getSlot(0);
            for (int i = 0; i < 20; i++) {
                var sword = new ItemStack(i % 2 == 0 ? Items.NETHERITE_SWORD : Items.TRIDENT);
                sword.setDamageValue(i);
                sword.set(DataComponents.CUSTOM_NAME, Component.literal(prefix + " equipment " + i));
                sample.set(sword);
                screen.drop(sample, false);
            }

            screen.select(CreativeModeTab.Type.INVENTORY);
            var hotbar = screen.getMenu().getSlot(36);
            hotbar.set(inventoryStack(5));
            screen.drop(hotbar, false);
            if (hotbar.getItem().getCount() != 4) {
                throw new IllegalStateException("Creative inventory did not predict the one-item slot edit");
            }
            screen.onClose();
            phase++;
            return false;
        }
        if (phase == 2) {
            var equipment = drops(client, " equipment ");
            equipment.forEach(item -> tracked.add(item.getId()));
            if (++ticks < 125) {
                return false;
            }
            if (tracked.size() < 10 || tracked.size() > 11 || equipment.size() != tracked.size()
                    || !drops(client, " inventory").isEmpty()) {
                throw new IllegalStateException("Creative burst mismatch: tracked " + tracked.size() + ", retained " + equipment.size()
                        + ", throttled inventory drops " + drops(client, " inventory").size());
            }
            for (var item : equipment) {
                var renderer = client.getEntityRenderDispatcher().getRenderer(item);
                if (!Rayon.isSimulated(item) || ClientModelCapture.capture(buffers ->
                        renderer.render(item, 0, 1, new PoseStack(), buffers, LightTexture.FULL_BRIGHT)) == null) {
                    throw new IllegalStateException("Creative equipment lost its client body or render geometry: " + item.getItem());
                }
            }
            var screen = new Inventory(player);
            client.setScreen(screen);
            screen.select(CreativeModeTab.Type.INVENTORY);
            var hotbar = screen.getMenu().getSlot(36);
            hotbar.set(inventoryStack(5));
            screen.drop(hotbar, false);
            screen.drop(hotbar, true);
            screen.onClose();
            phase++;
            return false;
        }
        if (phase == 3 && drops(client, " inventory").stream().mapToInt(item -> item.getItem().getCount()).sum() == 5) {
            Dropz.LOGGER.info("DROPZ CREATIVE CLIENT PASS: selection 20/{} retained and rendered; inventory saturated 1/0, "
                    + "recovered single and stack 2/2, five items conserved", tracked.size());
            player.connection.sendCommand("kill @e[type=minecraft:item,tag=dropz_creative_smoke]");
            player.connection.sendCommand("gamemode survival");
            if (!ClientConfig.save(original)) {
                throw new IllegalStateException("Could not restore the Creative smoke pickup preference");
            }
            phase++;
        }
        return phase == 4 && !player.isCreative();
    }

    private ItemStack inventoryStack(int count) {
        var stack = new ItemStack(Items.CLAY_BALL, count);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(prefix + " inventory"));
        return stack;
    }

    private List<ItemEntity> drops(Minecraft client, String suffix) {
        return client.level.getEntitiesOfClass(ItemEntity.class, client.player.getBoundingBox().inflate(32),
                item -> item.getItem().getHoverName().getString().startsWith(prefix + suffix));
    }

    private static final class Inventory extends CreativeModeInventoryScreen {
        private Inventory(LocalPlayer player) {
            super(player, player.connection.enabledFeatures(), true);
        }

        private void select(CreativeModeTab.Type type) {
            var tab = CreativeModeTabs.allTabs().stream().filter(candidate -> candidate.getType() == type && candidate.shouldDisplay())
                    .findFirst().orElseThrow();
            try {
                var select = CreativeModeInventoryScreen.class.getDeclaredMethod("selectTab", CreativeModeTab.class);
                select.setAccessible(true);
                select.invoke(this, tab);
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("Could not select the Creative tab for the smoke test", failure);
            }
        }

        private void drop(Slot slot, boolean stack) {
            slotClicked(slot, slot.index, stack ? 1 : 0, ClickType.THROW);
        }
    }
}
