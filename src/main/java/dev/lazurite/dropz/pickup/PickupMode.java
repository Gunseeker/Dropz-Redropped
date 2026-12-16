package dev.lazurite.dropz.pickup;

import java.util.Locale;

public enum PickupMode {
    AUTOMATIC,
    SNEAK,
    RIGHT_CLICK,
    SNEAK_OR_RIGHT_CLICK;

    public boolean allowsTouch(boolean sneaking) {
        return this == AUTOMATIC || sneaking && (this == SNEAK || this == SNEAK_OR_RIGHT_CLICK);
    }

    public boolean allowsClick() {
        return this == RIGHT_CLICK || this == SNEAK_OR_RIGHT_CLICK;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static PickupMode fromId(String id) {
        for (var mode : values()) {
            if (mode.id().equals(id)) {
                return mode;
            }
        }
        return AUTOMATIC;
    }
}
