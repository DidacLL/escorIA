package escoria.companion;

import java.util.Locale;

/**
 * All 31 accepted procedural gestures of the escorIA Companion, matching the
 * 27 Dec motion design specification.
 */
public enum CompanionGesture {
    NEUTRAL,
    IDLE,
    WAKE,
    SHUTDOWN,
    ATTENTION,
    SCEPTICAL,
    REST,
    BLINK,
    CONCERN,
    LISTENING,
    CURIOUS,
    ACTIVITY,
    SURPRISE,
    AFFIRM,
    NEGATE,
    TURN,
    HOVER,
    CLICK,
    DOUBLE_CLICK,
    PRESS,
    DRAG,
    SUCCESS,
    FAILURE,
    WAIT,
    SLEEP,
    DISCONNECT,
    COMMUNICATE,
    PRESENT,
    MENU,
    SEARCH,
    CORNER;

    /** Whether this gesture opens an attached UI surface ({@code COMMUNICATE}, {@code PRESENT}, {@code MENU}, {@code SEARCH}). */
    public boolean isSurfaceGesture() {
        return switch (this) {
            case COMMUNICATE, PRESENT, MENU, SEARCH -> true;
            default -> false;
        };
    }

    /** Whether this gesture unfolds a full 90-degree radial panel ({@code PRESENT}, {@code MENU}, {@code SEARCH}). */
    public boolean isRadialPanel() {
        return switch (this) {
            case PRESENT, MENU, SEARCH -> true;
            default -> false;
        };
    }

    /** Whether this gesture loops continuously while active. */
    public boolean isLooping() {
        return switch (this) {
            case IDLE, ACTIVITY, WAIT, LISTENING, SLEEP, DISCONNECT -> true;
            default -> false;
        };
    }

    /** Default cycle or transition duration in seconds matching {@code durationFor(a)}. */
    public double defaultDurationSeconds() {
        return switch (this) {
            case PRESENT, MENU, SEARCH, COMMUNICATE, CORNER -> 4.5;
            case IDLE -> 8.0;
            case BLINK -> 1.5;
            case TURN -> 3.2;
            case CLICK -> 1.1;
            case DOUBLE_CLICK -> 1.4;
            default -> 2.9;
        };
    }

    /** Parses a gesture name (including the study alias {@code "double"}), returning {@code fallback} if unknown. */
    public static CompanionGesture fromName(String raw, CompanionGesture fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        if ("DOUBLE".equals(normalized)) {
            return DOUBLE_CLICK;
        }
        try {
            return valueOf(normalized);
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }
}
