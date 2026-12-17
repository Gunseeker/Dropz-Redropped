package dev.lazurite.dropz.effect;

import dev.lazurite.dropz.network.ItemEffectNetworking;
import dev.lazurite.dropz.util.Config;
import dev.lazurite.rayon.impl.bullet.collision.body.ElementRigidBody;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;

/** Holds only Dropz-managed effects; vanilla entity flags and stack components remain independent. */
public final class ItemEffects {
    public static final int GLOWING = 1;
    public static final int INVISIBLE = 2;
    public static final int FIRE_RESISTANT = 4;
    public static final int AMBIENT = 8;
    public static final int NO_PARTICLES = -1;

    private static final int SLOW_SHIFT = 4;
    private static final int LEVITATION_SHIFT = 8;
    private static final int PHYSICS_BITS = 0xff0;
    private static final int PARTICLES = 1 << 8;
    private static final int AMBIENT_EFFECT = 1 << 9;
    private static final String SAVE_KEY = "DropzItemEffects";

    private enum Type {
        GLOW(MobEffects.GLOWING, GLOWING), HIDE(MobEffects.INVISIBILITY, INVISIBLE),
        SLOW(MobEffects.SLOW_FALLING, 0), LIFT(MobEffects.LEVITATION, 0),
        FIRE(MobEffects.FIRE_RESISTANCE, FIRE_RESISTANT);

        final Holder<MobEffect> effect;
        final int flag;

        Type(Holder<MobEffect> effect, int flag) {
            this.effect = effect;
            this.flag = flag;
        }
    }

    private static final Type[] TYPES = Type.values();

    private ItemEffects() {}

    public static boolean supports(Holder<MobEffect> effect) {
        return type(effect) != null;
    }

    private static Type type(Holder<MobEffect> effect) {
        for (var type : TYPES) {
            if (type.effect.equals(effect)) {
                return type;
            }
        }
        return null;
    }

    public static boolean has(ItemEntity item, int flag) {
        return (((ItemEffectAccess) item).dropz$getEffectFlags() & flag) != 0
                && (item.level().isClientSide() || Config.gameplay().itemStatusEffects());
    }

    public static boolean apply(ItemEntity item, MobEffectInstance effect) {
        if (!store(item, effect, effect.getDuration())) {
            return false;
        }
        refresh(item);
        return true;
    }

    static boolean store(ItemEntity item, MobEffectInstance effect, int duration) {
        var type = type(effect.getEffect());
        if (type == null || duration == 0 || !item.isAlive() || item.level().isClientSide()
                || !Config.gameplay().itemStatusEffects()) {
            return false;
        }
        var access = (ItemEffectAccess) item;
        var state = access.dropz$getEffectState();
        long now = item.level().getGameTime();
        int epoch = Config.itemEffectEpoch();
        if (state == null || state.epoch != epoch) {
            state = new State(epoch);
            access.dropz$setEffectState(state);
        }
        int slot = type.ordinal();
        long expires = duration < 0 ? Long.MAX_VALUE : now + duration;
        long old = state.expires[slot];
        int amplifier = Math.clamp(effect.getAmplifier(), 0, 255);
        int previous = state.options[slot] & 255;
        if (old > now && (previous > amplifier || previous == amplifier && old > expires)) {
            return false;
        }
        state.expires[slot] = expires;
        state.options[slot] = amplifier | (effect.isVisible() ? PARTICLES : 0) | (effect.isAmbient() ? AMBIENT_EFFECT : 0);
        return true;
    }

    public static void tick(ItemEntity item) {
        var state = ((ItemEffectAccess) item).dropz$getEffectState();
        if (state != null && (state.nextExpiry <= item.level().getGameTime() || state.epoch != Config.itemEffectEpoch()
                || !Config.gameplay().itemStatusEffects())) {
            refresh(item);
        }
    }

    static void refresh(ItemEntity item) {
        var access = (ItemEffectAccess) item;
        var state = access.dropz$getEffectState();
        int flags = 0;
        int color = NO_PARTICLES;
        long next = Long.MAX_VALUE;
        boolean active = false;
        if (state != null && state.epoch == Config.itemEffectEpoch() && Config.gameplay().itemStatusEffects()) {
            int red = 0, green = 0, blue = 0, weight = 0;
            boolean ambient = true;
            long now = item.level().getGameTime();
            for (var type : TYPES) {
                int i = type.ordinal();
                long until = state.expires[i];
                if (until <= now) {
                    state.expires[i] = 0;
                    continue;
                }
                active = true;
                next = Math.min(next, until);
                flags |= type.flag;
                int options = state.options[i];
                int power = Math.min((options & 255) + 1, 15);
                if (type == Type.SLOW) {
                    flags |= power << SLOW_SHIFT;
                } else if (type == Type.LIFT) {
                    flags |= power << LEVITATION_SHIFT;
                }
                if ((options & PARTICLES) != 0) {
                    int count = (options & 255) + 1;
                    int rgb = type.effect.value().getColor();
                    red += count * (rgb >> 16 & 255);
                    green += count * (rgb >> 8 & 255);
                    blue += count * (rgb & 255);
                    weight += count;
                    ambient &= (options & AMBIENT_EFFECT) != 0;
                }
            }
            if (weight > 0) {
                color = (red / weight << 16) | (green / weight << 8) | (blue / weight);
                if (ambient) {
                    flags |= AMBIENT;
                }
            }
        }
        if (active) {
            state.nextExpiry = next;
        } else {
            access.dropz$setEffectState(null);
        }
        if (updateAppearance(item, flags, color)) {
            ItemEffectNetworking.broadcast(item, flags, color);
        }
    }

