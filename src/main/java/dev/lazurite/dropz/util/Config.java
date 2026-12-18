package dev.lazurite.dropz.util;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.lazurite.dropz.Dropz;
import net.minecraft.util.Mth;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public final class Config {
    public static final int MIN_CHARGE_TICKS = 1;
    public static final int MAX_CHARGE_TICKS = 20;
    public static final float MIN_DROP_STRENGTH = 0.1f;
    public static final float MAX_DROP_STRENGTH = 2f;

    private static volatile Gameplay gameplay = Gameplay.DEFAULT;
    private static volatile int itemEffectEpoch;
    private static JsonObject document = new JsonObject();

    private Config() {}

    public static Gameplay gameplay() {
        return gameplay;
    }

    public static int itemEffectEpoch() {
        return itemEffectEpoch;
    }

    public static Path getPath() {
        return FMLPaths.CONFIGDIR.get().resolve("dropz.json");
    }

    public static void read() {
        document = readDocument(getPath());
        gameplay = Gameplay.read(document);
        itemEffectEpoch = (int) readNumber(document, "itemEffectEpoch", 0);
        boolean disabledOffline = !gameplay.itemStatusEffects() && readBoolean(document, "itemEffectsWereEnabled", true);
        if (disabledOffline) {
            itemEffectEpoch++;
        }
        if (disabledOffline || !Files.exists(getPath()) || !document.isEmpty() && !document.has("enableSneakingThrows")) {
            save(gameplay);
        }
    }

    public static boolean save(Gameplay settings) {
        var next = document.deepCopy();
        settings.write(next);
        int epoch = itemEffectEpoch + (gameplay.itemStatusEffects() && !settings.itemStatusEffects() ? 1 : 0);
        next.addProperty("itemEffectEpoch", epoch);
        next.addProperty("itemEffectsWereEnabled", settings.itemStatusEffects());
        if (!writeDocument(getPath(), next)) {
            return false;
        }
        document = next;
        itemEffectEpoch = epoch;
        gameplay = settings;
        return true;
    }

    public static JsonObject readDocument(Path path) {
        if (!Files.exists(path)) {
            return new JsonObject();
        }
        try (var reader = Files.newBufferedReader(path)) {
            var root = JsonParser.parseReader(reader);
            return root.isJsonObject() ? root.getAsJsonObject() : new JsonObject();
        } catch (IOException | RuntimeException e) {
            Dropz.LOGGER.warn("Could not read Dropz config {}", path, e);
            return new JsonObject();
        }
    }

    public static boolean writeDocument(Path path, JsonObject json) {
        try {
            Files.createDirectories(path.getParent());
            var temporary = Files.createTempFile(path.getParent(), "dropz-", ".tmp");
            try {
                Files.writeString(temporary, new GsonBuilder().setPrettyPrinting().create().toJson(json) + System.lineSeparator());
                try {
                    Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temporary);
            }
            return true;
        } catch (IOException e) {
            Dropz.LOGGER.warn("Could not write Dropz config {}", path, e);
            return false;
        }
    }

    public static boolean readBoolean(JsonObject config, String key, boolean fallback) {
        var value = config.get(key);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()
                ? value.getAsBoolean() : fallback;
    }

    private static float readNumber(JsonObject config, String key, float fallback) {
        var value = config.get(key);
        if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
            float number = value.getAsFloat();
            return Float.isFinite(number) ? number : fallback;
        }
        return fallback;
    }

    public record Extensions(boolean variableItemMass, boolean massBasedWaterBuoyancy, boolean massBasedLavaBuoyancy,
                             float slowMotionSpeed, boolean thrownItemKnockback, boolean itemPunching,
                             boolean itemLeashing, boolean dispenserLaunching, float dispenserLaunchStrength) {
        public static final Extensions DEFAULT = new Extensions(true, true, true, 0.5f, true, true, true, true, 1.2f);

        public Extensions {
            slowMotionSpeed = Float.isFinite(slowMotionSpeed) ? Mth.clamp(slowMotionSpeed, 0.25f, 1f) : 0.5f;
            dispenserLaunchStrength = Float.isFinite(dispenserLaunchStrength) ? Mth.clamp(dispenserLaunchStrength, 0.2f, 2.5f) : 1.2f;
        }

        private static Extensions read(JsonObject json) {
            return new Extensions(readBoolean(json, "variableItemMass", true),
                    readBoolean(json, "massBasedWaterBuoyancy", true), readBoolean(json, "massBasedLavaBuoyancy", true),
                    readNumber(json, "slowMotionSpeed", 0.5f), readBoolean(json, "thrownItemKnockback", true),
                    readBoolean(json, "itemPunching", true), readBoolean(json, "itemLeashing", true),
                    readBoolean(json, "dispenserLaunching", true), readNumber(json, "dispenserLaunchStrength", 1.2f));
        }

        private void write(JsonObject json) {
            json.addProperty("variableItemMass", variableItemMass);
            json.addProperty("massBasedWaterBuoyancy", massBasedWaterBuoyancy);
            json.addProperty("massBasedLavaBuoyancy", massBasedLavaBuoyancy);
            json.addProperty("slowMotionSpeed", slowMotionSpeed);
            json.addProperty("thrownItemKnockback", thrownItemKnockback);
            json.addProperty("itemPunching", itemPunching);
            json.addProperty("itemLeashing", itemLeashing);
            json.addProperty("dispenserLaunching", dispenserLaunching);
            json.addProperty("dispenserLaunchStrength", dispenserLaunchStrength);
        }
    }

    public record Gameplay(float normalDropStrength, boolean enableSneakingThrows, boolean enableChargedThrowing,
                           int chargeTickInterval, boolean doItemCombination, boolean doBuoyancy,
                           boolean allowPersonalPickupModes, boolean enableEntityInteractions,
                           boolean enableProjectileInteractions, boolean specialItemPhysics, boolean itemStatusEffects,
                           boolean projectileInterception, boolean redstoneInteractions, Extensions extensions) {
        public static final Gameplay DEFAULT = new Gameplay(1, true, true, 5, true, true, true, true, true, true);

        public Gameplay(float normalDropStrength, boolean enableSneakingThrows, boolean enableChargedThrowing,
                        int chargeTickInterval, boolean doItemCombination, boolean doBuoyancy, boolean allowPersonalPickupModes,
                        boolean enableEntityInteractions, boolean enableProjectileInteractions) {
            this(normalDropStrength, enableSneakingThrows, enableChargedThrowing, chargeTickInterval, doItemCombination,
                    doBuoyancy, allowPersonalPickupModes, enableEntityInteractions, enableProjectileInteractions, true);
        }

        public Gameplay(float normalDropStrength, boolean enableSneakingThrows, boolean enableChargedThrowing,
                        int chargeTickInterval, boolean doItemCombination, boolean doBuoyancy, boolean allowPersonalPickupModes,
                        boolean enableEntityInteractions, boolean enableProjectileInteractions, boolean specialItemPhysics) {
            this(normalDropStrength, enableSneakingThrows, enableChargedThrowing, chargeTickInterval, doItemCombination,
                    doBuoyancy, allowPersonalPickupModes, enableEntityInteractions, enableProjectileInteractions, specialItemPhysics, true);
        }

        public Gameplay(float normalDropStrength, boolean enableSneakingThrows, boolean enableChargedThrowing,
                        int chargeTickInterval, boolean doItemCombination, boolean doBuoyancy, boolean allowPersonalPickupModes,
                        boolean enableEntityInteractions, boolean enableProjectileInteractions, boolean specialItemPhysics, boolean itemStatusEffects) {
            this(normalDropStrength, enableSneakingThrows, enableChargedThrowing, chargeTickInterval, doItemCombination,
                    doBuoyancy, allowPersonalPickupModes, enableEntityInteractions, enableProjectileInteractions,
                    specialItemPhysics, itemStatusEffects, true, true);
        }

        public Gameplay(float normalDropStrength, boolean enableSneakingThrows, boolean enableChargedThrowing,
                        int chargeTickInterval, boolean doItemCombination, boolean doBuoyancy, boolean allowPersonalPickupModes,
                        boolean enableEntityInteractions, boolean enableProjectileInteractions, boolean specialItemPhysics,
                        boolean itemStatusEffects, boolean projectileInterception, boolean redstoneInteractions) {
            this(normalDropStrength, enableSneakingThrows, enableChargedThrowing, chargeTickInterval, doItemCombination,
                    doBuoyancy, allowPersonalPickupModes, enableEntityInteractions, enableProjectileInteractions, specialItemPhysics,
                    itemStatusEffects, projectileInterception, redstoneInteractions, Extensions.DEFAULT);
        }

        public Gameplay {
            normalDropStrength = Float.isFinite(normalDropStrength)
                    ? Mth.clamp(normalDropStrength, MIN_DROP_STRENGTH, MAX_DROP_STRENGTH) : 1;
            chargeTickInterval = Mth.clamp(chargeTickInterval, MIN_CHARGE_TICKS, MAX_CHARGE_TICKS);
        }

        public boolean canCharge() {
            return enableSneakingThrows && enableChargedThrowing;
        }

        public static Gameplay read(JsonObject config) {
            boolean legacySneakEnabled = readNumber(config, "yeetMultiplier", 1) != 0;
            return new Gameplay(readNumber(config, "normalDropStrength", 1),
                    readBoolean(config, "enableSneakingThrows", legacySneakEnabled),
                    readBoolean(config, "enableChargedThrowing", true),
                    Math.round(readNumber(config, "chargeTickInterval", 5)),
                    readBoolean(config, "doItemCombination", true),
                    readBoolean(config, "doBuoyancy", true),
                    readBoolean(config, "allowPersonalPickupModes", true),
                    readBoolean(config, "enableEntityInteractions", true),
                    readBoolean(config, "enableProjectileInteractions", true),
                    readBoolean(config, "specialItemPhysics", true), readBoolean(config, "itemStatusEffects", true),
                    readBoolean(config, "projectileInterception", true), readBoolean(config, "redstoneInteractions", true), Extensions.read(config));
        }

        private void write(JsonObject config) {
            config.addProperty("normalDropStrength", normalDropStrength);
            config.addProperty("enableSneakingThrows", enableSneakingThrows);
            config.addProperty("enableChargedThrowing", enableChargedThrowing);
            config.addProperty("chargeTickInterval", chargeTickInterval);
            config.addProperty("doItemCombination", doItemCombination);
            config.addProperty("doBuoyancy", doBuoyancy);
            config.addProperty("allowPersonalPickupModes", allowPersonalPickupModes);
            config.addProperty("enableEntityInteractions", enableEntityInteractions);
            config.addProperty("enableProjectileInteractions", enableProjectileInteractions);
            config.addProperty("specialItemPhysics", specialItemPhysics);
            config.addProperty("itemStatusEffects", itemStatusEffects);
            config.addProperty("projectileInterception", projectileInterception);
            config.addProperty("redstoneInteractions", redstoneInteractions);
            extensions.write(config);
        }
    }
}
