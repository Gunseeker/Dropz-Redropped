package dev.lazurite.dropz.mixin.common;
import com.jme3.bounding.BoundingBox;
import com.jme3.math.Vector3f;
import dev.lazurite.dropz.Dropz;
import dev.lazurite.dropz.physics.ShapeGenerator;
import dev.lazurite.dropz.pickup.ServerPickup;
import net.minecraft.world.entity.player.Player;
import dev.lazurite.dropz.util.ItemStorage;
import dev.lazurite.rayon.api.EntityPhysicsElement;
import dev.lazurite.rayon.api.model.ModelPattern;
import dev.lazurite.rayon.impl.bullet.collision.body.ElementRigidBody;
import dev.lazurite.rayon.impl.bullet.collision.body.EntityRigidBody;
import dev.lazurite.rayon.impl.bullet.collision.space.MinecraftSpace;
import dev.lazurite.rayon.impl.bullet.math.Convert;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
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
    @Unique private boolean dropz$buoyant;
    @Unique private boolean dropz$lavaResistant;
    @Unique private ModelPattern dropz$pattern;
    @Unique private ItemStack dropz$lastStack = ItemStack.EMPTY;
    @Unique private BoundingBox dropz$box;
    @Unique private int dropz$dryTicks = 4;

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
        if (!Dropz.rules(level()).enableEntityInteractions()) {
            return true;
        }
        // Normal and charged drops start inside the thrower's hitbox.
        // Let them leave that hitbox before enabling world entity contacts.
        var item = (ItemEntity) (Object) this;
        return tickCount < 5 && (level().isClientSide() || item.getOwner() != null);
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
            var stack = getItem();
            dropz$lastStack = stack.copyWithCount(1);
            dropz$pattern = ShapeGenerator.getPattern(level(), stack);
            dropz$box = ShapeGenerator.bounds(dropz$pattern);
            var body = new EntityRigidBody(this, space, ShapeGenerator.shape(stack, dropz$box), 2.5f, 0.25f, 1.0f, 0.5f);
            // The contact model can be paper-thin. Keep floating items at a consistent
            // immersion even when they use very small or very large render models.
            body.setWaterDisplacementVolume(body.getMass() / 550f);
            body.setSleepingThresholds(0.06f, 0.12f);
            dropz$buoyant = dropz$buoyancyEnabled();
            dropz$lavaResistant = fireImmune();
            body.setLavaPhysicsEnabled(dropz$lavaResistant);
            if (!dropz$buoyant) {
                body.setBuoyancyType(ElementRigidBody.BuoyancyType.NONE);
            }
            body.setLinearVelocity(Convert.toBullet(getDeltaMovement().scale(20)));
            dropz$body = body;
        }
        return dropz$body;
    }

    @Unique
    private boolean dropz$buoyancyEnabled() {
        return Dropz.rules(level()).doBuoyancy();
    }

    @Override
    protected void doWaterSplashEffect() {
        if (!Dropz.isEnabled(level())) {
            super.doWaterSplashEffect();
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void dropz$checkWaterEntry(CallbackInfo callback) {
        var body = dropz$body;
        if (body == null || !body.isInWorld() || !Dropz.isEnabled(level())) {
            return;
        }
        float immersion = body.getWaterImmersion();
        if (immersion < 0.02f) {
            dropz$dryTicks = Math.min(4, dropz$dryTicks + 1);
        } else if (immersion >= 0.12f) {
            if (dropz$dryTicks == 4) {
                var velocity = body.getFrame().getLocationDelta(new Vector3f());
                if (velocity.lengthSquared() > 0.000025f) {
                    var previous = getDeltaMovement();
                    setDeltaMovement(velocity.x, velocity.y, velocity.z);
                    try {
                        super.doWaterSplashEffect();
                    } finally {
                        setDeltaMovement(previous);
                    }
                }
            }
            dropz$dryTicks = 0;
        }
    }

    @Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
    private void dropz$checkPersonalPickupMode(Player player, CallbackInfo callback) {
        if (!level().isClientSide() && !ServerPickup.allowsTouch((ItemEntity) (Object) this, player)) {
            callback.cancel();
        }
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

        boolean buoyant = dropz$buoyancyEnabled();
        boolean lavaResistant = fireImmune();
        if (dropz$buoyant != buoyant || dropz$lavaResistant != lavaResistant) {
            dropz$buoyant = buoyant;
            dropz$lavaResistant = lavaResistant;
            body.getSpace().updateEntityBody(body, simulationBody -> {
                simulationBody.setLavaPhysicsEnabled(lavaResistant);
                simulationBody.setBuoyancyType(buoyant ? ElementRigidBody.BuoyancyType.WATER : ElementRigidBody.BuoyancyType.NONE);
                simulationBody.activate();
            });
        }

        boolean stackChanged = !ItemStack.isSameItemSameComponents(dropz$lastStack, stack);
        var pattern = ShapeGenerator.getPattern(level(), stack);
        if (!stackChanged && pattern == dropz$pattern) {
            return;
        }
        if (stackChanged) {
            dropz$lastStack = stack.copyWithCount(1);
        }
        dropz$pattern = pattern;
        dropz$box = ShapeGenerator.bounds(pattern);
        var shape = ShapeGenerator.shape(stack, dropz$box);
        var space = body.getSpace();
        space.getWorkerThread().execute(() -> {
            if (!space.isClosed() && !isRemoved()) {
                body.setCollisionShape(shape);
                body.activate();
            }
        });
    }
}

