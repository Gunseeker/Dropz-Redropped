package dev.lazurite.dropz.pickup;

import dev.lazurite.dropz.network.DropzNetwork;
import dev.lazurite.dropz.util.ClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

public final class ClientPickup {
    private static PickupMode sent;

    private ClientPickup() {}

    public static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(ClientPickup::tick);
        bus.addListener(ClientPickup::use);
        bus.addListener(ClientPickup::logout);
    }

    private static void tick(ClientTickEvent.Post event) {
        var connection = Minecraft.getInstance().getConnection();
        var preference = ClientConfig.preferences().pickupMode();
        if (connection != null && connection.hasChannel(DropzNetwork.PickupPreference.TYPE) && sent != preference) {
            PacketDistributor.sendToServer(new DropzNetwork.PickupPreference(preference));
            sent = preference;
        }
    }

    private static void use(InputEvent.InteractionKeyMappingTriggered event) {
        var rules = DropzNetwork.serverRules();
        if (!event.isUseItem() || event.getHand() != InteractionHand.MAIN_HAND || rules == null
                || !rules.allowPersonalPickupModes() || !ClientConfig.preferences().pickupMode().allowsUse()) {
            return;
        }
        var client = Minecraft.getInstance();
        var player = client.player;
        var connection = client.getConnection();
        if (event.getKeyMapping() != client.options.keyUse || player == null || player.isSpectator()
                || connection == null || !connection.hasChannel(DropzNetwork.PickupRequest.TYPE)) {
            return;
        }
        var itemHit = ItemTargeting.find(player);
        if (itemHit == null || client.hitResult instanceof EntityHitResult entityHit
                && entityHit.getLocation().distanceToSqr(player.getEyePosition()) < itemHit.distanceSquared()) {
            return;
        }
        event.setCanceled(true);
        event.setSwingHand(false);
        PacketDistributor.sendToServer(new DropzNetwork.PickupRequest(itemHit.item().getId()));
    }

    private static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        sent = null;
    }
}
