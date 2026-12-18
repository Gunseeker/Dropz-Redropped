package dev.lazurite.dropz.gametest;

import dev.lazurite.dropz.Dropz;
import dev.lazurite.dropz.network.DropzNetwork;
import dev.lazurite.dropz.throwing.ClientThrowing;
import dev.lazurite.dropz.throwing.ThrowStrength;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.SoundEventListener;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

final class ChargeClientSmoke {
    private final List<Float> observedPitches = new ArrayList<>();
    private final Set<Integer> renderedLevels = new HashSet<>();
    // Observe submission order. OpenAL can finish preparing sources in a different order.
    private final SoundEventListener sound = (request, event, range) -> {
        if (request.getLocation().equals(SoundEvents.STONE_BUTTON_CLICK_ON.getLocation())) {
            observedPitches.add(request.getPitch());
        }
    };
    private final Consumer<RenderGuiLayerEvent.Post> gui = event -> {
        if (event.getName().equals(VanillaGuiLayers.CROSSHAIR) && ClientThrowing.level() > 0) {
            renderedLevels.add(ClientThrowing.level());
        }
    };
    private int step;
    private int maximumTicks;
    private int normalHoldTicks;
    private int releasedTicks;
    private int chargeTicks;

    boolean tick(Minecraft client) {
        if (DropzNetwork.serverRules() == null) {
            return false;
        }
        var player = client.player;
        if (step == 0) {
            client.getSoundManager().addListener(sound);
            NeoForge.EVENT_BUS.addListener(gui);
            var server = client.getSingleplayerServer();
            if (server != null) {
                var playerId = player.getUUID();
                server.execute(() -> {
                    var host = server.getPlayerList().getPlayer(playerId);
                    host.getInventory().setItem(0, new ItemStack(Items.CLAY_BALL, 5));
                    host.inventoryMenu.broadcastFullState();
                });
            }
            player.getInventory().selected = 0;
            step++;
        } else if (step == 1 && player.getMainHandItem().is(Items.CLAY_BALL)) {
            client.setWindowActive(true);
            client.options.keyShift.setDown(true);
            client.options.keyDrop.setDown(true);
            KeyMapping.click(client.options.keyDrop.getKey());
            step++;
        } else if (step == 2 && ++chargeTicks > 100) {
            throw new IllegalStateException("Charge stalled at " + ClientThrowing.level() + " with focus=" + client.isWindowActive()
                    + ", sneak=" + player.isShiftKeyDown() + ", levels=" + renderedLevels + ", sounds=" + observedPitches);
        } else if (step == 2 && ClientThrowing.level() == ThrowStrength.LEVELS && ++maximumTicks >= 12) {
            var pitches = List.copyOf(observedPitches);
            if (player.getMainHandItem().getCount() != 5 || pitches.size() != 5
                    || !renderedLevels.contains(1) || !renderedLevels.contains(ThrowStrength.LEVELS)) {
                throw new IllegalStateException("Charge HUD or audio did not track its levels: " + renderedLevels + ", " + pitches
                        + ", held stack: " + player.getMainHandItem());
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
            client.getSoundManager().removeListener(sound);
            NeoForge.EVENT_BUS.unregister(gui);
            Dropz.LOGGER.info("DROPZ CHARGE SMOKE PASS: mapped input, rendered charge levels, five rising ticks, and authoritative inventory");
            client.options.keyDrop.setDown(true);
            KeyMapping.click(client.options.keyDrop.getKey());
            step++;
        } else if (step == 4 && ++normalHoldTicks >= 13) {
            int count = player.getMainHandItem().getCount();
            if (ClientThrowing.level() != 0 || count < 1 || count > 2) {
                throw new IllegalStateException("Normal held Drop must repeat individual drops without charging, count=" + count);
            }
            client.options.keyDrop.setDown(false);
            step++;
        } else if (step == 5 && ++releasedTicks >= 4) {
            if (!player.drop(true)) {
                throw new IllegalStateException("Vanilla entire-stack drop did not remove the remaining stack");
            }
            step++;
        } else if (step == 6 && player.getMainHandItem().isEmpty()) {
            Dropz.LOGGER.info("DROPZ NORMAL INPUT SMOKE PASS: immediate drop, held-repeat drops, and vanilla entire-stack action");
            step++;
        }
        return step == 7;
    }
}
