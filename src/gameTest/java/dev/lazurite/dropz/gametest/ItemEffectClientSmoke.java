package dev.lazurite.dropz.gametest;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.lazurite.dropz.Dropz;
import dev.lazurite.dropz.effect.ItemEffectAccess;
import dev.lazurite.dropz.effect.ItemEffects;
import dev.lazurite.rayon.impl.Rayon;
import dev.lazurite.rayon.impl.model.ClientModelCapture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.OutlineBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.item.ItemEntity;

final class ItemEffectClientSmoke {
    private boolean started;
    private boolean observed;
    private boolean complete;
    private int itemId = -1;

    boolean tick(Minecraft client) {
        if (complete) return true;
        var server = client.getSingleplayerServer();
        if (!started) {
            started = true;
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
        var renderer = client.getEntityRenderDispatcher().getRenderer(item);
        var body = MaterialGameTests.body(item);
        if (!observed && item.isInvisible() && client.shouldEntityAppearGlowing(item) && body.getSlowFallingResistance() > 0) {
            if (access.dropz$getEffectParticle() == null) {
                throw new IllegalStateException("Initial tracking flags omitted visible effect particles");
            }
            var hidden = ClientModelCapture.capture(buffers -> renderer.render(item, 0, 1, new PoseStack(), buffers, LightTexture.FULL_BRIGHT));
            var outline = ClientModelCapture.capture(buffers -> {
                var outlineOnly = new OutlineBufferSource(client.renderBuffers().bufferSource()) {
                    @Override
                    public VertexConsumer getBuffer(RenderType type) {
                        if (!type.isOutline()) throw new IllegalStateException("Invisible glowing drop submitted a normal model layer");
                        return buffers.getBuffer(type);
                    }
                };
                renderer.render(item, 0, 1, new PoseStack(), outlineOnly, LightTexture.FULL_BRIGHT);
            });
            if (hidden != null || outline == null || outline.quads().isEmpty()) {
                throw new IllegalStateException("Invisible glowing drop did not submit only its outline");
            }
            observed = true;
        } else if (observed && !item.isInvisible() && !client.shouldEntityAppearGlowing(item) && body.getSlowFallingResistance() == 0) {
            var visible = ClientModelCapture.capture(buffers -> renderer.render(item, 0, 1, new PoseStack(), buffers, LightTexture.FULL_BRIGHT));
            if (access.dropz$getEffectParticle() != null || visible == null || visible.quads().isEmpty()) {
                throw new IllegalStateException("Effect expiry did not restore the model and stop particles");
            }
            complete = true;
            if (server != null) {
                int id = item.getId();
                var player = client.player.getUUID();
                server.execute(() -> {
                    var matching = server.getPlayerList().getPlayer(player).serverLevel().getEntity(id);
                    if (matching != null) matching.discard();
                });
            }
            Dropz.LOGGER.info("DROPZ EFFECT CLIENT PASS: pre-tracking effects synchronized, outline-only vertices submitted, model and particle state restored");
        }
        return complete;
    }
}