    public static boolean updateAppearance(ItemEntity item, int flags, int color) {
        var access = (ItemEffectAccess) item;
        int previous = access.dropz$getEffectFlags();
        if (previous == flags && access.dropz$getEffectColor() == color) {
            return false;
        }
        access.dropz$setEffectAppearance(flags, color);
        if (((previous ^ flags) & PHYSICS_BITS) != 0) {
            var body = access.dropz$getEffectBody();
            if (body != null) {
                body.getSpace().updateEntityBody(body, target -> applyToBody(target, flags));
            }
        }
        return true;
    }

    public static void applyToBody(ElementRigidBody body, int flags) {
        int slow = flags >> SLOW_SHIFT & 15;
        int levitation = flags >> LEVITATION_SHIFT & 15;
        body.setVerticalEffects(slow == 0 ? 0 : Math.min(2.35f, 1.60f + (slow - 1) * 0.15f),
                Math.min(4.5f, 0.90f * levitation));
    }

    public static void save(ItemEntity item, CompoundTag tag) {
        var state = ((ItemEffectAccess) item).dropz$getEffectState();
        if (state != null && Config.gameplay().itemStatusEffects() && state.epoch == Config.itemEffectEpoch()) {
            var effects = new CompoundTag();
            effects.putInt("Version", 1);
            effects.putInt("Epoch", state.epoch);
            for (var type : TYPES) {
                int index = type.ordinal();
                if (state.expires[index] > item.level().getGameTime()) {
                    var entry = new CompoundTag();
                    entry.putLong("Until", state.expires[index]);
                    entry.putInt("Options", state.options[index]);
                    effects.put(type.effect.unwrapKey().orElseThrow().location().toString(), entry);
                }
            }
            tag.put(SAVE_KEY, effects);
        }
    }

    public static void load(ItemEntity item, CompoundTag tag) {
        var access = (ItemEffectAccess) item;
        boolean previouslyAffected = access.dropz$getEffectState() != null;
        access.dropz$setEffectState(null);
        if (Config.gameplay().itemStatusEffects() && tag.contains(SAVE_KEY, Tag.TAG_COMPOUND)) {
            var saved = tag.getCompound(SAVE_KEY);
            int epoch = saved.getInt("Epoch");
            if (epoch == Config.itemEffectEpoch()) {
                if (saved.getInt("Version") == 1) {
                    var state = new State(epoch);
                    for (var type : TYPES) {
                        var entry = saved.getCompound(type.effect.unwrapKey().orElseThrow().location().toString());
                        state.expires[type.ordinal()] = entry.getLong("Until");
                        state.options[type.ordinal()] = entry.getInt("Options") & 1023;
                    }
                    access.dropz$setEffectState(state);
                } else if (!saved.contains("Version")) {
                    // 1.5.0-alpha stored five parallel slots in this fixed historical order.
                    var ends = saved.getLongArray("Until");
                    var options = saved.getIntArray("Options");
                    var legacy = new Type[]{Type.GLOW, Type.HIDE, Type.SLOW, Type.LIFT, Type.FIRE};
                    if (ends.length == legacy.length && options.length == legacy.length) {
                        var state = new State(epoch);
                        for (int i = 0; i < legacy.length; i++) {
                            state.expires[legacy[i].ordinal()] = ends[i];
                            state.options[legacy[i].ordinal()] = options[i] & 1023;
                        }
                        access.dropz$setEffectState(state);
                    }
                }
            }
        }
        if (previouslyAffected || access.dropz$getEffectState() != null) {
            refresh(item);
        }
    }

    public static boolean canMerge(ItemEntity first, ItemEntity second) {
        var a = ((ItemEffectAccess) first).dropz$getEffectState();
        var b = ((ItemEffectAccess) second).dropz$getEffectState();
        if (a == null && b == null || !Config.gameplay().itemStatusEffects()) {
            return true;
        }
        long time = first.level().getGameTime();
        int epoch = Config.itemEffectEpoch();
        for (int i = 0; i < TYPES.length; i++) {
            long one = a == null || a.epoch != epoch ? 0 : a.expires[i];
            long two = b == null || b.epoch != epoch ? 0 : b.expires[i];
            if (one > time || two > time) {
                if (one <= time || two <= time || a.options[i] != b.options[i] || Math.abs(one - two) > 20) {
                    return false;
                }
            }
        }
        return true;
    }

    public static void shortenMerge(ItemEntity first, ItemEntity second) {
        var a = ((ItemEffectAccess) first).dropz$getEffectState();
        var b = ((ItemEffectAccess) second).dropz$getEffectState();
        if (a != null && b != null && a.epoch == b.epoch && a.epoch == Config.itemEffectEpoch()) {
            for (int i = 0; i < TYPES.length; i++) {
                long expiry = Math.min(a.expires[i], b.expires[i]);
                a.expires[i] = expiry;
                b.expires[i] = expiry;
                if (expiry > 0) {
                    a.nextExpiry = Math.min(expiry, a.nextExpiry);
                    b.nextExpiry = Math.min(expiry, b.nextExpiry);
                }
            }
        }
    }

    public static final class State {
        private final int epoch;
        private final long[] expires;
        private final int[] options;
        private long nextExpiry;

        private State(int epoch) {
            this(epoch, new long[TYPES.length], new int[TYPES.length]);
        }

        private State(int epoch, long[] expires, int[] options) {
            this.epoch = epoch;
            this.expires = expires;
            this.options = options;
        }
    }
}
