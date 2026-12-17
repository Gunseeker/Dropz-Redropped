package dev.lazurite.dropz.mixin.common;

import dev.lazurite.dropz.effect.ItemEffectDelivery;
import dev.lazurite.dropz.util.Config;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.alchemy.PotionContents;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.Map;

@Mixin(AreaEffectCloud.class)
abstract class AreaEffectCloudMixin {
    @Shadow private PotionContents potionContents;
    @Shadow @Final private Map<Entity, Integer> victims;
    @Shadow private int reapplicationDelay;

    @Unique private PotionContents dropz$seenContents;
    @Unique private List<MobEffectInstance> dropz$itemEffects;

    @Inject(method = "tick", at = @At("TAIL"))
    private void dropz$affectDroppedItems(CallbackInfo callback) {
        var cloud = (AreaEffectCloud) (Object) this;
        if (cloud.level().isClientSide() || cloud.isRemoved() || cloud.isWaiting() || cloud.tickCount % 5 != 0
                || !Config.gameplay().itemStatusEffects()) {
            return;
        }
        if (potionContents != dropz$seenContents) {
            dropz$seenContents = potionContents;
            dropz$itemEffects = ItemEffectDelivery.fromContents(potionContents, 4);
        }
        ItemEffectDelivery.linger(cloud, dropz$itemEffects, victims, reapplicationDelay);
    }
}
