package escoria.companion;

import java.util.Locale;

/**
 * Presentation mode for the Companion's radially unfolded surface.
 */
public enum SurfaceMode {
    FILLED("Filled"),
    FRAMING("Framing"),
    STRIP("Strip");

    private final String displayName;

    SurfaceMode(String displayName) {
        this.displayName = displayName;
    }

    public boolean isFilled() {
        return this == FILLED;
    }

    public String displayName() {
        return displayName;
    }

    public static SurfaceMode fromName(String raw, SurfaceMode fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }
}
