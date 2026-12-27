package escoria.companion;

import java.util.Locale;

/**
 * Geometric silhouette options shared independently by the Companion's body, eye, and pupil.
 */
public enum CompanionShape {
    CIRCLE("Circle"),
    SQUARE("Square"),
    DIAMOND("Diamond"),
    HEX("Hexagon");

    private final String displayName;

    CompanionShape(String displayName) {
        this.displayName = displayName;
    }

    /** Human-readable display label for this shape. */
    public String displayName() {
        return displayName;
    }

    /**
     * Parses a persisted or user-supplied shape name, returning {@code fallback} if unknown.
     */
    public static CompanionShape fromName(String raw, CompanionShape fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        if ("HEXAGON".equals(normalized)) {
            return HEX;
        }
        try {
            return valueOf(normalized);
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }
}
