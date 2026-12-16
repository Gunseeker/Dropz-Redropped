package dev.lazurite.dropz.mixin.common;

import com.jme3.bounding.BoundingBox;
import dev.lazurite.dropz.Dropz;
import dev.lazurite.dropz.physics.ShapeGenerator;
import dev.lazurite.dropz.util.Config;
import dev.lazurite.dropz.util.ItemStorage;
import dev.lazurite.rayon.api.EntityPhysicsElement;
import dev.lazurite.rayon.api.model.ModelPattern;
import dev.lazurite.rayon.impl.bullet.collision.body.ElementRigidBody;
import dev.lazurite.rayon.impl.bullet.collision.body.EntityRigidBody;
import dev.lazurite.rayon.impl.bullet.collision.body.shape.MinecraftShape;
import dev.lazurite.rayon.impl.bullet.collision.space.MinecraftSpace;
import dev.lazurite.rayon.impl.bullet.math.Convert;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemEntity.class)
public abstract class ItemEntityMixin extends Entity implements EntityPhysicsElement, ItemStorage {
    @Unique private EntityRigidBody dropz$body;
    @Unique private ModelPattern dropz$pattern;
    @Unique private ItemStack dropz$lastStack = ItemStack.EMPTY;
    @Unique private BoundingBox dropz$box;

    @Shadow public abstract ItemStack getItem();

    private ItemEntityMixin(EntityType<?> type, Level level) {
        super(type, level);
    }

    @Override
    public BoundingBox getBox() {
        return dropz$box;
    }

    @Override
    public boolean skipVanillaEntityCollisions() {
        return true;
    }

    @Override
    public EntityRigidBody getRigidBody() {
        if (!Dropz.isEnabled(level())) {
            return null;
        }
        if (dropz$body == null) {
            var space = MinecraftSpace.get(level());
            if (space == null) {
                return null;
            }
            var body = new EntityRigidBody(this, space, createShape(), 2.5f, 0.25f, 1.0f, 0.5f);
            if (!Config.doBuoyancy) {
                body.setBuoyancyType(ElementRigidBody.BuoyancyType.NONE);
            }
            body.setLinearVelocity(Convert.toBullet(getDeltaMovement().scale(20)));
            dropz$body = body;
        }
        return dropz$body;
    }

    @Inject(method = "mergeWithNeighbours", at = @At("HEAD"), cancellable = true)
    private void dropz$useCollisionMerging(CallbackInfo callback) {
        if (Dropz.isEnabled(level())) {
            callback.cancel();
        }
    }

    @Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;tick()V", shift = At.Shift.AFTER))
    private void dropz$refreshShape(CallbackInfo callback) {
        var body = getRigidBody();
        var stack = getItem();
        if (body == null || stack.isEmpty()) {
            return;
        }

        boolean stackChanged = !ItemStack.isSameItemSameComponents(dropz$lastStack, stack);
        boolean blockItem = stack.getItem() instanceof BlockItem;
        ModelPattern pattern = null;
        if (blockItem) {
            pattern = level().isClientSide() && !stackChanged
                    ? dropz$pattern : ShapeGenerator.getPattern(level(), stack);
        }
        if (!stackChanged && pattern == dropz$pattern) {
            return;
        }
        if (stackChanged) {
            dropz$lastStack = stack.copyWithCount(1);
        }
        dropz$pattern = pattern;
        var bounds = blockItem ? ShapeGenerator.bounds(pattern) : ShapeGenerator.flatItemBounds();
        dropz$box = bounds;

        var space = body.getSpace();
        var fallback = bounds == null ? createShape() : null;
        space.getWorkerThread().execute(() -> {
            if (!space.isClosed() && !isRemoved()) {
                body.setCollisionShape(bounds == null ? fallback : MinecraftShape.convex(bounds));
                body.activate();
            }
        });
    }
}

