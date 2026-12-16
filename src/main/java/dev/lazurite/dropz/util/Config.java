package dev.lazurite.dropz.util;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.lazurite.dropz.Dropz;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class Config {
    public static float yeetMultiplier = 1.0f;
    public static boolean doItemCombination = true;
    public static boolean doBuoyancy = true;

    private Config() {}

    public static Path getPath() {
        return FMLPaths.CONFIGDIR.get().resolve(Dropz.MODID + ".json");
    }

    public static void write() {
        var path = getPath();
        var config = new JsonObject();
        config.addProperty("yeetMultiplier", yeetMultiplier);
        config.addProperty("doItemCombination", doItemCombination);
        config.addProperty("doBuoyancy", doBuoyancy);

        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, config.toString());
        } catch (IOException e) {
            Dropz.LOGGER.warn("Could not write Dropz config {}", path, e);
        }
    }

    public static void read() {
        var path = getPath();
        if (!Files.exists(path)) {
            write();
            return;
        }

        try (var reader = Files.newBufferedReader(path)) {
            var config = JsonParser.parseReader(reader).getAsJsonObject();
            var multiplier = config.get("yeetMultiplier");
            if (multiplier != null && multiplier.isJsonPrimitive() && multiplier.getAsJsonPrimitive().isNumber()) {
                float value = multiplier.getAsFloat();
                if (Float.isFinite(value) && value >= 0 && Float.isFinite(value * 16)) {
                    yeetMultiplier = value;
                }
            }
            doItemCombination = readBoolean(config, "doItemCombination", doItemCombination);
            doBuoyancy = readBoolean(config, "doBuoyancy", doBuoyancy);
        } catch (IOException | JsonParseException | IllegalStateException e) {
            Dropz.LOGGER.warn("Could not read Dropz config {}", path, e);
        }
    }

    private static boolean readBoolean(JsonObject config, String key, boolean fallback) {
        var value = config.get(key);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()
                ? value.getAsBoolean() : fallback;
    }
}

