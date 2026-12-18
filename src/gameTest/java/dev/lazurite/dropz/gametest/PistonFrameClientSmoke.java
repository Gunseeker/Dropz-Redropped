package dev.lazurite.dropz.gametest;

import com.jme3.bounding.BoundingBox;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.lazurite.dropz.Dropz;
import dev.lazurite.rayon.api.EntityPhysicsElement;
import dev.lazurite.rayon.impl.Rayon;
import dev.lazurite.rayon.impl.model.ClientModelCapture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonMovingBlockEntity;

import java.util.List;

/** Compares the rendered item bounds against vanilla's animated piston payload. */
final class PistonFrameClientSmoke {
    private final List<Probe> probes = List.of(new Probe(Direction.UP), new Probe(Direction.EAST));
    private volatile PistonRenderFixture fixture;
    private int frameLimit;
    private boolean started;
    private boolean complete;

    boolean tick(Minecraft client) {
        if (complete) {
            return true;
        }
        var server = client.getSingleplayerServer();
        var playerId = client.player.getUUID();
        if (!started) {
            started = true;
            frameLimit = client.options.framerateLimit().get();
            client.options.framerateLimit().set(30);
            if (server != null) {
                server.execute(() -> {
                    var player = server.getPlayerList().getPlayer(playerId);
                    fixture = new PistonRenderFixture(player.serverLevel(), player.blockPosition().offset(-6, 2, -4));
                });
            }
        }
        if (server != null && fixture != null) {
            server.execute(() -> fixture.extendWhenSettled(server.getPlayerList().getPlayer(playerId).serverLevel()));
        }
        probes.forEach(probe -> probe.tick(client));
        if (probes.stream().allMatch(probe -> probe.complete)) {
            complete = true;
            client.options.framerateLimit().set(frameLimit);
            if (server != null) {
                server.execute(() -> fixture.remove(server.getPlayerList().getPlayer(playerId).serverLevel()));
            }
        }
        return complete;
    }

    private static final class Probe {
        private final Direction direction;
        private ItemEntity item;
        private BlockPos destination;
        private int attempts;
        private int samples;
        private int afterExtension;
        private double maxUnalignedGap;
        private double maxAlignedGap;
        private boolean complete;

        private Probe(Direction direction) {
            this.direction = direction;
        }

        private double renderedNearFace(Minecraft client, float partial) {
            var pose = new PoseStack();
            // Reproduce the translation supplied by LevelRenderer, relative to the test block.
            pose.translate(Mth.lerp(partial, item.xOld, item.getX()) - destination.getX(),
                    Mth.lerp(partial, item.yOld, item.getY()) - destination.getY(),
                    Mth.lerp(partial, item.zOld, item.getZ()) - destination.getZ());
            var renderer = client.getEntityRenderDispatcher().getRenderer(item);
            var rendered = ClientModelCapture.capture(buffers -> renderer.render(item, 0, partial, pose, buffers, LightTexture.FULL_BRIGHT));
            double near = Double.POSITIVE_INFINITY;
            if (rendered != null) {
                for (var quad : rendered.quads()) {
                    for (var vertex : quad.getPoints()) {
                        near = Math.min(near, direction == Direction.UP ? vertex.y : vertex.x);
                    }
                }
            }
            if (!Double.isFinite(near)) {
                throw new IllegalStateException("The piston probe submitted no ground model vertices");
            }
            return near + (direction == Direction.UP ? destination.getY() : destination.getX());
        }

        void tick(Minecraft client) {
            if (complete) {
                return;
            }
            if (item == null || item.isRemoved()) {
                var name = PistonRenderFixture.NAME + direction.getName();
                item = client.level.getEntitiesOfClass(ItemEntity.class, client.player.getBoundingBox().inflate(14),
                        probe -> probe.getItem().getHoverName().getString().equals(name) && Rayon.isSimulated(probe))
                        .stream().findFirst().orElse(null);
                if (item == null) {
                    return;
                }
                destination = item.blockPosition();
                attempts++;
                samples = 0;
                afterExtension = 0;
                maxUnalignedGap = 0;
                maxAlignedGap = 0;
            }
            var body = EntityPhysicsElement.get(item).getRigidBody();
            if (client.level.getBlockEntity(destination) instanceof PistonMovingBlockEntity piston && piston.isExtending()) {
                for (float partial : new float[]{0.15f, 0.45f, 0.85f}) {
                    var rotation = body.getFrame().getRotation(new Quaternion(), partial);
                    var point = body.getFrame().getLocation(new Vector3f(), partial);
                    var bounds = body.getCollisionShape().boundingBox(point, rotation, new BoundingBox());
                    var minimum = bounds.getMin(new Vector3f());
                    double front = direction == Direction.UP ? destination.getY() + 1 + piston.getYOff(partial)
                            : destination.getX() + 1 + piston.getXOff(partial);
                    double gap = front - (direction == Direction.UP ? minimum.y : minimum.x);
                    maxUnalignedGap = Math.max(maxUnalignedGap, gap);
                    maxAlignedGap = Math.max(maxAlignedGap, front - renderedNearFace(client, partial));
                    samples++;
                }
            } else if (client.level.getBlockState(destination).is(Blocks.STONE) && ++afterExtension > 12) {
                double finalPosition = direction == Direction.UP ? item.getY() - destination.getY() : item.getX() - destination.getX();
                if (samples == 0 && attempts < PistonRenderFixture.MAX_ATTEMPTS) {
                    return;
                }
                if (samples < 3 || maxAlignedGap > 0.13 || finalPosition < 0.93) {
                    throw new IllegalStateException(direction + " piston render attempt " + attempts + ", samples=" + samples + ", penetration before="
                            + maxUnalignedGap + ", after=" + maxAlignedGap + ", final relative position=" + finalPosition);
                }
                complete = true;
                Dropz.LOGGER.info("DROPZ PISTON RENDER PASS ({} {}, 30 FPS cap): {} samples, maximum unaligned penetration {}, aligned {}",
                        client.hasSingleplayerServer() ? "integrated" : "loopback", direction, samples, maxUnalignedGap, maxAlignedGap);
            }
        }
    }
}
