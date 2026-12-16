package dev.lazurite.dropz.util;

import com.google.gson.JsonObject;
import net.neoforged.fml.loading.FMLPaths;

import java.nio.file.Path;

public final class ClientConfig {
    private static Preferences preferences = Preferences.DEFAULT;
    private static JsonObject document = new JsonObject();

    private ClientConfig() {}

    private static Path path() {
        return FMLPaths.CONFIGDIR.get().resolve("dropz-client.json");
    }

    public static void read() {
        document = Config.readDocument(path());
        preferences = new Preferences(Config.readBoolean(document, "showChargeIndicator", true),
                Config.readBoolean(document, "playChargeSounds", true));
    }

    public static Preferences preferences() {
        return preferences;
    }

    public static boolean save(Preferences value) {
        var next = document.deepCopy();
        next.addProperty("showChargeIndicator", value.showChargeIndicator());
        next.addProperty("playChargeSounds", value.playChargeSounds());
        if (!Config.writeDocument(path(), next)) {
            return false;
        }
        document = next;
        preferences = value;
        return true;
    }

    public record Preferences(boolean showChargeIndicator, boolean playChargeSounds) {
        public static final Preferences DEFAULT = new Preferences(true, true);
    }
}
