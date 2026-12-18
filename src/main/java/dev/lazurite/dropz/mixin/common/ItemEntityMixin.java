package dev.lazurite.dropz.mixin.common;
import com.jme3.bounding.BoundingBox;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.objectweb.asm.Opcodes;
import com.jme3.math.Vector3f;
import dev.lazurite.dropz.Dropz;
import dev.lazurite.dropz.effect.ItemEffectAccess;
import dev.lazurite.dropz.effect.ItemEffects;
import dev.lazurite.dropz.physics.EmbeddedArrows;
import dev.lazurite.dropz.physics.ItemImpacts;
import dev.lazurite.dropz.physics.ItemLeashes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Leashable;
import java.util.List;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import dev.lazurite.dropz.physics.ShapeGenerator;
import dev.lazurite.dropz.physics.ItemPhysicsMaterial;
import dev.lazurite.dropz.physics.ItemMass;
import dev.lazurite.dropz.network.DropzNetwork;
import dev.lazurite.dropz.util.Config;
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
import net.minecraft.world.entity.MoverType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemEntity.class)
public abstract class ItemEntityMixin extends Entity implements EntityPhysicsElement, ItemStorage, ItemEffectAccess, EmbeddedArrows.Holder, ItemImpacts.Holder, ItemLeashes.Holder {
    @Unique private EntityRigidBody dropz$body;
    @Unique private volatile ItemImpacts.Intent dropz$intent;
    @Unique private Leashable.LeashData dropz$leashData;
    @Unique private boolean dropz$leadRecoverable;
    @Unique private boolean dropz$breakLeashOnTick;
    @Unique private List<EmbeddedArrows.Attachment> dropz$arrows;
    @Unique private Player dropz$arrowCollector;
    @Unique private boolean dropz$damageRemoval;
    @Shadow private int age;
    @Shadow private int pickupDelay;
    @Unique private int dropz$pickupBeforeLeash;
    @Shadow public int lifespan;
    @Unique private ItemEffects.State dropz$effects;
    @Unique private int dropz$effectFlags;
    @Unique private int dropz$effectColor = ItemEffects.NO_PARTICLES;
    @Unique private ColorParticleOption dropz$effectParticle;
    @Unique private boolean dropz$buoyant;
    @Unique private boolean dropz$lavaPhysics;
    @Unique private ModelPattern dropz$pattern;
    @Unique private int dropz$itemModelRevision;
    @Unique private ItemPhysicsMaterial dropz$material;
    @Unique private ItemMass dropz$mass;
    @Unique private Item dropz$massItem;
    @Unique private int dropz$massRevision;
    @Unique private boolean dropz$variableMass;
    @Unique private Config.Extensions dropz$appliedSettings;
    @Unique private net.minecraft.world.item.Item dropz$materialItem;
    @Unique private int dropz$materialRevision = -1;
    @Unique private boolean dropz$specialMaterials;
    @Unique private ItemStack dropz$lastStack = ItemStack.EMPTY;
    @Unique private BoundingBox dropz$box;
    @Unique private int dropz$dryTicks = 4;
    @Unique private boolean dropz$internalMotion;
    @Unique private BlockPos dropz$support;

    @Shadow public abstract ItemStack getItem();

    private ItemEntityMixin(EntityType<?> type, Level level) {
        super(type, level);
    }

    @Override public ItemImpacts.Intent dropz$intent() { return dropz$intent; }
    @Override public void dropz$intent(ItemImpacts.Intent value) { dropz$intent = value; }
    @Override public Leashable.LeashData getLeashData() { return dropz$leashData; }
    @Override
    public void setLeashData(Leashable.LeashData value) {
        if (dropz$leashData == null && value != null) {
            dropz$pickupBeforeLeash = pickupDelay;
            pickupDelay = 32767;
        } else if (dropz$leashData != null && value == null) {
            pickupDelay = dropz$pickupBeforeLeash;
        }
        dropz$leashData = value;
    }
    @Override public boolean dropz$leadRecoverable() { return dropz$leadRecoverable; }
    @Override public void dropz$leadRecoverable(boolean value) { dropz$leadRecoverable = value; }

    @Override
    public void setDelayedLeashHolderId(int id) {
        if (id == 0) setLeashData(null);
        else ItemLeashes.Holder.super.setDelayedLeashHolderId(id);
    }

    @Override
    public void dropLeash(boolean send, boolean drop) {
        if (level().isClientSide() || getRemovalReason() == RemovalReason.CHANGED_DIMENSION) {
            // Vanilla has already copied the saved lead to the destination entity.
            setLeashData(null);
            dropz$leadRecoverable = false;
        } else {
            ItemLeashes.detach((ItemEntity) (Object) this);
        }
    }

