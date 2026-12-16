package dev.lazurite.dropz.gametest;

import dev.lazurite.dropz.Dropz;
import dev.lazurite.dropz.network.DropzNetwork;
import dev.lazurite.dropz.throwing.ClientThrowing;
import dev.lazurite.dropz.throwing.ThrowStrength;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundSourceEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;

final class ChargeClientSmoke {
    private final ConcurrentLinkedQueue<Float> observedPitches = new ConcurrentLinkedQueue<>();
    private final Set<Integer> renderedLevels = new HashSet<>();
    private final Consumer<PlaySoundSourceEvent> sound = event -> {
        if (event.getSound().getLocation().equals(SoundEvents.STONE_BUTTON_CLICK_ON.getLocation())) {
            observedPitches.add(event.getSound().getPitch());
        }
    };
    private final Consumer<RenderGuiLayerEvent.Post> gui = event -> {
        if (event.getName().equals(VanillaGuiLayers.CROSSHAIR) && ClientThrowing.level() > 0) {
            renderedLevels.add(ClientThrowing.level());
        }
    };
    private int step;
    private int maximumTicks;

    boolean tick(Minecraft client) {
        if (DropzNetwork.serverRules() == null) {
            return false;
        }
        var player = client.player;
        if (step == 0) {
            NeoForge.EVENT_BUS.addListener(sound);
            NeoForge.EVENT_BUS.addListener(gui);
            var server = client.getSingleplayerServer();
            var playerId = player.getUUID();
            server.execute(() -> {
                var host = server.getPlayerList().getPlayer(playerId);
                host.getInventory().setItem(0, new ItemStack(Items.CLAY_BALL, 5));
                host.inventoryMenu.broadcastFullState();
            });
            player.getInventory().selected = 0;
            step++;
        } else if (step == 1 && player.getMainHandItem().is(Items.CLAY_BALL)) {
            client.options.keyShift.setDown(true);
            client.options.keyDrop.setDown(true);
            KeyMapping.click(client.options.keyDrop.getKey());
            step++;
        } else if (step == 2 && ClientThrowing.level() == ThrowStrength.LEVELS && ++maximumTicks >= 12) {
            var pitches = List.copyOf(observedPitches);
            if (player.getMainHandItem().getCount() != 5 || pitches.size() != 5
                    || !renderedLevels.contains(1) || !renderedLevels.contains(ThrowStrength.LEVELS)) {
                throw new IllegalStateException("Charge HUD or audio did not track its levels: " + renderedLevels + ", " + pitches);
            }
            for (int index = 1; index < pitches.size(); index++) {
                if (pitches.get(index) <= pitches.get(index - 1)) {
                    throw new IllegalStateException("Each charging tick needs a higher pitch: " + pitches);
                }
            }
            client.options.keyDrop.setDown(false);
            step++;
        } else if (step == 3 && player.getMainHandItem().getCount() == 4) {
            if (ClientThrowing.level() != 0) {
                throw new IllegalStateException("Charge indicator persisted after release");
            }
            client.options.keyShift.setDown(false);
            NeoForge.EVENT_BUS.unregister(sound);
            NeoForge.EVENT_BUS.unregister(gui);
            Dropz.LOGGER.info("DROPZ CHARGE SMOKE PASS: mapped input, rendered charge levels, five rising ticks, and authoritative inventory");
            step++;
        }
        return step == 4;
    }
}
