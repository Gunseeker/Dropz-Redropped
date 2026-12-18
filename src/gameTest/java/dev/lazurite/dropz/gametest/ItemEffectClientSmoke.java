package dev.lazurite.dropz.gametest;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.lazurite.dropz.Dropz;
import dev.lazurite.dropz.effect.ItemEffectAccess;
import dev.lazurite.dropz.physics.EmbeddedArrows;
import dev.lazurite.rayon.impl.Rayon;
import dev.lazurite.rayon.impl.model.ClientModelCapture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.world.entity.item.ItemEntity;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

import java.util.function.Consumer;

final class ItemEffectClientSmoke {
    private boolean started;
    private boolean complete;
    private boolean looking;
    private boolean invisibleOnly;
    private int observedPixels;
    private int inspectedFrames;
    private int itemId = -1;
    private float yaw;
    private float pitch;
    private final Consumer<RenderLevelStageEvent> observe = this::afterWorldOutline;

    boolean tick(Minecraft client) {
        if (complete) return true;
        var server = client.getSingleplayerServer();
        if (!started) {
            started = true;
            NeoForge.EVENT_BUS.addListener(observe);
            if (server != null) {
                var id = client.player.getUUID();
                server.execute(() -> ItemEffectRenderFixture.spawn(server.getPlayerList().getPlayer(id)));
            }
        }
        if (itemId == -1) {
            var found = client.level.getEntitiesOfClass(ItemEntity.class, client.player.getBoundingBox().inflate(12),
                    item -> item.getItem().getHoverName().getString().equals(ItemEffectRenderFixture.NAME));
            if (!found.isEmpty()) itemId = found.getFirst().getId();
        }
        if (!(client.level.getEntity(itemId) instanceof ItemEntity item) || !Rayon.isSimulated(item)) return false;
        var access = (ItemEffectAccess) item;
        var body = MaterialGameTests.body(item);
        if (item.isInvisible() && client.shouldEntityAppearGlowing(item) && body.getSlowFallingResistance() > 0) {
            if (access.dropz$getEffectParticle() == null) {
                throw new IllegalStateException("Tracking omitted visible effect particles");
            }
            if (body.getMass() != 1.25f || !(((net.minecraft.world.entity.Leashable) item).getLeashHolder()
                    instanceof net.minecraft.world.entity.decoration.LeashFenceKnotEntity)) return false;
            var arrows = EmbeddedArrows.get(item);
            if (arrows == null || !arrows.getFirst().stack().is(net.minecraft.world.item.Items.SPECTRAL_ARROW)) return false;
            if (!item.shouldRenderAtSqrDistance(16) || item.shouldRenderAtSqrDistance(128 * 128)) {
                throw new IllegalStateException("Embedded-arrow host ignored nearby or distant render bounds");
            }
            if (observedPixels == 0) focus(client, item);
            else restoreAim(client);
        } else if (observedPixels > 0 && item.isInvisible() && !client.shouldEntityAppearGlowing(item) && !invisibleOnly) {
            focus(client, item);
        } else if (invisibleOnly && !item.isInvisible() && !client.shouldEntityAppearGlowing(item) && body.getSlowFallingResistance() == 0) {
            restoreAim(client);
            var renderer = client.getEntityRenderDispatcher().getRenderer(item);
            var visible = ClientModelCapture.capture(buffers -> renderer.render(item, 0, 1, new PoseStack(), buffers, LightTexture.FULL_BRIGHT));
            if (access.dropz$getEffectParticle() != null || visible == null || visible.quads().isEmpty()) {
                throw new IllegalStateException("Expiry did not restore the model and stop particles");
            }
            complete = true;
            NeoForge.EVENT_BUS.unregister(observe);
            if (server != null) {
                var player = client.player.getUUID();
                server.execute(() -> {
                    var matching = server.getPlayerList().getPlayer(player).serverLevel().getEntity(itemId);
                    if (matching != null) matching.discard();
                });
            }
            Dropz.LOGGER.info("DROPZ EFFECT CLIENT PASS: {} outline framebuffer pixels for an invisible item with an embedded spectral arrow after world post-processing, invisibility-only mask cleared, model and particles restored",
                    observedPixels);
        } else if (invisibleOnly) {
            restoreAim(client);
        } else if (!item.isInvisible() && !client.shouldEntityAppearGlowing(item) && inspectedFrames > 5) {
            throw new IllegalStateException("World outline probe failed: " + observedPixels + " pixels in " + inspectedFrames + " frames");
        }
        return complete;
    }

    private void focus(Minecraft client, ItemEntity item) {
        if (!looking) {
            yaw = client.player.getYRot();
            pitch = client.player.getXRot();
            looking = true;
        }
        client.player.lookAt(EntityAnchorArgument.Anchor.EYES, item.getBoundingBox().getCenter());
        client.player.yRotO = client.player.getYRot();
        client.player.xRotO = client.player.getXRot();
    }

    private void restoreAim(Minecraft client) {
        if (looking) {
            client.player.setYRot(yaw);
            client.player.setXRot(pitch);
            looking = false;
        }
    }

    private void afterWorldOutline(RenderLevelStageEvent event) {
        if (!looking || event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) return;
        var client = Minecraft.getInstance();
        if (!(client.level.getEntity(itemId) instanceof ItemEntity item) || !item.isInvisible()) return;
        var outline = event.getLevelRenderer().entityTarget();
        if (outline == null) return;
        int side = 96;
        if (outline.width < side || outline.height < side) return;
        int previous = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int count = 0;
        try (var stack = MemoryStack.stackPush()) {
            var pixels = stack.malloc(side * side * 4);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, outline.frameBufferId);
            GL11.glReadPixels((outline.width - side) / 2, (outline.height - side) / 2,
                    side, side, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
            for (int i = 3; i < pixels.capacity(); i += 4) {
                if (Byte.toUnsignedInt(pixels.get(i)) > 15) count++;
            }
        } finally {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previous);
        }
        inspectedFrames++;
        if (client.shouldEntityAppearGlowing(item)) {
            observedPixels = Math.max(count, observedPixels);
        } else if (observedPixels > 0 && count == 0) {
            invisibleOnly = true;
        }
    }
}