    @Override
    public boolean canBeLeashed() {
        return Config.gameplay().extensions().itemLeashing() && isAlive();
    }

    @Inject(method = "hasPickUpDelay", at = @At("HEAD"), cancellable = true)
    private void dropz$advertiseLeashPickupRestriction(CallbackInfoReturnable<Boolean> callback) {
        if (dropz$leashData != null) callback.setReturnValue(true);
    }

    @Override
    public boolean reportsVanillaEntityImpacts() {
        return ItemImpacts.canReport((ItemEntity) (Object) this);
    }

    @Override
    public List<EmbeddedArrows.Attachment> dropz$arrows() {
        return dropz$arrows;
    }

    @Override
    public void dropz$setArrows(List<EmbeddedArrows.Attachment> attachments) {
        dropz$arrows = attachments;
    }

    @Override
    public Player dropz$arrowCollector() {
        return dropz$arrowCollector;
    }

    @Override
    public boolean dropz$allowArrowRecovery() {
        return !dropz$damageRemoval && age < lifespan;
    }

    @WrapMethod(method = "hurt")
    private boolean dropz$markDamageRemoval(DamageSource source, float amount, Operation<Boolean> original) {
        if (dropz$arrows == null) {
            return original.call(source, amount);
        }
        dropz$damageRemoval = true;
        try {
            return original.call(source, amount);
        } finally {
            dropz$damageRemoval = false;
        }
    }

    @WrapMethod(method = "playerTouch")
    private void dropz$trackArrowCollector(Player player, Operation<Void> original) {
        if (dropz$arrows == null) {
            original.call(player);
            return;
        }
        dropz$arrowCollector = player;
        try {
            original.call(player);
        } finally {
            dropz$arrowCollector = null;
        }
    }

    @Override
    public EntityRigidBody dropz$getEffectBody() {
        return dropz$body;
    }

    @Override
    public ItemEffects.State dropz$getEffectState() {
        return dropz$effects;
    }

    @Override
    public void dropz$setEffectState(ItemEffects.State state) {
        dropz$effects = state;
    }

    @Override
    public int dropz$getEffectFlags() {
        return dropz$effectFlags;
    }

    @Override
    public int dropz$getEffectColor() {
        return dropz$effectColor;
    }

    @Override
    public ColorParticleOption dropz$getEffectParticle() {
        return dropz$effectParticle;
    }

