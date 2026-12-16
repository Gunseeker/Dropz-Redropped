package dev.lazurite.dropz.throwing;

import com.mojang.blaze3d.platform.InputConstants;
import dev.lazurite.dropz.network.DropzNetwork;
import dev.lazurite.dropz.network.DropzNetwork.ThrowAction;
import dev.lazurite.dropz.util.ClientConfig;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

public final class ClientThrowing {
    private static Charge charge;
    private static int sequence;
    private static int level;
    private static boolean consumedHold;
    private static int normalHoldTicks;

    private ClientThrowing() {}

    public static void register() {
        DropzNetwork.onChargeLevel(ClientThrowing::receiveLevel);
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(ClientThrowing::tick);
        bus.addListener(ClientThrowing::logout);
    }

    /** Called only for a real click consumed from Minecraft's drop mapping. */
    public static boolean handleDropClick(Minecraft client) {
        if (charge != null || consumedHold || normalHoldTicks != 0) {
            return true;
        }
        var rules = DropzNetwork.serverRules();
        var player = client.player;
        var connection = client.getConnection();
        if (rules == null || connection == null || !connection.hasChannel(ThrowAction.TYPE)
                || player == null || client.level == null || !player.isAlive() || player.isSpectator()
                || client.screen != null || client.getOverlay() != null) {
            return false;
        }
        boolean sneaking = client.options.keyShift.isDown() && rules.enableSneakingThrows();
        if (!sneaking) {
            // The first click uses vanilla's immediate drop. Drive repeats at a
            // consistent game-tick cadence for keyboard and mouse bindings.
            normalHoldTicks = client.options.keyDrop.isDown() ? 1 : 0;
            return false;
        }

        consumedHold = true;
        if (!rules.canCharge()) {
            return false;
        }
        if (!player.getMainHandItem().isEmpty()) {
            sequence = sequence == Integer.MAX_VALUE ? 1 : sequence + 1;
            charge = new Charge(client.level, player, player.getInventory().selected, player.getMainHandItem().copy(),
                    rules.chargeTickInterval(), sequence);
            charge.wholeStack = Screen.hasControlDown();
            setLevel(client, 1);
        }
        return true;
    }

    private static void tick(ClientTickEvent.Post event) {
        var client = Minecraft.getInstance();
        boolean keyDown = client.options.keyDrop.isDown();
        if (charge != null) {
            var active = charge;
            if (!valid(client, active)) {
                cancel(client);
            } else {
                // Client tick post follows LocalPlayer's sneak and selected-slot packets.
                if (!active.started) {
                    active.started = true;
                    send(active, ThrowAction.Action.BEGIN, false, 0);
                }
                active.wholeStack |= Screen.hasControlDown();
                if (!keyDown) {
                    send(active, ThrowAction.Action.RELEASE, active.wholeStack, level);
                    clearCharge();
                }
            }
        }
        var player = client.player;
        var rules = DropzNetwork.serverRules();
        if (normalHoldTicks != 0 && (!keyDown || player == null || rules == null || !client.isWindowActive()
                || player.isSpectator() || !player.isAlive() || client.screen != null || client.getOverlay() != null
                || client.options.keyShift.isDown() && rules.enableSneakingThrows())) {
            normalHoldTicks = 0;
            consumedHold = keyDown;
        }
        if (normalHoldTicks != 0 && ++normalHoldTicks >= 9) {
            normalHoldTicks = 5;
            if (player.drop(Screen.hasControlDown())) {
                player.swing(InteractionHand.MAIN_HAND);
            }
        }
        if (!keyDown && !isDropPressed(client)) {
            consumedHold = false;
        }
    }

    private static boolean isDropPressed(Minecraft client) {
        var key = client.options.keyDrop.getKey();
        long window = client.getWindow().getWindow();
        if (key.getType() == InputConstants.Type.MOUSE) {
            return GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
        }
        if (key.getType() == InputConstants.Type.KEYSYM && key.getValue() != GLFW.GLFW_KEY_UNKNOWN) {
            return InputConstants.isKeyDown(window, key.getValue());
        }
        return client.options.keyDrop.isDown();
    }

    private static boolean valid(Minecraft client, Charge active) {
        var rules = DropzNetwork.serverRules();
        return rules != null && rules.canCharge() && rules.chargeTickInterval() == active.interval && client.isWindowActive() && client.screen == null && client.getOverlay() == null
                && client.level == active.world && client.player == active.player && active.player.isAlive()
                && !active.player.isSpectator() && client.options.keyShift.isDown()
                && active.player.getInventory().selected == active.slot && ItemStack.matches(active.stack, active.player.getMainHandItem());
    }

    private static void receiveLevel(DropzNetwork.ChargeLevel update) {
        if (charge != null && charge.sequence == update.sequence() && update.level() > level
                && update.level() <= ThrowStrength.LEVELS) {
            setLevel(Minecraft.getInstance(), update.level());
        }
    }

    private static void setLevel(Minecraft client, int next) {
        if (next != level && ClientConfig.preferences().playChargeSounds()) {
            float pitch = 0.79f + 0.115f * (next - 1);
            float volume = next == ThrowStrength.LEVELS ? 0.24f : 0.16f;
            client.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.STONE_BUTTON_CLICK_ON, pitch, volume));
        }
        level = next;
    }

    public static int level() {
        return level;
    }

    public static void cancel(Minecraft client) {
        if (charge != null && charge.started && client.getConnection() != null
                && client.getConnection().hasChannel(ThrowAction.TYPE)) {
            send(charge, ThrowAction.Action.CANCEL, false, 0);
        }
        clearCharge();
        if (normalHoldTicks != 0) {
            normalHoldTicks = 0;
            consumedHold = isDropPressed(client);
        }
    }

    private static void send(Charge active, ThrowAction.Action action, boolean wholeStack, int selectedLevel) {
        PacketDistributor.sendToServer(new ThrowAction(action, active.sequence, active.slot, wholeStack, selectedLevel));
    }

    private static void clearCharge() {
        charge = null;
        level = 0;
    }

    private static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clearCharge();
        consumedHold = false;
        normalHoldTicks = 0;
        DropzNetwork.clearServerRules();
    }

    private static final class Charge {
        private final ClientLevel world;
        private final LocalPlayer player;
        private final int slot;
        private final ItemStack stack;
        private final int interval;
        private final int sequence;
        private boolean started;
        private boolean wholeStack;

        private Charge(ClientLevel world, LocalPlayer player, int slot, ItemStack stack, int interval, int sequence) {
            this.world = world;
            this.player = player;
            this.slot = slot;
            this.stack = stack;
            this.interval = interval;
            this.sequence = sequence;
        }
    }
}
