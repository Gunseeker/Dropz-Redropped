package dev.lazurite.dropz.gametest;

import com.jme3.math.Vector3f;
import dev.lazurite.dropz.Dropz;
import dev.lazurite.rayon.api.EntityPhysicsElement;
import dev.lazurite.rayon.impl.Rayon;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** Gives the server a shelf whose collision is temporarily absent on the client. */
final class RestingDropClientSmoke {
    private volatile Fixture fixture;
    private volatile Pose serverPose;
    private boolean started;
    private boolean supportRemoved;
    private boolean completed;
    private int restingTicks;
    private int checkedTicks;

    boolean tick(Minecraft client) {
        if (completed) {
            return true;
        }
        var server = client.getSingleplayerServer();
        var playerId = client.player.getUUID();
        if (!started) {
            started = true;
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(playerId);
                var level = player.serverLevel();
                var shelf = player.blockPosition().offset(5, 3, -3);
                while (!level.isEmptyBlock(shelf)) {
                    shelf = shelf.above();
                }
                level.setBlock(shelf, Blocks.STONE.defaultBlockState(), 0);
                var item = new ItemEntity(level, shelf.getX() + 0.5, shelf.getY() + 2.5, shelf.getZ() + 0.5,
                        new ItemStack(Items.NETHERITE_SWORD), 0, 0, 0);
                item.setNeverPickUp();
                if (!level.addFreshEntity(item)) {
                    throw new IllegalStateException("Could not spawn the sleeping-drop probe");
                }
                fixture = new Fixture(item.getId(), shelf);
            });
            return false;
        }
        var probe = fixture;
        if (probe == null) {
            return false;
        }
        server.execute(() -> {
            var level = server.getPlayerList().getPlayer(playerId).serverLevel();
            var entity = level.getEntity(probe.id());
            if (Rayon.isSimulated(entity)) {
                var body = EntityPhysicsElement.get(entity).getRigidBody();
                serverPose = new Pose(body.getFrame().getLocation(new Vector3f(), 1), body.isActive());
            }
        });
        var pose = serverPose;
        if (pose == null || !(client.level.getEntity(probe.id()) instanceof ItemEntity item) || !Rayon.isSimulated(item)) {
            return false;
        }
        var body = EntityPhysicsElement.get(item).getRigidBody();
        var localPose = body.getFrame().getLocation(new Vector3f(), 1);
        if (supportRemoved) {
            if (pose.active() && localPose.y < probe.shelf().getY() + 0.35f
                    && localPose.distance(pose.position()) < 0.22f) {
                server.execute(() -> {
                    var entity = server.getPlayerList().getPlayer(playerId).serverLevel().getEntity(probe.id());
                    if (entity != null) {
                        entity.discard();
                    }
                });
                completed = true;
                Dropz.LOGGER.info("DROPZ RESTING SNAPSHOT PASS: client stayed at the resting pose with an absent local shelf and resumed motion");
                return true;
            }
            return false;
        }
        if (!client.level.getBlockState(probe.shelf()).isAir()) {
            throw new IllegalStateException("Sleeping-drop probe must lack the shelf on the client");
        }
        if (!pose.active() && pose.position().y > probe.shelf().getY() + 0.9f) {
            if (!body.isActive() && localPose.distance(pose.position()) < 0.12f) {
                restingTicks++;
                if (restingTicks == 25) {
                    supportRemoved = true;
                    server.execute(() -> server.getPlayerList().getPlayer(playerId).serverLevel()
                            .setBlock(probe.shelf(), Blocks.AIR.defaultBlockState(), 0));
                }
            } else {
                restingTicks = 0;
            }
            if (++checkedTicks > 65) {
                throw new IllegalStateException("Client diverged from the settled sword: server=" + pose.position()
                        + ", client=" + localPose + ", client active=" + body.isActive());
            }
        }
        return false;
    }

    private record Fixture(int id, BlockPos shelf) {}
    private record Pose(Vector3f position, boolean active) {}
}