    @Override
    public void dropz$setEffectAppearance(int flags, int color) {
        dropz$effectFlags = flags;
        if (color != dropz$effectColor) {
            dropz$effectColor = color;
            if (level().isClientSide()) {
                dropz$effectParticle = color == ItemEffects.NO_PARTICLES ? null
                        : ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, 0xff000000 | color);
            }
        }
    }

    @Override
    public boolean isCurrentlyGlowing() {
        return super.isCurrentlyGlowing() || level().isClientSide() && (dropz$effectFlags & ItemEffects.GLOWING) != 0;
    }

    @Override
    public boolean isInvisible() {
        return super.isInvisible() || level().isClientSide() && (dropz$effectFlags & ItemEffects.INVISIBLE) != 0;
    }

    @Inject(method = "fireImmune", at = @At("HEAD"), cancellable = true)
    private void dropz$temporaryFireImmunity(CallbackInfoReturnable<Boolean> callback) {
        if ((dropz$effectFlags & ItemEffects.FIRE_RESISTANT) != 0 && (level().isClientSide() || Config.gameplay().itemStatusEffects())) {
            callback.setReturnValue(true);
        }
    }

    @Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
    private void dropz$resistFireDamage(DamageSource source, float amount, CallbackInfoReturnable<Boolean> callback) {
        if ((dropz$effectFlags & ItemEffects.FIRE_RESISTANT) != 0 && Config.gameplay().itemStatusEffects() && source.is(DamageTypeTags.IS_FIRE)) {
            callback.setReturnValue(false);
        }
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void dropz$saveEffects(CompoundTag tag, CallbackInfo callback) {
        EmbeddedArrows.save((ItemEntity) (Object) this, tag);
        if (dropz$leashData != null) {
            writeLeashData(tag, dropz$leashData);
            tag.putBoolean("DropzLeadRecoverable", dropz$leadRecoverable);
            tag.putString("DropzLeashDimension", level().dimension().location().toString());
            tag.putInt("DropzLeadPickupDelay", dropz$pickupBeforeLeash);
        }
        if (dropz$effects != null) {
            ItemEffects.save((ItemEntity) (Object) this, tag);
        }
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void dropz$loadEffects(CompoundTag tag, CallbackInfo callback) {
        ItemEffects.load((ItemEntity) (Object) this, tag);
        EmbeddedArrows.load((ItemEntity) (Object) this, tag);
        if (tag.contains(Leashable.LEASH_TAG)) {
            setLeashData(readLeashData(tag));
            if (tag.contains("DropzLeadPickupDelay")) dropz$pickupBeforeLeash = tag.getInt("DropzLeadPickupDelay");
            dropz$leadRecoverable = tag.getBoolean("DropzLeadRecoverable");
            dropz$breakLeashOnTick = tag.contains("DropzLeashDimension")
                    && !tag.getString("DropzLeashDimension").equals(level().dimension().location().toString());
        }
    }

    @Inject(method = "isMergable", at = @At("HEAD"), cancellable = true)
    private void dropz$keepLeashedItemsSeparate(CallbackInfoReturnable<Boolean> callback) {
        if (dropz$leashData != null) callback.setReturnValue(false);
    }

    @Inject(method = "tryToMerge", at = @At("HEAD"), cancellable = true)
    private void dropz$requireCompatibleEffects(ItemEntity other, CallbackInfo callback) {
        var item = (ItemEntity) (Object) this;
        if (dropz$leashData != null || ItemLeashes.restricted(other) || !ItemEffects.canMerge(item, other) || !EmbeddedArrows.canMerge(item, other)) {
            callback.cancel();
        }
    }

    @Inject(method = "merge(Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/world/item/ItemStack;)V", at = @At("HEAD"))
    private static void dropz$mergeEffectExpiry(ItemEntity first, ItemStack stack, ItemEntity second,
                                              ItemStack other, CallbackInfo callback) {
        ItemEffects.shortenMerge(first, second);
    }

    @Inject(method = "merge(Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/world/item/ItemStack;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/item/ItemEntity;discard()V"))
    private static void dropz$transferMergedArrows(ItemEntity first, ItemStack stack, ItemEntity second,
                                                   ItemStack other, CallbackInfo callback) {
        EmbeddedArrows.transfer(first, second);
    }

    @Override
    public void syncPhysicsFrame(Vec3 position, Vec3 velocity) {
        absMoveTo(position.x, position.y, position.z);
        var body = dropz$body;
        if (body != null) {
            setBoundingBox(body.getCurrentMinecraftBoundingBox());
            dropz$publishVelocity(velocity);
        }
    }

    @Override
    public void onVanillaVelocityChange(Vec3 previous, Vec3 velocity) {
        if (dropz$internalMotion || level().isClientSide() || dropz$body == null || !dropz$body.isInWorld()) {
            return;
        }
        var delta = velocity.subtract(previous);
        if (delta.lengthSqr() > 1.0e-10 && Double.isFinite(delta.lengthSqr())) {
            var change = Convert.toBullet(delta.scale(20 * Math.min(1, 2.0 / delta.length())));
            dropz$body.getSpace().updateEntityBody(dropz$body, body -> {
                body.setLinearVelocity(body.getLinearVelocity(new Vector3f()).addLocal(change.multLocal(body.getTimeScale())));
                body.activate();
            });
        }
    }

    @Override
    public void onVanillaMove(MoverType type, Vec3 movement) {
        if (dropz$internalMotion || type == MoverType.PISTON || level().isClientSide()
                || dropz$body == null || !dropz$body.isInWorld()) {
            return;
        }
        double length = movement.length();
        if (length > 1.0e-6 && Double.isFinite(length)) {
            var direction = Convert.toBullet(movement.scale(1 / length));
            float requestedSpeed = (float) Math.min(40, 20 * length);
            dropz$body.getSpace().updateEntityBody(dropz$body, body -> {
                float gain = requestedSpeed - body.getLinearVelocity(new Vector3f()).dot(direction);
                if (gain > 0) {
                    body.applyCentralImpulse(direction.mult(gain * body.getMass()));
                    body.activate();
                }
            });
        }
    }

    @WrapOperation(method = "tick", at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/item/ItemEntity;age:I",
            opcode = Opcodes.PUTFIELD))
    private void dropz$pauseLeashedAge(ItemEntity item, int value, Operation<Void> original) {
        if (dropz$leashData == null) original.call(item, value);
    }

    @WrapMethod(method = "tick")
    private void dropz$tickWithPhysics(Operation<Void> tick) {
        if (dropz$effects != null) {
            ItemEffects.tick((ItemEntity) (Object) this);
        }
        var body = dropz$body;
        if (body == null || !body.isInWorld()) {
            tick.call();
            return;
        }

        // Vanilla keeps its item tick, damage, age and stack ownership. Ignore
        // the temporary velocities computed by its parallel movement branch.
        var velocity = getDeltaMovement();
        dropz$internalMotion = true;
        try {
            tick.call();
        } finally {
            setDeltaMovement(velocity);
            dropz$internalMotion = false;
        }
        if (isAlive() && (!body.isActive() ? (tickCount + getId()) % 4 == 0 : true)) {
            dropz$dispatchPhysicalBlockContacts();
        }
    }

    @Unique
    private void dropz$publishVelocity(Vec3 velocity) {
        boolean previous = dropz$internalMotion;
        dropz$internalMotion = true;
        try {
            setDeltaMovement(velocity);
        } finally {
            dropz$internalMotion = previous;
        }
    }

    @Unique
    private void dropz$dispatchPhysicalBlockContacts() {
        var box = getBoundingBox().deflate(1.0e-7);
        var foot = new AABB(box.minX, box.minY - 0.04, box.minZ, box.maxX, box.minY + 0.005, box.maxZ);
        var level = level();
        var support = getDeltaMovement().y > 0.035 || !level.hasChunkAt(BlockPos.containing(getX(), foot.minY, getZ()))
                ? null : level.findSupportingBlock(this, foot).orElse(null);
        var previous = dropz$support;
        dropz$support = support;
        if (support != null || onGround()) {
            setOnGround(support != null);
            mainSupportingBlockPos = java.util.Optional.ofNullable(support);
        }
        if (level.isClientSide()) {
            return;
        }
        tryCheckInsideBlocks();
        if (support != null && isAlive()) {
            var state = level.getBlockState(support);
            var block = state.getBlock();
            if (!new AABB(support).intersects(box) && (!support.equals(previous) || (tickCount + getId()) % 4 == 0)) {
                // Restore the vanilla landing hook for machines with a full-height
                // collision shape. Bullet has already solved the landing velocity.
                dropz$internalMotion = true;
                var velocity = getDeltaMovement();
                try {
                    block.updateEntityAfterFallOn(level, this);
                } finally {
                    setDeltaMovement(velocity);
                    dropz$internalMotion = false;
                }
            }
            if (isAlive()) {
                block.stepOn(level, support, state, this);
            }
        }
    }

    @Override
    public BoundingBox getBox() {
        return dropz$box;
    }

    @Override
    public boolean skipVanillaEntityCollisions() {
        if (!Dropz.rules(level()).enableEntityInteractions() && !reportsVanillaEntityImpacts()) {
            return true;
        }
        // Normal and charged drops start inside the thrower's hitbox.
        // Let them leave that hitbox before enabling world entity contacts.
        var item = (ItemEntity) (Object) this;
        return tickCount < 5 && (level().isClientSide() || item.getOwner() != null
                || dropz$intent != null && dropz$intent.launcher() != null);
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
            dropz$itemModelRevision = space.getModelPatterns().getItemRevision();
            dropz$pattern = ShapeGenerator.getPattern(level(), stack);
            dropz$box = ShapeGenerator.bounds(dropz$pattern);
            dropz$mass = dropz$resolveMass(stack);
            var body = new EntityRigidBody(this, space, ShapeGenerator.shape(stack, dropz$box), dropz$mass.mass(), 0.25f, 1.0f, 0.5f);
            body.setSleepingThresholds(0.06f, 0.12f);
            dropz$material = dropz$material(stack);
            dropz$material.apply(body, getUUID().hashCode());
            dropz$appliedSettings = dropz$extensions();
            dropz$mass.applyEnvironment(body, dropz$appliedSettings, dropz$material);
            if (dropz$effectFlags != 0) {
                ItemEffects.applyToBody(body, dropz$effectFlags);
            }
            dropz$buoyant = dropz$buoyancyEnabled();
            dropz$lavaPhysics = dropz$lavaPhysics(dropz$mass, dropz$appliedSettings);
            body.setLavaPhysicsEnabled(dropz$lavaPhysics);
            if (!dropz$buoyant) {
                body.setBuoyancyType(ElementRigidBody.BuoyancyType.NONE);
            }
            body.setLinearVelocity(Convert.toBullet(getDeltaMovement().scale(20 * body.getTimeScale())));
            dropz$body = body;
        }
        return dropz$body;
    }

    @Unique
    private boolean dropz$lavaPhysics(ItemMass mass, Config.Extensions settings) {
        return fireImmune() || mass != ItemMass.NORMAL && settings.massBasedLavaBuoyancy();
    }

    @Unique
    private Config.Extensions dropz$extensions() {
        return level().isClientSide() ? DropzNetwork.extensionRules() : Config.gameplay().extensions();
    }

    @Unique
    private ItemMass dropz$resolveMass(ItemStack stack) {
        var settings = dropz$extensions();
        var item = stack.getItem();
        int revision = ItemPhysicsMaterial.revision();
        if (item == dropz$massItem && revision == dropz$massRevision && settings.variableItemMass() == dropz$variableMass) {
            return dropz$mass;
        }
        dropz$massItem = item;
        dropz$massRevision = revision;
        dropz$variableMass = settings.variableItemMass();
        return ItemMass.forStack(stack, dropz$variableMass);
    }

    @Unique
    private boolean dropz$buoyancyEnabled() {
        return Dropz.rules(level()).doBuoyancy();
    }

    @Unique
    private ItemPhysicsMaterial dropz$material(ItemStack stack) {
        boolean enabled = level().isClientSide() ? DropzNetwork.specialItemPhysics() : Config.gameplay().specialItemPhysics();
        int revision = ItemPhysicsMaterial.revision();
        var item = stack.getItem();
        if (revision == dropz$materialRevision && item == dropz$materialItem && enabled == dropz$specialMaterials) {
            return dropz$material;
        }
        dropz$materialRevision = revision;
        dropz$materialItem = item;
        dropz$specialMaterials = enabled;
        return ItemPhysicsMaterial.forStack(stack, enabled);
    }

    @Override
    protected void doWaterSplashEffect() {
        if (!Dropz.isEnabled(level())) {
            super.doWaterSplashEffect();
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void dropz$checkWaterEntry(CallbackInfo callback) {
        if (dropz$leashData != null && level() instanceof ServerLevel server) {
            var item = (ItemEntity) (Object) this;
            if (dropz$breakLeashOnTick) {
                dropz$breakLeashOnTick = false;
                ItemLeashes.detach(item);
            } else {
                ItemLeashes.tick(item, server);
            }
        }
        if (dropz$intent != null && level().getGameTime() >= dropz$intent.expires()) dropz$intent = null;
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
        if (dropz$leashData != null || !level().isClientSide() && !ServerPickup.allowsTouch((ItemEntity) (Object) this, player)) {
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
        var settings = dropz$extensions();
        var mass = dropz$resolveMass(stack);
        boolean lavaPhysics = dropz$lavaPhysics(mass, settings);
        boolean buoyancyChanged = dropz$buoyant != buoyant;
        if (buoyancyChanged || dropz$lavaPhysics != lavaPhysics) {
            dropz$buoyant = buoyant;
            dropz$lavaPhysics = lavaPhysics;
            body.getSpace().updateEntityBody(body, simulationBody -> {
                simulationBody.setLavaPhysicsEnabled(lavaPhysics);
                simulationBody.setBuoyancyType(buoyant ? ElementRigidBody.BuoyancyType.WATER : ElementRigidBody.BuoyancyType.NONE);
                if (buoyancyChanged || simulationBody.getWaterImmersion() > 0 || simulationBody.getLavaImmersion() > 0) {
                    simulationBody.activate();
                }
            });
        }

        var material = dropz$material(stack);
        if (mass != dropz$mass || material != dropz$material || settings != dropz$appliedSettings) {
            boolean massChanged = mass != dropz$mass;
            boolean materialChanged = material != dropz$material;
            var previous = dropz$appliedSettings;
            boolean liquidsChanged = settings.massBasedWaterBuoyancy() != previous.massBasedWaterBuoyancy()
                    || settings.massBasedLavaBuoyancy() != previous.massBasedLavaBuoyancy();
            dropz$mass = mass;
            dropz$material = material;
            dropz$appliedSettings = settings;
            int variation = getUUID().hashCode();
            body.getSpace().updateEntityBody(body, target -> {
                if (massChanged) target.setMass(mass.mass());
                if (materialChanged) material.apply(target, variation);
                mass.applyEnvironment(target, settings, material);
                if (massChanged || liquidsChanged && (target.getWaterImmersion() > 0 || target.getLavaImmersion() > 0)) {
                    target.activate();
                }
            });
        }
        boolean stackChanged = !ItemStack.isSameItemSameComponents(dropz$lastStack, stack);
        var space = body.getSpace();
        int revision = space.getModelPatterns().getItemRevision();
        if (!stackChanged && dropz$itemModelRevision == revision) {
            return;
        }
        dropz$itemModelRevision = revision;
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
        space.getWorkerThread().execute(() -> {
            if (!space.isClosed() && !isRemoved()) {
                body.setCollisionShape(shape);
                body.activate();
            }
        });
    }
}

