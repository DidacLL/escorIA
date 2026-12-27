package escoria.companion;

import java.util.Locale;
import java.util.Objects;
import javafx.scene.paint.Color;

/**
 * Linear-RGB tonal decomposition, WCAG contrast ink selection, and hex colour utilities
 * matching the escorIA Companion colour specification.
 */
public final class CompanionColors {
    public static final String DEFAULT_BODY_HEX = "#DDD8C4";
    public static final String DEFAULT_EYE_HEX = "#303736";
    public static final String DEFAULT_PUPIL_HEX = "#CB795B";

    public static final String SAGE_HEX = "#A7B7A7";
    public static final String MIST_HEX = "#B5C9CE";
    public static final String CLAY_HEX = "#D3A99A";
    public static final String GRAPHITE_HEX = "#303736";
    public static final String TERRACOTTA_HEX = "#CB795B";

    public static final String DARK_INK_HEX = "#151918";
    public static final String LIGHT_INK_HEX = "#FFFFFF";

    private static final double DARK_TINT_GAIN = 0.18;
    private static final double DARK_TINT_BIAS = 0.0;
    private static final double LIGHT_TINT_GAIN = 0.28;
    private static final double LIGHT_TINT_BIAS = 0.72;
    private static final double CONTRAST_LUMINANCE_THRESHOLD = 0.179;

    /** Two-tone linear-RGB chromatic impression pair derived from a body colour. */
    public record ShadowTones(String darkHex, String lightHex) {
        public ShadowTones {
            darkHex = normalizeHex(darkHex, DEFAULT_BODY_HEX);
            lightHex = normalizeHex(lightHex, DEFAULT_BODY_HEX);
        }
    }

    private CompanionColors() {
    }

    /**
     * Derives two tinted tonal components from the configured body colour in linear RGB.
     * The result is a crisp two-colour print-like registration, not a blurred drop shadow.
     */
    public static ShadowTones decomposeBody(String hex) {
        String normalized = normalizeHex(hex, DEFAULT_BODY_HEX);
        double[] linear = toLinearRgb(normalized);
        String dark = tint(linear, DARK_TINT_GAIN, DARK_TINT_BIAS);
        String light = tint(linear, LIGHT_TINT_GAIN, LIGHT_TINT_BIAS);
        return new ShadowTones(dark, light);
    }

    /** Selects high-contrast ink hex ({@code #151918} or {@code #FFFFFF}) against {@code bgHex}. */
    public static String contrastInkHex(String bgHex) {
        String normalized = normalizeHex(bgHex, DEFAULT_BODY_HEX);
        double[] linear = toLinearRgb(normalized);
        double luminance = 0.2126 * linear[0] + 0.7152 * linear[1] + 0.0722 * linear[2];
        return luminance > CONTRAST_LUMINANCE_THRESHOLD ? DARK_INK_HEX : LIGHT_INK_HEX;
    }

    /** Selects high-contrast JavaFX {@link Color} against {@code bgHex}. */
    public static Color contrastInkColor(String bgHex) {
        return Color.web(contrastInkHex(bgHex));
    }

    /**
     * Validates and normalizes a {@code #RRGGBB} hex string to uppercase, returning
     * {@code fallback} when {@code raw} is null or malformed.
     */
    public static String normalizeHex(String raw, String fallback) {
        String valid = tryNormalizeHex(raw);
        if (valid != null) {
            return valid;
        }
        String validFallback = tryNormalizeHex(fallback);
        return validFallback != null ? validFallback : fallback;
    }

    /** Converts a JavaFX {@link Color} to uppercase {@code #RRGGBB}. */
    public static String toHex(Color color) {
        Objects.requireNonNull(color, "color");
        int r = clampByte(Math.round(color.getRed() * 255.0));
        int g = clampByte(Math.round(color.getGreen() * 255.0));
        int b = clampByte(Math.round(color.getBlue() * 255.0));
        return String.format(Locale.ROOT, "#%02X%02X%02X", r, g, b);
    }

    /** Parses {@code hex} to a JavaFX {@link Color}, falling back to {@code fallbackHex}. */
    public static Color parseColor(String hex, String fallbackHex) {
        String valid = tryNormalizeHex(hex);
        if (valid == null) {
            valid = tryNormalizeHex(fallbackHex);
        }
        if (valid == null) {
            valid = DEFAULT_BODY_HEX;
        }
        return Color.web(valid);
    }

    private static String tryNormalizeHex(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.length() != 7 || trimmed.charAt(0) != '#') {
            return null;
        }
        for (int i = 1; i < 7; i++) {
            char c = trimmed.charAt(i);
            boolean hexDigit = (c >= '0' && c <= '9')
                || (c >= 'a' && c <= 'f')
                || (c >= 'A' && c <= 'F');
            if (!hexDigit) {
                return null;
            }
        }
        return trimmed.toUpperCase(Locale.ROOT);
    }

    private static double[] toLinearRgb(String normalizedHex) {
        double r = srgbToLinear(Integer.parseInt(normalizedHex.substring(1, 3), 16) / 255.0);
        double g = srgbToLinear(Integer.parseInt(normalizedHex.substring(3, 5), 16) / 255.0);
        double b = srgbToLinear(Integer.parseInt(normalizedHex.substring(5, 7), 16) / 255.0);
        return new double[] { r, g, b };
    }

    private static String tint(double[] linear, double gain, double bias) {
        int r = linearToSrgbByte(linear[0] * gain + bias);
        int g = linearToSrgbByte(linear[1] * gain + bias);
        int b = linearToSrgbByte(linear[2] * gain + bias);
        return String.format(Locale.ROOT, "#%02X%02X%02X", r, g, b);
    }

    private static double srgbToLinear(double v) {
        return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }

    private static int linearToSrgbByte(double v) {
        double clamped = Math.max(0.0, Math.min(1.0, v));
        double srgb = clamped <= 0.0031308
            ? 12.92 * clamped
            : 1.055 * Math.pow(clamped, 1.0 / 2.4) - 0.055;
        return clampByte(Math.round(255.0 * srgb));
    }

    private static int clampByte(long value) {
        return (int) Math.max(0L, Math.min(255L, value));
    }
}
