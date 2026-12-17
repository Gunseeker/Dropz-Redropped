package dev.lazurite.dropz.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.lazurite.dropz.physics.EmbeddedArrows;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.Items;

/** Reuses vanilla arrow renderers with unregistered, unticked render surrogates. */
public final class EmbeddedArrowRendering {
    private static ClientLevel level;
    private static AbstractArrow normal;
    private static AbstractArrow tipped;
    private static AbstractArrow spectral;

    private EmbeddedArrowRendering() {}

    public static void clear() {
        normal = tipped = spectral = null;
        level = null;
    }

    public static void render(ItemEntity item, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        var attachments = EmbeddedArrows.get(item);
        if (attachments == null || !(item.level() instanceof ClientLevel scene)) {
            return;
        }
        if (scene != level) {
            clear();
            level = scene;
        }
        for (var attachment : attachments) {
            AbstractArrow model;
            if (attachment.stack().is(Items.SPECTRAL_ARROW)) {
                if (spectral == null) spectral = model(EntityType.SPECTRAL_ARROW.create(level));
                model = spectral;
            } else if (attachment.stack().is(Items.TIPPED_ARROW)) {
                if (tipped == null) {
                    var arrow = EntityType.ARROW.create(level);
                    if (arrow != null) arrow.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.GLOWING, 1));
                    tipped = model(arrow);
                }
                model = tipped;
            } else {
                if (normal == null) normal = model(EntityType.ARROW.create(level));
                model = normal;
            }
            if (model == null) continue;
            var contact = attachment.contact();
            var dir = attachment.direction();
            pose.pushPose();
            try {
                // The vanilla mesh tip is 0.225 blocks ahead of its pivot.
                pose.translate(contact.x - dir.x * 0.19, contact.y - dir.y * 0.19, contact.z - dir.z * 0.19);
                pose.mulPose(new org.joml.Quaternionf().rotationTo(1, 0, 0, (float) dir.x, (float) dir.y, (float) dir.z));
                EntityRenderer<? super AbstractArrow> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(model);
                renderer.render(model, 0, partial, pose, buffers, light);
            } finally {
                pose.popPose();
            }
        }
    }

    private static AbstractArrow model(AbstractArrow arrow) {
        if (arrow != null) {
            arrow.setYRot(90);
            arrow.yRotO = 90;
        }
        return arrow;
    }
}
