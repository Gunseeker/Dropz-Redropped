package dev.lazurite.dropz.physics;

import com.jme3.math.Vector3f;
import dev.lazurite.dropz.effect.ItemEffectDelivery;
import dev.lazurite.dropz.mixin.common.access.SpectralArrowAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.ThrownExperienceBottle;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.entity.projectile.SpectralArrow;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.alchemy.PotionContents;
import java.util.List;
import dev.lazurite.dropz.pickup.ItemTargeting;
import dev.lazurite.dropz.util.Config;
import dev.lazurite.rayon.api.EntityPhysicsElement;
import dev.lazurite.rayon.impl.bullet.math.Convert;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.EntityHitResult;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.entity.projectile.ThrownEgg;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.Map;
import java.util.WeakHashMap;

/** Selects item interception against vanilla hit limits and observes passthrough projectiles. */
public final class ProjectileInteractions {
    private static final List<MobEffectInstance> SHULKER_EFFECTS = List.of(new MobEffectInstance(MobEffects.LEVITATION, 200));
    private static final Map<Projectile, Flight> FLIGHTS = new WeakHashMap<>();

    private ProjectileInteractions() {}

    public static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(ProjectileInteractions::beforeTick);
        bus.addListener(EventPriority.LOWEST, ProjectileInteractions::vanillaImpact);
        bus.addListener(ProjectileInteractions::afterTick);
     }

    private static void beforeTick(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof Projectile projectile) || projectile.level().isClientSide()) {
            return;
        }
        var rules = Config.gameplay();
        if (rules.projectileInterception() && response(projectile) != Response.PASS) {
            FLIGHTS.remove(projectile);
            return;
        }
        // Wind charges belong to the exploding family and already use Rayon's explosion path.
        boolean momentum = rules.enableProjectileInteractions() && (projectile instanceof AbstractArrow || projectile instanceof ThrowableProjectile);
        boolean effectsAllowed = rules.itemStatusEffects();
        var flight = FLIGHTS.get(projectile);
        var effects = effectsAllowed ? effects(projectile, flight) : List.<MobEffectInstance>of();
        if (!momentum && effects.isEmpty()) {
            if (flight != null) {
                FLIGHTS.remove(projectile);
            }
            return;
        }
        var velocity = projectile.getDeltaMovement();
        if (velocity.lengthSqr() < 0.0001) {
            var stopped = FLIGHTS.get(projectile);
            if (stopped != null) {
                stopped.start = null;
            }
            return;
        }
        if (flight == null) {
            flight = new Flight();
            FLIGHTS.put(projectile, flight);
        }
        flight.momentum = momentum;
        flight.activeEffects = effects;
        if (projectile instanceof SpectralArrow && !effects.isEmpty()) {
            flight.spectralEffects = effects;
        }
        flight.start = projectile.position();
        flight.velocity = velocity;
        flight.impact = null;
    }

    private static void vanillaImpact(ProjectileImpactEvent event) {
        if (event.getProjectile().level().isClientSide() || event.isCanceled()) {
            return;
        }
        var flight = FLIGHTS.get(event.getProjectile());
        if (!(event.getRayTraceResult() instanceof ItemHit) && flight != null && flight.impact == null) {
            flight.impact = event.getRayTraceResult().getLocation();
        }
    }

    private static void afterTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Projectile projectile) || projectile.level().isClientSide()) {
            return;
        }
        var flight = FLIGHTS.get(projectile);
        if (flight == null || flight.start == null) {
            return;
        }
        if (projectile.isRemoved()) {
            // A snowball or egg can be discarded before NeoForge posts its tick event.
            FLIGHTS.remove(projectile);
        }
        var world = projectile.level();
        var end = flight.impact == null ? projectile.position() : flight.impact;
        var travel = end.subtract(flight.start);
        if (travel.lengthSqr() < 0.0001 || travel.dot(flight.velocity) <= 0) {
            return;
        }

        var block = world.clip(new ClipContext(flight.start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, projectile));
        if (block.getType() != HitResult.Type.MISS) {
            end = block.getLocation();
        }
        // An unobstructed segment directly measures travel. A stopped
        // projectile's clipped segment is shorter than its incoming motion.
        var velocity = flight.impact == null && !projectile.isRemoved() ? travel : flight.velocity;
        var velocityPerSecond = velocity.scale(20);
        var hitIds = flight.currentHits;
        hitIds.clear();
        double radius = Math.min(0.12, projectile.getBbWidth() * 0.5);
        for (var item : world.getEntitiesOfClass(ItemEntity.class, new AABB(flight.start, end).inflate(radius + 0.08), ItemEntity::isAlive)) {
            var hit = ItemTargeting.intersect(item, flight.start, end, radius);
            if (hit == null || hit.entryDistanceSquared() >= flight.start.distanceToSqr(end)) {
                continue;
            }
            hitIds.add(item.getId());
            if (!flight.previousHits.contains(item.getId())) {
                if (flight.momentum) {
                    transferMomentum(item, hit.surface(), velocityPerSecond, effectiveMass(projectile), projectile);
                }
                if (!flight.activeEffects.isEmpty()) {
                    ItemEffectDelivery.apply(item, flight.activeEffects);
                }
            }
        }
        flight.currentHits = flight.previousHits;
        flight.previousHits = hitIds;
    }

    private static Response response(Projectile projectile) {
        var type = projectile.getType();
        if (type == EntityType.ARROW || type == EntityType.SPECTRAL_ARROW) {
            return Response.EMBED;
        }
        if (type == EntityType.SNOWBALL || type == EntityType.EGG || type == EntityType.SHULKER_BULLET
                || type == EntityType.POTION || type == EntityType.EXPERIENCE_BOTTLE) {
            return Response.BREAK;
        }
        return Response.PASS;
    }

    public static ItemHit interception(Projectile projectile, Vec3 start, Vec3 terrainLimit, HitResult vanilla) {
        boolean fishing = projectile instanceof FishingHook;
        if (projectile.level().isClientSide() || projectile.isRemoved()
                || !fishing && (!Config.gameplay().projectileInterception() || response(projectile) == Response.PASS)) {
            return null;
        }
        var end = terrainLimit;
        if (vanilla instanceof EntityHitResult entityHit) {
            var box = entityHit.getEntity().getBoundingBox().inflate(0.3);
            end = box.contains(start) ? start : box.clip(start, terrainLimit).orElse(entityHit.getLocation());
        } else if (vanilla != null && vanilla.getType() == HitResult.Type.BLOCK) {
            end = vanilla.getLocation();
        }
        double limit = start.distanceToSqr(end);
        if (limit < 1.0e-8) {
            return null;
        }
        double padding = Math.min(0.12, projectile.getBbWidth() * 0.5);
        ItemTargeting.Hit best = null;
        for (var item : projectile.level().getEntitiesOfClass(ItemEntity.class,
                new AABB(start, end).inflate(padding + 0.08), ItemEntity::isAlive)) {
            if (fishing && ItemLeashes.restricted(item)) continue;
            var hit = ItemTargeting.intersect(item, start, end, padding);
            if (hit != null && hit.entryDistanceSquared() + 1.0e-8 < limit) {
                best = hit;
                limit = hit.entryDistanceSquared();
            }
        }
        return best == null ? null : new ItemHit(best.item(), best.surface());
    }

    public static void resolve(Projectile projectile, ItemHit hit) {
        var item = (ItemEntity) hit.getEntity();
        var velocity = projectile.getDeltaMovement().scale(20);
        if (Config.gameplay().enableProjectileInteractions()) {
            transferMomentum(item, hit.getLocation(), velocity, effectiveMass(projectile), projectile);
        }
        if (Config.gameplay().itemStatusEffects()) {
            ItemEffectDelivery.apply(item, effects(projectile, null));
        }
        if (response(projectile) == Response.EMBED) {
            EmbeddedArrows.embed(item, (AbstractArrow) projectile, hit.getLocation(), velocity);
        }
    }

    private enum Response { PASS, BREAK, EMBED }

    public static final class ItemHit extends EntityHitResult {
        private ItemHit(ItemEntity item, Vec3 position) {
            super(item, position);
        }
    }

    private static List<MobEffectInstance> effects(Projectile projectile, Flight flight) {
        if (projectile instanceof ShulkerBullet) {
            return SHULKER_EFFECTS;
        }
        if (projectile instanceof SpectralArrow) {
            return flight != null && flight.spectralEffects != null ? flight.spectralEffects
                    : List.of(new MobEffectInstance(MobEffects.GLOWING, ((SpectralArrowAccess) projectile).dropz$glowingDuration()));
        }
        var stack = projectile instanceof AbstractArrow arrow ? arrow.getPickupItemStackOrigin()
                : projectile instanceof ItemSupplier supplier && !(projectile instanceof ThrownPotion) ? supplier.getItem() : null;
        var contents = stack == null ? null : stack.get(DataComponents.POTION_CONTENTS);
        if (contents == null || !contents.hasEffects()) {
            return List.of();
        }
        if (flight != null && flight.contents == contents) {
            return flight.cachedEffects;
        }
        var decoded = ItemEffectDelivery.fromContents(contents, projectile instanceof AbstractArrow ? 8 : 1);
        if (flight != null) {
            flight.contents = contents;
            flight.cachedEffects = decoded;
        }
        return decoded;
    }

    private static float effectiveMass(Projectile projectile) {
        return switch (projectile) {
            case ThrownTrident ignored -> 1.11f;
            case AbstractArrow ignored -> 0.84f;
            case ThrownEgg ignored -> 0.8f;
            case Snowball ignored -> 0.8f;
            case ThrownPotion ignored -> 0.75f;
            case ThrownExperienceBottle ignored -> 0.55f;
            default -> 0.16f;
        };
    }

    private static void transferMomentum(ItemEntity item, Vec3 impact, Vec3 velocity, float projectileMass, Projectile projectile) {
        var body = EntityPhysicsElement.get(item).getRigidBody();
        if (body == null || body.isStatic()) {
            return;
        }
        var direction = Convert.toBullet(velocity.normalize());
        float shotSpeed = (float) velocity.length();
        var contact = Convert.toBullet(impact);
        float scale = projectile instanceof ThrownTrident ? 1.69f : projectile instanceof AbstractArrow ? 1.5f : 1;
        float speedLimit = scale > 1 ? 39 : 26;
        float impulseLimit = scale > 1 ? 110 : 75;
        body.getSpace().updateEntityBody(body, simulated -> {
            float mass = simulated.getMass();
            float closingSpeed = shotSpeed - simulated.getLinearVelocity(new Vector3f()).dot(direction);
            if (closingSpeed <= 0) {
                return;
            }
            // Effective projectile masses are tuned for game-scale momentum. Reduced
            // mass gives light and heavy drops different responses to the same shot.
            float reducedMass = projectileMass * mass / (projectileMass + mass);
            float impulseMagnitude = Math.min(Math.min(impulseLimit, speedLimit * mass), 1.06f * scale * reducedMass * closingSpeed);
            var impulse = direction.mult(impulseMagnitude);
            var offset = contact.subtract(simulated.getPhysicsLocation(new Vector3f()));
            if (offset.lengthSquared() > 0.0036f) {
                offset.multLocal(0.06f / offset.length());
            }
            simulated.applyImpulse(impulse.multLocal(simulated.getTimeScale()), offset);
            var angular = simulated.getAngularVelocity(new Vector3f());
            if (angular.lengthSquared() > 256f) {
                simulated.setAngularVelocity(angular.multLocal(16 / angular.length()));
            }
        });
    }

    private static final class Flight {
        private boolean momentum;
        private PotionContents contents;
        private List<MobEffectInstance> cachedEffects;
        private List<MobEffectInstance> spectralEffects;
        private List<MobEffectInstance> activeEffects;
        private Vec3 start;
        private Vec3 velocity;
        private Vec3 impact;
        private IntOpenHashSet previousHits = new IntOpenHashSet();
        private IntOpenHashSet currentHits = new IntOpenHashSet();
    }
}
