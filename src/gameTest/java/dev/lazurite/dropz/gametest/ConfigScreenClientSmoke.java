package dev.lazurite.dropz.gametest;

import dev.lazurite.dropz.Dropz;
import dev.lazurite.dropz.client.DropzConfigScreen;
import dev.lazurite.dropz.pickup.PickupMode;
import dev.lazurite.dropz.util.Config;
import dev.lazurite.rayon.api.EntityPhysicsElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

final class ConfigScreenClientSmoke {
    private int phase;
    private Config.Gameplay original;
    private volatile boolean serverUpdated;
    private Screen screen;

    boolean tick(Minecraft client, int existingItemId) {
        if (phase == 0) {
            original = Config.gameplay();
            var container = ModList.get().getModContainerById(Dropz.MODID).orElseThrow();
            var factory = container.getCustomExtension(IConfigScreenFactory.class).orElseThrow();
            screen = factory.createScreen(container, null);
            client.setScreen(screen);
            phase++;
        } else if (phase == 1) {
            long sliders = screen.children().stream().filter(AbstractSliderButton.class::isInstance).count();
            if (sliders != 2) {
                throw new IllegalStateException("Throwing settings must expose both numerical controls as sliders");
            }
            button("pickup").onPress();
            phase++;
        } else if (phase == 2) {
            if (screen.children().stream().filter(CycleButton.class::isInstance).count() != 2) {
                throw new IllegalStateException("Pickup settings did not expose personal mode and host permission");
            }
            var selector = toggle("pickup_mode");
            var initial = selector.getValue();
            var modes = new java.util.HashSet<>();
            for (var ignored : PickupMode.values()) {
                modes.add(selector.getValue());
                selector.onPress();
            }
            if (!modes.equals(java.util.Set.of(PickupMode.values())) || selector.getValue() != initial) {
                throw new IllegalStateException("The pickup selector did not cycle through all six modes");
            }
            button("physics").onPress();
            phase++;
        } else if (phase == 3) {
            var buoyancy = toggle("buoyancy");
            if (!toggle("entity_interactions").active) {
                throw new IllegalStateException("Local hosts must be able to edit entity interactions");
            }
            buoyancy.onPress();
            button("reset").onPress();
            buoyancy = toggle("buoyancy");
            if (!Boolean.TRUE.equals(buoyancy.getValue())) {
                throw new IllegalStateException("Reset did not restore the default buoyancy setting");
            }
            if (original.doBuoyancy()) {
                buoyancy.onPress();
            }
            if (original.enableEntityInteractions()) {
                toggle("entity_interactions").onPress();
            }
            button("impacts").onPress();
            for (var key : java.util.List.of("projectile_interactions", "projectile_interception", "redstone_interactions")) {
                if (!toggle(key).active) {
                    throw new IllegalStateException("Local host cannot edit " + key);
                }
                toggle(key).onPress();
            }
            button("reset").onPress();
            for (var key : java.util.List.of("projectile_interactions", "projectile_interception", "redstone_interactions")) {
                if (!Boolean.TRUE.equals(toggle(key).getValue())) {
                    throw new IllegalStateException("Impacts reset did not restore " + key);
                }
            }
            if (original.enableProjectileInteractions()) toggle("projectile_interactions").onPress();
            if (original.projectileInterception()) toggle("projectile_interception").onPress();
            if (original.redstoneInteractions()) toggle("redstone_interactions").onPress();
            button("motion").onPress();
            if (!toggle("variable_item_mass").active || screen.children().stream().noneMatch(AbstractSliderButton.class::isInstance)) {
                throw new IllegalStateException("Motion must expose host mass and speed controls");
            }
            toggle("variable_item_mass").onPress();
            button("actions").onPress();
            if (!toggle("item_leashing").active) throw new IllegalStateException("Local host must be able to edit leashing");
            toggle("item_leashing").onPress();
            screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                    .filter(candidate -> candidate.getMessage().equals(CommonComponents.GUI_DONE)).findFirst().orElseThrow().onPress();
            var loaded = Config.Gameplay.read(Config.readDocument(Config.getPath()));
            if (client.screen != null || loaded.doBuoyancy() == original.doBuoyancy() || !Config.gameplay().equals(loaded)
                    || loaded.enableEntityInteractions() == original.enableEntityInteractions()
                    || loaded.enableProjectileInteractions() == original.enableProjectileInteractions()
                    || loaded.projectileInterception() == original.projectileInterception()
                    || loaded.redstoneInteractions() == original.redstoneInteractions()
                    || loaded.extensions().variableItemMass() == original.extensions().variableItemMass()
                    || loaded.extensions().itemLeashing() == original.extensions().itemLeashing()) {
                throw new IllegalStateException("Saving the settings did not update the active and persisted gameplay values");
            }
            phase++;
        } else if (phase == 4) {
            if (!serverUpdated) {
                var server = client.getSingleplayerServer();
                var playerId = client.player.getUUID();
                server.execute(() -> {
                    var player = server.getPlayerList().getPlayer(playerId);
                    if (player != null && EntityPhysicsElement.is(player.serverLevel().getEntity(existingItemId))) {
                        var body = EntityPhysicsElement.get(player.serverLevel().getEntity(existingItemId)).getRigidBody();
                        serverUpdated = body.isWaterBuoyancyEnabled() != original.doBuoyancy();
                    }
                });
                return false;
            }
            var item = client.level.getEntity(existingItemId);
            if (!EntityPhysicsElement.is(item) || EntityPhysicsElement.get(item).getRigidBody().isWaterBuoyancyEnabled() == original.doBuoyancy()) {
                return false;
            }
            if (!Config.save(original)) {
                throw new IllegalStateException("Could not restore the configuration fixture");
            }
            Dropz.LOGGER.info("DROPZ CONFIG SMOKE PASS: NeoForge screen, sliders, pickup selectors, tab reset, persistence, and live buoyancy");
            phase++;
        }
        return phase == 5;
    }

    private Button button(String key) {
        var title = DropzConfigScreen.label(key);
        return screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(button -> button.getMessage().equals(title)).findFirst().orElseThrow();
    }

    private CycleButton<?> toggle(String key) {
        var title = DropzConfigScreen.label(key).getString();
        return screen.children().stream().filter(CycleButton.class::isInstance).map(widget -> (CycleButton<?>) widget)
                .filter(button -> button.getMessage().getString().startsWith(title)).findFirst().orElseThrow();
    }
}
