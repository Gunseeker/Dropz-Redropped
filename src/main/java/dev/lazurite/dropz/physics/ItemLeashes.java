package dev.lazurite.dropz.physics;

import dev.lazurite.dropz.util.Config;
import dev.lazurite.rayon.api.EntityPhysicsElement;
import dev.lazurite.rayon.api.SpringTether;
import net.minecraft.network.protocol.game.ClientboundSetEntityLinkPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;

public final class ItemLeashes {
    private static final double SLACK_SQUARED = 3.5 * 3.5;
    private static final double BREAK_SQUARED = 10 * 10;

    private ItemLeashes() {}

    public interface Holder extends Leashable {
        boolean dropz$leadRecoverable();
        void dropz$leadRecoverable(boolean value);
    }

    public static boolean restricted(ItemEntity item) {
        return ((Holder) item).getLeashData() != null;
    }

    public static boolean wantsUse(Player player, ItemEntity item, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        return restricted(item) ? player.isShiftKeyDown() && stack.isEmpty() : stack.is(Items.LEAD);
    }

    public static void interact(Player player, ItemEntity item, InteractionHand hand) {
        if (!Config.gameplay().extensions().itemLeashing() || !wantsUse(player, item, hand)) return;
        var holder = (Holder) item;
        if (restricted(item)) {
            var target = holder.getLeashHolder();
            if (target == player || target instanceof LeashFenceKnotEntity) detach(item);
        } else {
            boolean recover = !player.hasInfiniteMaterials();
            holder.dropz$leadRecoverable(recover);
            holder.setLeashedTo(player, true);
            if (recover) player.getItemInHand(hand).shrink(1);
        }
    }

    public static void detach(ItemEntity item) {
        var leash = (Holder) item;
        if (leash.getLeashData() == null || !(item.level() instanceof ServerLevel level)) return;
        boolean recover = leash.dropz$leadRecoverable();
        leash.setLeashData(null);
        leash.dropz$leadRecoverable(false);
        level.getChunkSource().broadcast(item, new ClientboundSetEntityLinkPacket(item, null));
        if (recover) item.spawnAtLocation(Items.LEAD);
    }

    public static void tick(ItemEntity item, ServerLevel level) {
        var leash = (Holder) item;
        var data = leash.getLeashData();
        if (data == null) return;
        if (!Config.gameplay().extensions().itemLeashing()) {
            detach(item);
            return;
        }
        Entity anchor = leash.getLeashHolder();
        if (anchor == null && data.delayedLeashInfo != null) {
            anchor = data.delayedLeashInfo.map(level::getEntity, pos ->
                    level.hasChunkAt(pos) && level.getBlockState(pos).is(BlockTags.FENCES)
                            ? LeashFenceKnotEntity.getOrCreateKnot(level, pos) : null);
            if (anchor != null) {
                leash.setLeashedTo(anchor, true);
            } else if (item.tickCount > 100) {
                detach(item);
            }
        }
        if (anchor == null) return;
        double distance = item.distanceToSqr(anchor);
        if (!anchor.isAlive() || anchor.level() != level || distance > BREAK_SQUARED) {
            detach(item);
            return;
        }
        if (distance > SLACK_SQUARED) {
            var body = EntityPhysicsElement.get(item).getRigidBody();
            if (body == null || !body.isInWorld()) return;
            var point = anchor.position().add(0, anchor instanceof Player ? 0.8 : 0, 0);
            var velocity = anchor.getDeltaMovement().scale(20);
            body.getSpace().updateEntityBody(body, live -> SpringTether.pull(live, point, velocity, 3.5f, 0.05f));
        }
    }
}
