package dev.lazurite.dropz.throwing;

import dev.lazurite.dropz.network.DropzNetwork;
import dev.lazurite.dropz.util.Config;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.IdentityHashMap;
import java.util.Map;

public final class ServerThrowing {
    private static final Map<ServerPlayer, Charge> CHARGES = new IdentityHashMap<>();
    private static final Map<ServerPlayer, Integer> LAST_SEQUENCE = new IdentityHashMap<>();
    private static final ThreadLocal<Release> RELEASE = new ThreadLocal<>();

    private ServerThrowing() {}

    public static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(ServerThrowing::tick);
        bus.addListener(ServerThrowing::logout);
        bus.addListener(ServerThrowing::changeDimension);
        bus.addListener(ServerThrowing::clonePlayer);
    }

    public static void handle(ServerPlayer player, DropzNetwork.ThrowAction packet) {
        if (packet.sequence() <= 0) {
            return;
        }
        var charge = CHARGES.get(player);
        if (packet.action() == DropzNetwork.ThrowAction.Action.BEGIN) {
            if (charge == null && canCharge(player) && packet.slot() == player.getInventory().selected
                    && packet.sequence() > LAST_SEQUENCE.getOrDefault(player, 0)) {
                LAST_SEQUENCE.put(player, packet.sequence());
                CHARGES.put(player, new Charge(packet.sequence(), player.serverLevel(), packet.slot(),
                        player.getMainHandItem().copy(), player.serverLevel().getGameTime(), Config.gameplay().chargeTickInterval()));
            }
            return;
        }
        if (charge == null || charge.sequence() != packet.sequence()) {
            return;
        }
        CHARGES.remove(player);
        if (packet.action() != DropzNetwork.ThrowAction.Action.RELEASE || !valid(player, charge)) {
            return;
        }
        // The server's clock is an upper bound. A late release must retain the
        // level the client saw, even if newer levels were granted in transit.
        if (packet.level() < 1 || packet.level() > availableLevel(player, charge)) {
            return;
        }
        RELEASE.set(new Release(player, packet.level()));
        try {
            // Uses the same inventory removal, use-item checks, toss event, and
            // statistics path as DROP_ITEM / DROP_ALL_ITEMS.
            if (player.drop(packet.wholeStack())) {
                player.swing(InteractionHand.MAIN_HAND, true);
            }
        } finally {
            RELEASE.remove();
            player.containerMenu.broadcastFullState();
        }
    }

    public static int launchLevel(Player player) {
        var release = RELEASE.get();
        if (release != null && release.player() == player) {
            RELEASE.remove();
            return release.level();
        }
        if (!player.isShiftKeyDown() || !Config.gameplay().enableSneakingThrows()) {
            return 0;
        }
        return Config.gameplay().canCharge() && player instanceof ServerPlayer server && !server.isFakePlayer()
                && server.connection != null && server.connection.hasChannel(DropzNetwork.ThrowAction.TYPE) ? 0 : ThrowStrength.IMMEDIATE_LEVEL;
    }

    public static void cancel(ServerPlayer player) {
        CHARGES.remove(player);
    }

    private static boolean canCharge(ServerPlayer player) {
        return Config.gameplay().canCharge() && player.isAlive() && !player.isSpectator() && player.isShiftKeyDown()
                && player.containerMenu == player.inventoryMenu && !player.getMainHandItem().isEmpty();
    }

    private static boolean valid(ServerPlayer player, Charge charge) {
        return canCharge(player) && Config.gameplay().chargeTickInterval() == charge.interval()
                && player.serverLevel() == charge.level() && player.getInventory().selected == charge.slot()
                && ItemStack.matches(player.getMainHandItem(), charge.stack());
    }

    private static void tick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            var charge = CHARGES.get(player);
            if (charge == null) {
                return;
            }
            if (!valid(player, charge)) {
                cancel(player);
                return;
            }
            int level = availableLevel(player, charge);
            if (level > charge.lastSent && !player.isFakePlayer() && player.connection.hasChannel(DropzNetwork.ChargeLevel.TYPE)) {
                CHARGES.put(player, charge.sent(level));
                PacketDistributor.sendToPlayer(player, new DropzNetwork.ChargeLevel(charge.sequence(), level));
            }
        }
    }

    private static int availableLevel(ServerPlayer player, Charge charge) {
        return ThrowStrength.levelAt(player.serverLevel().getGameTime() - charge.started(), charge.interval());
    }

    private static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            cancel(player);
            LAST_SEQUENCE.remove(player);
        }
    }

    private static void changeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            cancel(player);
        }
    }

    private static void clonePlayer(PlayerEvent.Clone event) {
        if (event.getOriginal() instanceof ServerPlayer player) {
            cancel(player);
            LAST_SEQUENCE.remove(player);
        }
    }

    private record Charge(int sequence, ServerLevel level, int slot, ItemStack stack, long started, int interval, int lastSent) {
        private Charge(int sequence, ServerLevel level, int slot, ItemStack stack, long started, int interval) {
            this(sequence, level, slot, stack, started, interval, 1);
        }

        Charge sent(int levelSent) {
            return new Charge(sequence, level, slot, stack, started, interval, levelSent);
        }
    }
    private record Release(Player player, int level) {}
}
