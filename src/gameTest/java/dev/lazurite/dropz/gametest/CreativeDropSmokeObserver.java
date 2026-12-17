package dev.lazurite.dropz.gametest;

import dev.lazurite.dropz.Dropz;
import dev.lazurite.rayon.api.EntityPhysicsElement;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;

final class CreativeDropSmokeObserver {
    static final String NAME = "Dropz Creative Smoke ";
    private final List<ItemEntity> equipment = new ArrayList<>();
    private long lastToss;
    private boolean reported;

    static void register() {
        var observer = new CreativeDropSmokeObserver();
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(observer::login);
        bus.addListener(observer::toss);
        bus.addListener(observer::tick);
    }

    private void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            player.server.getPlayerList().op(player.getGameProfile());
        }
    }

    private void toss(ItemTossEvent event) {
        // The integrated process also receives local preview tosses, which never join the server world.
        if (!(event.getPlayer() instanceof ServerPlayer)) {
            return;
        }
        var item = event.getEntity();
        var name = item.getItem().get(DataComponents.CUSTOM_NAME);
        if (name == null || !name.getString().startsWith(NAME)) {
            return;
        }
        item.addTag("dropz_creative_smoke");
        item.setNeverPickUp();
        if (item.getItem().getMaxStackSize() == 1) {
            equipment.add(item);
            lastToss = item.level().getGameTime();
        }
    }

    private void tick(ServerTickEvent.Post event) {
        if (!reported && !equipment.isEmpty() && equipment.getFirst().level().getGameTime() - lastToss >= 100) {
            for (var item : equipment) {
                if (!item.isAlive() || !EntityPhysicsElement.get(item).getRigidBody().isInWorld()) {
                    throw new IllegalStateException("Creative equipment lost its entity or physics body: " + item.getRemovalReason());
                }
            }
            reported = true;
            Dropz.LOGGER.info("DROPZ CREATIVE SERVER PASS: {} equipment entities and bodies retained for 100 ticks", equipment.size());
        }
    }
}
