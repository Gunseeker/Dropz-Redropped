package dev.lazurite.dropz.mixin.common;

import dev.lazurite.dropz.physics.EmbeddedArrows;
import dev.lazurite.dropz.physics.ItemLeashes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
abstract class EmbeddedArrowRemovalMixin {
    @Inject(method = "setRemoved", at = @At("HEAD"))
    private void dropz$onItemRemoval(Entity.RemovalReason reason, CallbackInfo callback) {
        if ((Object) this instanceof ItemEntity item && !item.isRemoved() && reason.shouldDestroy()) {
            ItemLeashes.detach(item);
            EmbeddedArrows.onRemoved(item, reason == Entity.RemovalReason.DISCARDED);
        }
    }
}
