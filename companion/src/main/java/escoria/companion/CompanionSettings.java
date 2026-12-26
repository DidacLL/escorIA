package escoria.companion;

import escoria.protocol.ApplicationPaths;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Objects;
import java.util.Properties;

/**
 * Immutable persisted configuration for the escorIA Companion.
 * <p>
 * Settings are stored as UTF-8 {@link Properties} at {@link #defaultPath()} while preserving
 * any unrelated keys already present in the file.
 */
public record CompanionSettings(
    boolean alwaysOnTop,
    double opacity,
    SurfaceMode surfaceMode,
    CompanionPalette palette,
    CompanionMorphology.PupilShape pupilShape,
    Double anchorX,
    Double anchorY
) {
    public static final double MIN_OPACITY = 0.3;
    public static final double MAX_OPACITY = 1.0;

    public static final boolean DEFAULT_ALWAYS_ON_TOP = true;
    public static final double DEFAULT_OPACITY = 1.0;
    public static final SurfaceMode DEFAULT_SURFACE_MODE = SurfaceMode.FILLED;
    public static final CompanionPalette DEFAULT_PALETTE = CompanionPalette.MINERAL;
    public static final CompanionMorphology.PupilShape DEFAULT_PUPIL_SHAPE =
        CompanionMorphology.PupilShape.CIRCLE;

    public static final String KEY_ALWAYS_ON_TOP = "alwaysOnTop";
    public static final String KEY_OPACITY = "opacity";
    public static final String KEY_SURFACE_MODE = "surfaceMode";
    public static final String KEY_PALETTE = "palette";
    public static final String KEY_PUPIL_SHAPE = "pupilShape";
    public static final String KEY_ANCHOR_X = "anchorX";
    public static final String KEY_ANCHOR_Y = "anchorY";

    public static final CompanionSettings DEFAULT = new CompanionSettings(
        DEFAULT_ALWAYS_ON_TOP,
        DEFAULT_OPACITY,
        DEFAULT_SURFACE_MODE,
        DEFAULT_PALETTE,
        DEFAULT_PUPIL_SHAPE,
        null,
        null
    );

    public CompanionSettings {
        opacity = clampOpacity(opacity);
        surfaceMode = surfaceMode != null ? surfaceMode : DEFAULT_SURFACE_MODE;
        palette = palette != null ? palette : DEFAULT_PALETTE;
        pupilShape = pupilShape != null ? pupilShape : DEFAULT_PUPIL_SHAPE;
        anchorX = sanitizeFinite(anchorX);
        anchorY = sanitizeFinite(anchorY);
        if (anchorX == null || anchorY == null) {
            anchorX = null;
            anchorY = null;
        }
    }

    public CompanionSettings(
        boolean alwaysOnTop,
        double opacity,
        SurfaceMode surfaceMode,
        CompanionPalette palette,
        CompanionMorphology.PupilShape pupilShape
    ) {
        this(alwaysOnTop, opacity, surfaceMode, palette, pupilShape, null, null);
    }

    public static Path defaultPath() {
        return ApplicationPaths.CONFIGURATION.resolve("companion.properties");
    }

    public static CompanionSettings load() throws IOException {
        return load(defaultPath());
    }

    public static CompanionSettings load(Path path) throws IOException {
        Objects.requireNonNull(path, "path");
        if (!Files.exists(path)) {
            return DEFAULT;
        }
        var properties = new Properties();
        try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            properties.load(reader);
        }
        return fromProperties(properties);
    }

    public static void save(CompanionSettings settings) throws IOException {
        save(defaultPath(), settings);
    }

    public static void save(Path path, CompanionSettings settings) throws IOException {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(settings, "settings");
        var properties = new Properties();
        if (Files.isRegularFile(path)) {
            try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                properties.load(reader);
            } catch (IllegalArgumentException ignored) {
                properties.clear();
            }
        }
        settings.writeTo(properties);
        Path absolute = path.toAbsolutePath();
        Path parent = absolute.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        String prefix = "." + absolute.getFileName() + ".tmp.";
        Path tempFile = Files.createTempFile(parent, prefix, ".tmp");
        try {
            try (var writer = Files.newBufferedWriter(tempFile, StandardCharsets.UTF_8)) {
                properties.store(writer, "Companion settings");
            }
            try {
                Files.move(
                    tempFile,
                    absolute,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                );
            } catch (AtomicMoveNotSupportedException fallback) {
                Files.move(tempFile, absolute, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | RuntimeException | Error failure) {
            try {
                Files.deleteIfExists(tempFile);
            } catch (IOException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }

    public static CompanionSettings fromProperties(Properties properties) {
        Objects.requireNonNull(properties, "properties");
        boolean alwaysOnTop = parseBoolean(
            properties.getProperty(KEY_ALWAYS_ON_TOP),
            DEFAULT_ALWAYS_ON_TOP
        );
        double opacity = parseOpacity(
            properties.getProperty(KEY_OPACITY),
            DEFAULT_OPACITY
        );
        SurfaceMode surfaceMode = SurfaceMode.fromName(
            properties.getProperty(KEY_SURFACE_MODE),
            DEFAULT_SURFACE_MODE
        );
        CompanionPalette palette = CompanionPalette.fromName(
            properties.getProperty(KEY_PALETTE),
            DEFAULT_PALETTE
        );
        CompanionMorphology.PupilShape pupilShape = CompanionMorphology.PupilShape.fromName(
            properties.getProperty(KEY_PUPIL_SHAPE),
            DEFAULT_PUPIL_SHAPE
        );
        Double anchorX = parseOptionalFiniteDouble(properties.getProperty(KEY_ANCHOR_X));
        Double anchorY = parseOptionalFiniteDouble(properties.getProperty(KEY_ANCHOR_Y));
        return new CompanionSettings(
            alwaysOnTop,
            opacity,
            surfaceMode,
            palette,
            pupilShape,
            anchorX,
            anchorY
        );
    }

    public void writeTo(Properties properties) {
        Objects.requireNonNull(properties, "properties");
        properties.setProperty(KEY_ALWAYS_ON_TOP, Boolean.toString(alwaysOnTop));
        properties.setProperty(KEY_OPACITY, Double.toString(opacity));
        properties.setProperty(KEY_SURFACE_MODE, surfaceMode.name());
        properties.setProperty(KEY_PALETTE, palette.name());
        properties.setProperty(KEY_PUPIL_SHAPE, pupilShape.name());
        if (hasAnchor()) {
            properties.setProperty(KEY_ANCHOR_X, Double.toString(anchorX));
            properties.setProperty(KEY_ANCHOR_Y, Double.toString(anchorY));
        } else {
            properties.remove(KEY_ANCHOR_X);
            properties.remove(KEY_ANCHOR_Y);
        }
    }

    public boolean hasAnchor() {
        return anchorX != null && anchorY != null;
    }

    public CompanionSettings withAlwaysOnTop(boolean alwaysOnTop) {
        return new CompanionSettings(
            alwaysOnTop,
            opacity,
            surfaceMode,
            palette,
            pupilShape,
            anchorX,
            anchorY
        );
    }

    public CompanionSettings withOpacity(double opacity) {
        return new CompanionSettings(
            alwaysOnTop,
            opacity,
            surfaceMode,
            palette,
            pupilShape,
            anchorX,
            anchorY
        );
    }

    public CompanionSettings withSurfaceMode(SurfaceMode surfaceMode) {
        return new CompanionSettings(
            alwaysOnTop,
            opacity,
            surfaceMode,
            palette,
            pupilShape,
            anchorX,
            anchorY
        );
    }

    public CompanionSettings withPalette(CompanionPalette palette) {
        return new CompanionSettings(
            alwaysOnTop,
            opacity,
            surfaceMode,
            palette,
            pupilShape,
            anchorX,
            anchorY
        );
    }

    public CompanionSettings withPupilShape(CompanionMorphology.PupilShape pupilShape) {
        return new CompanionSettings(
            alwaysOnTop,
            opacity,
            surfaceMode,
            palette,
            pupilShape,
            anchorX,
            anchorY
        );
    }

    public CompanionSettings withAnchor(Double anchorX, Double anchorY) {
        return new CompanionSettings(
            alwaysOnTop,
            opacity,
            surfaceMode,
            palette,
            pupilShape,
            anchorX,
            anchorY
        );
    }

    public CompanionSettings withoutAnchor() {
        return new CompanionSettings(
            alwaysOnTop,
            opacity,
            surfaceMode,
            palette,
            pupilShape,
            null,
            null
        );
    }

    public CompanionMorphology applyTo(CompanionMorphology morphology) {
        Objects.requireNonNull(morphology, "morphology");
        return morphology.withPalette(palette).withPupilShape(pupilShape);
    }

    public static double clampOpacity(double value) {
        if (!Double.isFinite(value)) {
            return DEFAULT_OPACITY;
        }
        return Math.max(MIN_OPACITY, Math.min(MAX_OPACITY, value));
    }

    private static boolean parseBoolean(String raw, boolean fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        if ("true".equals(normalized)) {
            return true;
        }
        if ("false".equals(normalized)) {
            return false;
        }
        return fallback;
    }

    private static double parseOpacity(String raw, double fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            double parsed = Double.parseDouble(raw.trim());
            if (!Double.isFinite(parsed)) {
                return fallback;
            }
            return clampOpacity(parsed);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static Double parseOptionalFiniteDouble(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            double parsed = Double.parseDouble(raw.trim());
            return Double.isFinite(parsed) ? parsed : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static Double sanitizeFinite(Double value) {
        if (value == null || !Double.isFinite(value)) {
            return null;
        }
        return value;
    }
}
