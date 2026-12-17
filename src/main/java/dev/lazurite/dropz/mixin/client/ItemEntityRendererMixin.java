package dev.lazurite.dropz.mixin.client;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.lazurite.dropz.util.ItemStorage;
import dev.lazurite.dropz.client.ItemEffectRendering;
import dev.lazurite.dropz.client.EmbeddedArrowRendering;
import net.minecraft.client.Minecraft;
import dev.lazurite.rayon.api.EntityPhysicsElement;
import dev.lazurite.rayon.impl.Rayon;
import dev.lazurite.rayon.impl.bullet.math.Convert;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemDisplayContext;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemEntityRenderer.class)
abstract class ItemEntityRendererMixin extends EntityRenderer<ItemEntity> {
    @Shadow @Final private ItemRenderer itemRenderer;

    protected ItemEntityRendererMixin(EntityRendererProvider.Context context) {
        super(context);
    }

    @Inject(method = "render(Lnet/minecraft/world/entity/item/ItemEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"), cancellable = true)
    private void dropz$renderPhysicsItem(ItemEntity item, float yaw, float tickDelta, PoseStack pose,
                                        MultiBufferSource buffers, int light, CallbackInfo callback) {
        boolean invisible = item.isInvisible();
        boolean simulated = Rayon.isSimulated(item);
        if (!simulated) {
            if (invisible) callback.cancel();
            return;
        }
        MultiBufferSource layers = buffers;
        if (invisible) {
            var minecraft = Minecraft.getInstance();
            if (!minecraft.shouldEntityAppearGlowing(item) || !minecraft.levelRenderer.shouldShowEntityOutlines()) {
                callback.cancel();
                return;
            }
            // Shader and render-stage wrappers need not expose the underlying buffer type.
            var outline = minecraft.renderBuffers().outlineBufferSource();
            int color = item.getTeamColor();
            outline.setColor(color >> 16 & 255, color >> 8 & 255, color & 255, 255);
            minecraft.levelRenderer.requestOutlineEffect();
            layers = ItemEffectRendering.outlineOnly(outline);
        }

        var stack = item.getItem();
        var element = EntityPhysicsElement.get(item);
        var rotation = element.getPhysicsRotation(new Quaternion(), tickDelta);
        var body = element.getRigidBody();
        var position = body.getFrame().getLocation(new Vector3f(), tickDelta);
        var aligned = body.getSpace().getPistonRenderOffset(body, position, rotation, tickDelta);
        // LevelRenderer positions the pose stack using xOld/yOld/zOld.
        double vanillaX = Mth.lerp(tickDelta, item.xOld, item.getX());
        double vanillaY = Mth.lerp(tickDelta, item.yOld, item.getY());
        double vanillaZ = Mth.lerp(tickDelta, item.zOld, item.getZ());
        var box = ((ItemStorage) item).getBox();
        var model = itemRenderer.getModel(stack, item.level(), null, 0);

        pose.pushPose();
        try {
            pose.translate(position.x + aligned.x - vanillaX, position.y + aligned.y - vanillaY,
                    position.z + aligned.z - vanillaZ);
            pose.mulPose(Convert.toMinecraft(rotation));
            EmbeddedArrowRendering.render(item, tickDelta, pose, layers, light);
            if (box != null) {
                var center = box.getCenter(new Vector3f());
                pose.translate(-center.x, -center.y, -center.z);
            } else {
                var translation = model.getTransforms().getTransform(ItemDisplayContext.GROUND).translation;
                pose.translate(-translation.x(), -translation.y(), -translation.z());
            }
            itemRenderer.render(stack, ItemDisplayContext.GROUND, false, pose, layers, light, OverlayTexture.NO_OVERLAY, model);
        } finally {
            pose.popPose();
        }
        if (!invisible) {
            super.render(item, yaw, tickDelta, pose, buffers, light);
        }
        callback.cancel();
    }
}

