package dev.lazurite.dropz.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.lazurite.rayon.impl.Rayon;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.LevelReader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderDispatcher.class)
abstract class EntityShadowMixin {
    @Inject(method = "renderShadow", at = @At("HEAD"), cancellable = true)
    private static void dropz$hidePhysicsItemShadow(PoseStack pose, MultiBufferSource buffers, Entity entity,
                                                     float strength, float tickDelta, LevelReader level, float radius,
                                                     CallbackInfo callback) {
        if (entity instanceof ItemEntity item && Rayon.isSimulated(item)) {
            callback.cancel();
        }
    }
}

