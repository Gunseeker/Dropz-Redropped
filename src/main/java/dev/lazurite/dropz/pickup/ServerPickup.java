package dev.lazurite.dropz.pickup;

import dev.lazurite.dropz.util.Config;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class ServerPickup {
    private static final Map<UUID, PickupMode> PREFERENCES = new HashMap<>();
    private static final Map<UUID, Long> LAST_CLICK = new HashMap<>();
    private static final ThreadLocal<Click> CLICK = new ThreadLocal<>();

    private ServerPickup() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ServerPickup::logout);
    }

    public static void setPreference(ServerPlayer player, PickupMode mode) {
        PREFERENCES.put(player.getUUID(), mode);
    }

    private static PickupMode mode(Player player) {
        return Config.gameplay().allowPersonalPickupModes()
                ? PREFERENCES.getOrDefault(player.getUUID(), PickupMode.AUTOMATIC) : PickupMode.AUTOMATIC;
    }

    public static boolean allowsTouch(ItemEntity item, Player player) {
        var click = CLICK.get();
        return click != null && click.item() == item && click.player() == player || mode(player).allowsTouch(player.isShiftKeyDown());
    }

    public static void request(ServerPlayer player, int itemId) {
        if (!mode(player).allowsUse(player.isShiftKeyDown()) || !player.isAlive() || player.isSpectator()
                || player.containerMenu != player.inventoryMenu) {
            return;
        }
        long tick = player.serverLevel().getGameTime();
        var previous = LAST_CLICK.put(player.getUUID(), tick);
        if (previous != null && previous == tick) {
            return;
        }
        var hit = ItemTargeting.find(player);
        if (hit == null || hit.item().getId() != itemId) {
            return;
        }
        var item = hit.item();
        if (item.hasPickUpDelay() || item.getTarget() != null && !item.getTarget().equals(player.getUUID())) {
            return;
        }
        CLICK.set(new Click(item, player));
        try {
            item.playerTouch(player);
        } finally {
            CLICK.remove();
        }
    }

    private static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        var id = event.getEntity().getUUID();
        PREFERENCES.remove(id);
        LAST_CLICK.remove(id);
    }

    private record Click(ItemEntity item, Player player) {}
}
