package dev.lazurite.dropz.effect;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.alchemy.PotionContents;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class ItemEffectDelivery {
    private ItemEffectDelivery() {}

    public static List<MobEffectInstance> supported(Iterable<MobEffectInstance> source) {
        List<MobEffectInstance> effects = null;
        for (var effect : source) {
            if (ItemEffects.supports(effect.getEffect())) {
                if (effects == null) {
                    effects = new ArrayList<>(2);
                }
                effects.add(effect);
            }
        }
        return effects == null ? List.of() : effects;
    }

    /** Vanilla scales built-in potion durations differently from custom effect contents. */
    public static List<MobEffectInstance> fromContents(PotionContents source, int divisor) {
        if (!source.hasEffects()) {
            return List.of();
        }
        List<MobEffectInstance> effects = new ArrayList<>(2);
        source.potion().ifPresent(potion -> {
            for (var effect : potion.value().getEffects()) {
                if (ItemEffects.supports(effect.getEffect())) {
                    int duration = effect.getDuration();
                    if (duration > 0) {
                        duration = Math.max(1, duration / divisor);
                    }
                    effects.add(new MobEffectInstance(effect.getEffect(), duration, effect.getAmplifier(), effect.isAmbient(),
                            effect.isVisible(), effect.showIcon()));
                }
            }
        });
        for (var effect : source.customEffects()) {
            if (ItemEffects.supports(effect.getEffect())) {
                effects.add(effect);
            }
        }
        return effects;
    }

    public static boolean apply(ItemEntity item, List<MobEffectInstance> effects) {
        return apply(item, effects, 1, 0);
    }

    private static boolean apply(ItemEntity item, List<MobEffectInstance> effects, double scale, int minimumDuration) {
        boolean changed = false;
        for (var effect : effects) {
            int duration = effect.getDuration();
            if (duration > 0) {
                duration = (int) (duration * scale + 0.5);
                if (duration <= minimumDuration) {
                    continue;
                }
            }
            changed |= ItemEffects.store(item, effect, duration);
        }
        if (changed) {
            ItemEffects.refresh(item);
        }
        return changed;
    }

    public static void splash(ThrownPotion potion, Entity directHit, Iterable<MobEffectInstance> contents) {
        var effects = supported(contents);
        if (effects.isEmpty()) {
            return;
        }
        for (var item : potion.level().getEntitiesOfClass(ItemEntity.class,
                potion.getBoundingBox().inflate(4, 2, 4), ItemEntity::isAlive)) {
            double squared = potion.distanceToSqr(item);
            if (squared < 16) {
                apply(item, effects, directHit == item ? 1 : 1 - Math.sqrt(squared) / 4, 20);
            }
        }
    }

    public static void linger(AreaEffectCloud cloud, List<MobEffectInstance> effects, Map<Entity, Integer> victims, int delay) {
        if (effects.isEmpty()) {
            return;
        }
        float radius = cloud.getRadius();
        for (var item : cloud.level().getEntitiesOfClass(ItemEntity.class, cloud.getBoundingBox().inflate(0, 0.65, 0), ItemEntity::isAlive)) {
            double dx = item.getX() - cloud.getX();
            double dz = item.getZ() - cloud.getZ();
            if (dx * dx + dz * dz > radius * radius || victims.containsKey(item)) {
                continue;
            }
            apply(item, effects);
            victims.put(item, cloud.tickCount + delay);
            radius += cloud.getRadiusOnUse();
            if (radius < 0.5f) {
                cloud.discard();
                return;
            }
            cloud.setRadius(radius);
            if (cloud.getDurationOnUse() != 0) {
                int duration = cloud.getDuration() + cloud.getDurationOnUse();
                cloud.setDuration(duration);
                if (duration <= 0) {
                    cloud.discard();
                    return;
                }
            }
        }
    }
}
