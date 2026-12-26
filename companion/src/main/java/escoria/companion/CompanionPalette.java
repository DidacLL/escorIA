package escoria.companion;

import java.util.Locale;
import java.util.Objects;
import javafx.scene.paint.Color;

/**
 * Consolidated color tokens and selectable visual presets for the geometric Companion.
 * <p>
 * Presets pair an individual creature palette with a legible opaque surface palette
 * grounded in the Mineral / Sage / Mist / Clay / Terracotta / Graphite tokens.
 */
public enum CompanionPalette {
    MINERAL(
        CompanionPalette.MINERAL_HEX,
        CompanionPalette.GRAPHITE_HEX,
        CompanionPalette.TERRACOTTA_HEX,
        CompanionPalette.MINERAL_HEX,
        CompanionPalette.SAGE_HEX,
        CompanionPalette.TERRACOTTA_HEX,
        CompanionPalette.GRAPHITE_HEX
    ),
    SAGE(
        CompanionPalette.SAGE_HEX,
        CompanionPalette.GRAPHITE_HEX,
        CompanionPalette.MINERAL_HEX,
        CompanionPalette.MINERAL_HEX,
        CompanionPalette.SAGE_HEX,
        CompanionPalette.TERRACOTTA_HEX,
        CompanionPalette.GRAPHITE_HEX
    ),
    MIST(
        CompanionPalette.MIST_HEX,
        CompanionPalette.GRAPHITE_HEX,
        CompanionPalette.MINERAL_HEX,
        CompanionPalette.MINERAL_HEX,
        CompanionPalette.SAGE_HEX,
        CompanionPalette.TERRACOTTA_HEX,
        CompanionPalette.GRAPHITE_HEX
    ),
    CLAY(
        CompanionPalette.CLAY_HEX,
        CompanionPalette.GRAPHITE_HEX,
        CompanionPalette.MINERAL_HEX,
        CompanionPalette.MINERAL_HEX,
        CompanionPalette.SAGE_HEX,
        CompanionPalette.TERRACOTTA_HEX,
        CompanionPalette.GRAPHITE_HEX
    );

    public static final String MINERAL_HEX = "#DDD8C4";
    public static final String SAGE_HEX = "#A7B7A7";
    public static final String MIST_HEX = "#B5C9CE";
    public static final String CLAY_HEX = "#D3A99A";
    public static final String TERRACOTTA_HEX = "#CB795B";
    public static final String GRAPHITE_HEX = "#303736";

    private final String bodyHex;
    private final String scleraHex;
    private final String irisHex;
    private final String surfaceFillHex;
    private final String surfaceBorderHex;
    private final String accentHex;
    private final String textHex;

    private final Color bodyColor;
    private final Color scleraColor;
    private final Color irisColor;
    private final Color surfaceFillColor;
    private final Color surfaceBorderColor;
    private final Color accentColor;
    private final Color textColor;

    CompanionPalette(
        String bodyHex,
        String scleraHex,
        String irisHex,
        String surfaceFillHex,
        String surfaceBorderHex,
        String accentHex,
        String textHex
    ) {
        this.bodyHex = bodyHex;
        this.scleraHex = scleraHex;
        this.irisHex = irisHex;
        this.surfaceFillHex = surfaceFillHex;
        this.surfaceBorderHex = surfaceBorderHex;
        this.accentHex = accentHex;
        this.textHex = textHex;

        this.bodyColor = Color.web(bodyHex);
        this.scleraColor = Color.web(scleraHex);
        this.irisColor = Color.web(irisHex);
        this.surfaceFillColor = Color.web(surfaceFillHex);
        this.surfaceBorderColor = Color.web(surfaceBorderHex);
        this.accentColor = Color.web(accentHex);
        this.textColor = Color.web(textHex);
    }

    public Color bodyColor() {
        return bodyColor;
    }

    public Color scleraColor() {
        return scleraColor;
    }

    public Color irisColor() {
        return irisColor;
    }

    public Color surfaceFillColor() {
        return surfaceFillColor;
    }

    public Color surfaceBorderColor() {
        return surfaceBorderColor;
    }

    public Color accentColor() {
        return accentColor;
    }

    public Color textColor() {
        return textColor;
    }

    public String bodyHex() {
        return bodyHex;
    }

    public String scleraHex() {
        return scleraHex;
    }

    public String irisHex() {
        return irisHex;
    }

    public String surfaceFillHex() {
        return surfaceFillHex;
    }

    public String surfaceBorderHex() {
        return surfaceBorderHex;
    }

    public String accentHex() {
        return accentHex;
    }

    public String textHex() {
        return textHex;
    }

    public static Color color(String hex) {
        return Color.web(Objects.requireNonNull(hex, "hex"));
    }

    public static CompanionPalette fromName(String raw, CompanionPalette fallback) {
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
