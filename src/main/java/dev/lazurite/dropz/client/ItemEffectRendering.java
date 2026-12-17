package dev.lazurite.dropz.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.lazurite.dropz.effect.ItemEffectAccess;
import dev.lazurite.dropz.effect.ItemEffects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.OutlineBufferSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

public final class ItemEffectRendering {
    private static final VertexConsumer DISCARD = new VertexConsumer() {
        @Override public VertexConsumer addVertex(float x, float y, float z) { return this; }
        @Override public VertexConsumer setColor(int red, int green, int blue, int alpha) { return this; }
        @Override public VertexConsumer setUv(float u, float v) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
    };

    private ItemEffectRendering() {}

    public static MultiBufferSource outlineOnly(OutlineBufferSource outline) {
        return type -> {
            if (type.isOutline()) {
                return outline.getBuffer(type);
            }
            var layer = type.outline();
            return layer.isPresent() ? outline.getBuffer(layer.get()) : DISCARD;
        };
    }

    public static void particles(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof ItemEntity item) || !item.level().isClientSide() || !item.isAlive()) {
            return;
        }
        var access = (ItemEffectAccess) item;
        var particle = access.dropz$getEffectParticle();
        if (particle == null) {
            return;
        }
        var client = Minecraft.getInstance();
        var camera = client.getCameraEntity();
        int interval = (access.dropz$getEffectFlags() & ItemEffects.AMBIENT) != 0 ? 28 : 11;
        if (camera == null || camera.distanceToSqr(item) > 32 * 32 || (item.tickCount + item.getId() * 7) % interval != 0) {
            return;
        }
        var box = item.getBoundingBox();
        var random = item.level().random;
        item.level().addParticle(particle,
                box.minX + random.nextDouble() * (box.getXsize() + 0.12) - 0.06,
                box.minY + random.nextDouble() * (box.getYsize() + 0.2),
                box.minZ + random.nextDouble() * (box.getZsize() + 0.12) - 0.06, 0, 0.015, 0);
    }
}
