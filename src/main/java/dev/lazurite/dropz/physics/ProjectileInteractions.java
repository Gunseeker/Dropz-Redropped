package dev.lazurite.dropz.physics;

import com.jme3.math.Vector3f;
import dev.lazurite.dropz.pickup.ItemTargeting;
import dev.lazurite.dropz.util.Config;
import dev.lazurite.rayon.api.EntityPhysicsElement;
import dev.lazurite.rayon.impl.bullet.math.Convert;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Observes projectile travel without changing vanilla target selection, damage or flight. */
public final class ProjectileInteractions {
    private static final Map<Projectile, Flight> FLIGHTS = new WeakHashMap<>();

    private ProjectileInteractions() {}

    public static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(ProjectileInteractions::beforeTick);
        bus.addListener(EventPriority.LOWEST, ProjectileInteractions::vanillaImpact);
        bus.addListener(ProjectileInteractions::afterTick);
     }

    private static void beforeTick(EntityTickEvent.Pre event) {
        var entity = event.getEntity();
        if (entity.level().isClientSide() || !Config.gameplay().enableProjectileInteractions()) {
            return;
        }
        // These base families include tridents, spectral arrows and thrown items.
        // Wind charges belong to the exploding family and already use Rayon's explosion path.
        if (!(entity instanceof AbstractArrow || entity instanceof ThrowableProjectile)) {
            return;
        }
        var projectile = (Projectile) entity;
        var velocity = projectile.getDeltaMovement();
        if (velocity.lengthSqr() < 0.0001) {
            FLIGHTS.remove(projectile);
            return;
        }
        var flight = FLIGHTS.computeIfAbsent(projectile, ignored -> new Flight());
        flight.start = projectile.position();
        flight.velocity = velocity;
        flight.impact = null;
    }

    private static void vanillaImpact(ProjectileImpactEvent event) {
        if (event.getProjectile().level().isClientSide() || event.isCanceled()) {
            return;
        }
        var flight = FLIGHTS.get(event.getProjectile());
        if (flight != null && flight.impact == null) {
            flight.impact = event.getRayTraceResult().getLocation();
        }
    }

    private static void afterTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Projectile projectile) || projectile.level().isClientSide()) {
            return;
        }
        var flight = FLIGHTS.get(projectile);
        if (flight == null || !Config.gameplay().enableProjectileInteractions()) {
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
            flight.previousHits.clear();
            return;
        }

        var block = world.clip(new ClipContext(flight.start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, projectile));
        if (block.getType() != HitResult.Type.MISS) {
            end = block.getLocation();
        }
        var hitIds = new HashSet<Integer>();
        double radius = Math.min(0.12, projectile.getBbWidth() * 0.5);
        for (var item : world.getEntitiesOfClass(ItemEntity.class, new AABB(flight.start, end).inflate(2), ItemEntity::isAlive)) {
            var hit = ItemTargeting.intersect(item, flight.start, end, radius);
            if (hit == null || world.clip(new ClipContext(flight.start, hit.surface(), ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, projectile)).getType() != HitResult.Type.MISS) {
                continue;
            }
            hitIds.add(item.getId());
            if (!flight.previousHits.contains(item.getId())) {
                transferMomentum(item, hit.surface(), travel, flight.velocity.length() * 20);
            }
        }
        flight.previousHits = hitIds;
    }

    private static void transferMomentum(ItemEntity item, Vec3 impact, Vec3 direction, double speed) {
        var body = EntityPhysicsElement.get(item).getRigidBody();
        if (body == null || body.isStatic()) {
            return;
        }
        var impulse = Convert.toBullet(direction.normalize().scale(Math.min(10, speed * 0.28)));
        var contact = Convert.toBullet(impact);
        body.getSpace().updateEntityBody(body, simulated -> {
            var offset = contact.subtract(simulated.getPhysicsLocation(new Vector3f()));
            if (offset.lengthSquared() > 0.0036f) {
                offset.multLocal(0.06f / offset.length());
            }
            simulated.applyImpulse(impulse, offset);
            var angular = simulated.getAngularVelocity(new Vector3f());
            if (angular.lengthSquared() > 256f) {
                simulated.setAngularVelocity(angular.multLocal(16 / angular.length()));
            }
        });
    }

    private static final class Flight {
        private Vec3 start;
        private Vec3 velocity;
        private Vec3 impact;
        private Set<Integer> previousHits = new HashSet<>();
    }
}
