package dev.lazurite.dropz.pickup;

import dev.lazurite.dropz.network.DropzNetwork;
import dev.lazurite.dropz.physics.ItemLeashes;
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
        bus.addListener(ClientPickup::physicalAction);
        bus.addListener(ClientPickup::use);
        bus.addListener(ClientPickup::logout);
    }

    private static void tick(ClientTickEvent.Post event) {
        var connection = Minecraft.getInstance().getConnection();
        var preference = ClientConfig.preferences().pickupMode();
        if (connection == null || sent == preference) {
            return;
        }
        if (connection.hasChannel(DropzNetwork.PickupPreference.TYPE)) {
            PacketDistributor.sendToServer(new DropzNetwork.PickupPreference(preference));
            sent = preference;
        } else if (connection.hasChannel(DropzNetwork.LegacyPickupPreference.TYPE)) {
            PacketDistributor.sendToServer(new DropzNetwork.LegacyPickupPreference(preference.forLegacyServer()));
            sent = preference;
        }
    }

    private static void physicalAction(InputEvent.InteractionKeyMappingTriggered event) {
        var client = Minecraft.getInstance();
        var player = client.player;
        var connection = client.getConnection();
        if (player == null || player.isSpectator() || connection == null
                || !connection.hasChannel(DropzNetwork.PhysicalAction.TYPE)) return;
        var rules = DropzNetwork.extensionRules();
        boolean attack = event.getKeyMapping() == client.options.keyAttack && rules.itemPunching();
        boolean use = event.isUseItem() && rules.itemLeashing();
        if (!attack && !use) return;
        var hit = ItemTargeting.find(player);
        if (hit == null || client.hitResult instanceof EntityHitResult vanilla
                && vanilla.getEntity() != hit.item() && vanilla.getLocation().distanceToSqr(player.getEyePosition()) < hit.distanceSquared()) return;
        var hand = event.getHand();
        if (use && !ItemLeashes.wantsUse(player, hit.item(), hand)) {
            if (hand != InteractionHand.MAIN_HAND || !ItemLeashes.wantsUse(player, hit.item(), InteractionHand.OFF_HAND)) return;
            hand = InteractionHand.OFF_HAND;
        }
        var action = attack ? DropzNetwork.PhysicalAction.Action.PUNCH : DropzNetwork.PhysicalAction.Action.LEASH;
        event.setCanceled(true);
        event.setSwingHand(attack);
        PacketDistributor.sendToServer(new DropzNetwork.PhysicalAction(action, hit.item().getId(), hand));
    }

    private static void use(InputEvent.InteractionKeyMappingTriggered event) {
        var rules = DropzNetwork.serverRules();
        if (!event.isUseItem() || event.getHand() != InteractionHand.MAIN_HAND || rules == null
                || !rules.allowPersonalPickupModes()) {
            return;
        }
        var client = Minecraft.getInstance();
        var player = client.player;
        var connection = client.getConnection();
        if (event.getKeyMapping() != client.options.keyUse || player == null || player.isSpectator()
                || connection == null || !connection.hasChannel(DropzNetwork.PickupRequest.TYPE)) {
            return;
        }
        var mode = ClientConfig.preferences().pickupMode();
        if (!connection.hasChannel(DropzNetwork.PickupPreference.TYPE)) {
            mode = mode.forLegacyServer();
        }
        if (!mode.allowsUse(player.isShiftKeyDown())) {
            return;
        }
        var itemHit = ItemTargeting.find(player);
        if (itemHit == null || ItemLeashes.restricted(itemHit.item()) || client.hitResult instanceof EntityHitResult entityHit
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
