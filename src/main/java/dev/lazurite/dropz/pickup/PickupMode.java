package dev.lazurite.dropz.pickup;

import java.util.Locale;

public enum PickupMode {
    AUTOMATIC,
    SNEAK,
    USE,
    SNEAK_OR_USE,
    SNEAK_AND_USE,
    DISABLED;

    public boolean allowsTouch(boolean sneaking) {
        return this == AUTOMATIC || sneaking && (this == SNEAK || this == SNEAK_OR_USE);
    }

    public boolean allowsUse(boolean sneaking) {
        return this == USE || this == SNEAK_OR_USE || sneaking && this == SNEAK_AND_USE;
    }

    public PickupMode forLegacyServer() {
        return this == SNEAK_AND_USE || this == DISABLED ? AUTOMATIC : this;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static PickupMode fromId(String id) {
        if ("right_click".equals(id)) {
            return USE;
        }
        if ("sneak_or_right_click".equals(id)) {
            return SNEAK_OR_USE;
        }
        for (var mode : values()) {
            if (mode.id().equals(id)) {
                return mode;
            }
        }
        return AUTOMATIC;
    }
}
