package escoria.companion;

import escoria.protocol.ApplicationPaths;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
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
    CompanionMorphology morphology,
    Double anchorX,
    Double anchorY
) {
    public static final double MIN_OPACITY = 0.3;
    public static final double MAX_OPACITY = 1.0;

    public static final boolean DEFAULT_ALWAYS_ON_TOP = true;
    public static final double DEFAULT_OPACITY = 1.0;

    public static final String KEY_ALWAYS_ON_TOP = "alwaysOnTop";
    public static final String KEY_OPACITY = "opacity";
    public static final String KEY_ANCHOR_X = "anchorX";
    public static final String KEY_ANCHOR_Y = "anchorY";

    public static final String KEY_BODY_SHAPE = "morphology.bodyShape";
    public static final String KEY_EYE_SHAPE = "morphology.eyeShape";
    public static final String KEY_PUPIL_SHAPE = "morphology.pupilShape";
    public static final String KEY_BODY_COLOR = "morphology.bodyColor";
    public static final String KEY_EYE_COLOR = "morphology.eyeColor";
    public static final String KEY_PUPIL_COLOR = "morphology.pupilColor";
    public static final String KEY_BODY_SCALE = "morphology.bodyScale";
    public static final String KEY_EYE_SCALE = "morphology.eyeScale";
    public static final String KEY_PUPIL_SCALE = "morphology.pupilScale";
    public static final String KEY_SHADOW_OFFSET_X = "morphology.shadowOffsetX";
    public static final String KEY_SHADOW_OFFSET_Y = "morphology.shadowOffsetY";
    public static final String KEY_AUTOMATIC_SHADOW = "morphology.automaticShadow";
    public static final String KEY_CUSTOM_SHADOW_DARK = "morphology.customShadowDark";
    public static final String KEY_CUSTOM_SHADOW_LIGHT = "morphology.customShadowLight";

    private static final String LEGACY_KEY_PUPIL_SHAPE = "pupilShape";

    public static final CompanionSettings DEFAULT = new CompanionSettings(
        DEFAULT_ALWAYS_ON_TOP,
        DEFAULT_OPACITY,
        CompanionMorphology.DEFAULT,
        null,
        null
    );

    public CompanionSettings {
        opacity = clampOpacity(opacity);
        morphology = morphology != null ? morphology : CompanionMorphology.DEFAULT;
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
        CompanionMorphology morphology
    ) {
        this(alwaysOnTop, opacity, morphology, null, null);
    }

    private static final String TEMPLATE = """
        # Companion settings
        # Presentation and desktop interaction preferences for the escorIA Companion.
        #
        # --- Window & Behavior ---
        # Keep Companion on top: Keep the Companion visible above other desktop windows.
        alwaysOnTop=%s
        # Window opacity: Visibility level of the Companion on the desktop. (%s..%s)
        opacity=%s
        #
        # --- Appearance & Morphology ---
        # Body shape: Geometric silhouette used for the Companion's outer body. [%s]
        morphology.bodyShape=%s
        # Eye shape: Geometric silhouette used for the Companion's eye. [%s]
        morphology.eyeShape=%s
        # Pupil shape: Geometric silhouette used for the Companion's pupil. [%s]
        morphology.pupilShape=%s
        # Body color: Primary fill color for the Companion's body. (#RRGGBB)
        morphology.bodyColor=%s
        # Eye color: Fill color for the Companion's eye. (#RRGGBB)
        morphology.eyeColor=%s
        # Pupil color: Fill color for the Companion's pupil. (#RRGGBB)
        morphology.pupilColor=%s
        # Automatic shadow shading: Automatically derive highlight and shadow tones from the body color.
        morphology.automaticShadow=%s
        #
        # --- Advanced: Morphology & Position ---
        # Custom dark shadow color: Override dark shadow color when automatic shading is turned off. (#RRGGBB)
        # morphology.customShadowDark=
        # Custom highlight color: Override light highlight color when automatic shading is turned off. (#RRGGBB)
        # morphology.customShadowLight=
        # Body scale factor: Relative scale multiplier for the Companion body.
        # morphology.bodyScale=%s
        # Eye scale factor: Relative scale multiplier for the Companion eye.
        # morphology.eyeScale=%s
        # Pupil scale factor: Relative scale multiplier for the Companion pupil.
        # morphology.pupilScale=%s
        # Shadow horizontal offset: Horizontal shadow offset relative to body radius (-0.25..0.25).
        # morphology.shadowOffsetX=%s
        # Shadow vertical offset: Vertical shadow offset relative to body radius (-0.25..0.25).
        # morphology.shadowOffsetY=%s
        # Saved horizontal anchor (X): Last remembered horizontal screen coordinate.
        # anchorX=
        # Saved vertical anchor (Y): Last remembered vertical screen coordinate.
        # anchorY=
        """.formatted(
        DEFAULT.alwaysOnTop(), MIN_OPACITY, MAX_OPACITY, DEFAULT.opacity(),
        shapeChoices(), DEFAULT.morphology().bodyShape(),
        shapeChoices(), DEFAULT.morphology().eyeShape(),
        shapeChoices(), DEFAULT.morphology().pupilShape(),
        DEFAULT.morphology().bodyColorHex(), DEFAULT.morphology().eyeColorHex(),
        DEFAULT.morphology().pupilColorHex(), DEFAULT.morphology().automaticShadow(),
        DEFAULT.morphology().bodyScale(), DEFAULT.morphology().eyeScale(),
        DEFAULT.morphology().pupilScale(), DEFAULT.morphology().shadowOffsetX(),
        DEFAULT.morphology().shadowOffsetY()
    );

    private static String shapeChoices() {
        return java.util.Arrays.stream(CompanionShape.values()).map(Enum::name)
            .collect(java.util.stream.Collectors.joining(" | "));
    }

    public static Path defaultPath() {
        return ApplicationPaths.CONFIGURATION.resolve("companion.properties");
    }

    /** Creates the documented {@code companion.properties} template if absent without touching existing files. */
    public static void ensureTemplate(Path path) throws IOException {
        Objects.requireNonNull(path, "path");
        if (Files.exists(path)) {
            return;
        }
        Path parent = path.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        try {
            Files.writeString(path, TEMPLATE, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
        } catch (FileAlreadyExistsException ignored) {
            // Created concurrently.
        }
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
        var properties = readForUpdate(path);
        settings.writeTo(properties);
        writeProperties(path, properties);
    }

    /** Applies only the Companion's changed preferences to the current owner-editable file. */
    static void saveChanges(Path path, CompanionSettings previous, CompanionSettings updated) throws IOException {
        if (previous.equals(updated)) return;
        var before = new Properties();
        previous.writeTo(before);
        var after = new Properties();
        updated.writeTo(after);
        var keys = new java.util.LinkedHashSet<>(before.stringPropertyNames());
        keys.addAll(after.stringPropertyNames());
        var properties = readForUpdate(path);
        for (String key : keys) {
            String previousValue = before.getProperty(key);
            String newValue = after.getProperty(key);
            if (!Objects.equals(previousValue, newValue)) {
                if (newValue == null) properties.remove(key);
                else properties.setProperty(key, newValue);
            }
        }
        writeProperties(path, properties);
    }

    private static Properties readForUpdate(Path path) throws IOException {
        var properties = new Properties();
        if (Files.isRegularFile(path)) {
            try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                properties.load(reader);
            } catch (IllegalArgumentException malformed) {
                throw new IOException("Cannot preserve malformed Companion settings in " + path, malformed);
            }
        }
        return properties;
    }

    private static void writeProperties(Path path, Properties properties) throws IOException {
        Path absolute = path.toAbsolutePath();
        Path parent = absolute.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        String serialized = serializePreservingComments(path, properties);
        String prefix = "." + absolute.getFileName() + ".tmp.";
        Path tempFile = Files.createTempFile(parent, prefix, ".tmp");
        try {
            Files.writeString(tempFile, serialized, StandardCharsets.UTF_8);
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

    private static String serializePreservingComments(Path existingPath, Properties target) throws IOException {
        var remaining = new java.util.LinkedHashMap<String, String>();
        target.stringPropertyNames().stream()
            .sorted(String.CASE_INSENSITIVE_ORDER)
            .forEach(k -> remaining.put(k, target.getProperty(k, "")));
        if (!Files.isRegularFile(existingPath)) {
            var out = new java.util.ArrayList<String>(remaining.size() + 1);
            out.add("# Companion settings");
            for (var entry : remaining.entrySet()) {
                out.add(formatPropertyLine(entry.getKey(), entry.getValue()));
            }
            return String.join("\n", out) + "\n";
        }
        var lines = Files.readAllLines(existingPath, StandardCharsets.UTF_8);
        var active = readForUpdate(existingPath);
        var out = new java.util.ArrayList<String>(lines.size() + remaining.size());
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            String trimmed = line.strip();
            if (trimmed.isEmpty()) {
                out.add(line);
                continue;
            }
            if (trimmed.startsWith("#") || trimmed.startsWith("!")) {
                String body = trimmed.substring(1).strip();
                int eq = body.indexOf('=');
                if (eq > 0) {
                    String key = body.substring(0, eq).strip();
                    if (!active.containsKey(key) && remaining.containsKey(key)) {
                        out.add(formatPropertyLine(key, remaining.remove(key)));
                        continue;
                    }
                }
                out.add(line);
                continue;
            }
            var block = new java.util.ArrayList<String>();
            block.add(line);
            while (hasContinuation(lines.get(i)) && i + 1 < lines.size()) {
                block.add(lines.get(++i));
            }
            var parsed = new Properties();
            parsed.load(new java.io.StringReader(String.join("\n", block)));
            if (parsed.isEmpty()) out.addAll(block);
            for (String key : parsed.stringPropertyNames()) {
                if (remaining.containsKey(key)) {
                    String value = remaining.remove(key);
                    if (value.equals(parsed.getProperty(key))) out.addAll(block);
                    else out.add(formatPropertyLine(key, value));
                }
            }
        }
        for (var entry : remaining.entrySet()) {
            out.add(formatPropertyLine(entry.getKey(), entry.getValue()));
        }
        return String.join("\n", out) + "\n";
    }

    private static boolean hasContinuation(String line) {
        int slashes = 0;
        for (int i = line.length() - 1; i >= 0 && line.charAt(i) == '\\'; i--) slashes++;
        return (slashes & 1) != 0;
    }

    private static String formatPropertyLine(String key, String value) throws IOException {
        var single = new Properties();
        single.setProperty(key, value == null ? "" : value);
        var writer = new java.io.StringWriter();
        single.store(writer, null);
        return writer.toString().lines().filter(line -> !line.startsWith("#")).findFirst().orElse(key + "=" + value);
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

        String pupilShapeRaw = properties.getProperty(KEY_PUPIL_SHAPE);
        if (pupilShapeRaw == null || pupilShapeRaw.isBlank()) {
            pupilShapeRaw = properties.getProperty(LEGACY_KEY_PUPIL_SHAPE);
        }

        CompanionMorphology def = CompanionMorphology.DEFAULT;
        var morphology = new CompanionMorphology(
            CompanionShape.fromName(properties.getProperty(KEY_BODY_SHAPE), def.bodyShape()),
            CompanionShape.fromName(properties.getProperty(KEY_EYE_SHAPE), def.eyeShape()),
            CompanionShape.fromName(pupilShapeRaw, def.pupilShape()),
            CompanionColors.normalizeHex(properties.getProperty(KEY_BODY_COLOR), def.bodyColorHex()),
            CompanionColors.normalizeHex(properties.getProperty(KEY_EYE_COLOR), def.eyeColorHex()),
            CompanionColors.normalizeHex(properties.getProperty(KEY_PUPIL_COLOR), def.pupilColorHex()),
            parseFiniteDouble(properties.getProperty(KEY_BODY_SCALE), def.bodyScale()),
            parseFiniteDouble(properties.getProperty(KEY_EYE_SCALE), def.eyeScale()),
            parseFiniteDouble(properties.getProperty(KEY_PUPIL_SCALE), def.pupilScale()),
            parseFiniteDouble(properties.getProperty(KEY_SHADOW_OFFSET_X), def.shadowOffsetX()),
            parseFiniteDouble(properties.getProperty(KEY_SHADOW_OFFSET_Y), def.shadowOffsetY()),
            parseBoolean(properties.getProperty(KEY_AUTOMATIC_SHADOW), def.automaticShadow()),
            properties.getProperty(KEY_CUSTOM_SHADOW_DARK),
            properties.getProperty(KEY_CUSTOM_SHADOW_LIGHT)
        );

        Double anchorX = parseOptionalFiniteDouble(properties.getProperty(KEY_ANCHOR_X));
        Double anchorY = parseOptionalFiniteDouble(properties.getProperty(KEY_ANCHOR_Y));
        return new CompanionSettings(alwaysOnTop, opacity, morphology, anchorX, anchorY);
    }

    public void writeTo(Properties properties) {
        Objects.requireNonNull(properties, "properties");
        properties.setProperty(KEY_ALWAYS_ON_TOP, Boolean.toString(alwaysOnTop));
        properties.setProperty(KEY_OPACITY, Double.toString(opacity));

        properties.setProperty(KEY_BODY_SHAPE, morphology.bodyShape().name());
        properties.setProperty(KEY_EYE_SHAPE, morphology.eyeShape().name());
        properties.setProperty(KEY_PUPIL_SHAPE, morphology.pupilShape().name());
        properties.setProperty(KEY_BODY_COLOR, morphology.bodyColorHex());
        properties.setProperty(KEY_EYE_COLOR, morphology.eyeColorHex());
        properties.setProperty(KEY_PUPIL_COLOR, morphology.pupilColorHex());
        properties.setProperty(KEY_BODY_SCALE, Double.toString(morphology.bodyScale()));
        properties.setProperty(KEY_EYE_SCALE, Double.toString(morphology.eyeScale()));
        properties.setProperty(KEY_PUPIL_SCALE, Double.toString(morphology.pupilScale()));
        properties.setProperty(KEY_SHADOW_OFFSET_X, Double.toString(morphology.shadowOffsetX()));
        properties.setProperty(KEY_SHADOW_OFFSET_Y, Double.toString(morphology.shadowOffsetY()));
        properties.setProperty(KEY_AUTOMATIC_SHADOW, Boolean.toString(morphology.automaticShadow()));
        if (!morphology.automaticShadow()
            && morphology.customShadowDarkHex() != null
            && morphology.customShadowLightHex() != null) {
            properties.setProperty(KEY_CUSTOM_SHADOW_DARK, morphology.customShadowDarkHex());
            properties.setProperty(KEY_CUSTOM_SHADOW_LIGHT, morphology.customShadowLightHex());
        } else {
            properties.remove(KEY_CUSTOM_SHADOW_DARK);
            properties.remove(KEY_CUSTOM_SHADOW_LIGHT);
        }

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
        return new CompanionSettings(alwaysOnTop, opacity, morphology, anchorX, anchorY);
    }

    public CompanionSettings withOpacity(double opacity) {
        return new CompanionSettings(alwaysOnTop, opacity, morphology, anchorX, anchorY);
    }

    public CompanionSettings withMorphology(CompanionMorphology morphology) {
        return new CompanionSettings(alwaysOnTop, opacity, morphology, anchorX, anchorY);
    }

    public CompanionSettings withAnchor(Double anchorX, Double anchorY) {
        return new CompanionSettings(alwaysOnTop, opacity, morphology, anchorX, anchorY);
    }

    public CompanionSettings withoutAnchor() {
        return new CompanionSettings(alwaysOnTop, opacity, morphology, null, null);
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
            return Double.isFinite(parsed) ? clampOpacity(parsed) : fallback;
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static double parseFiniteDouble(String raw, double fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            double parsed = Double.parseDouble(raw.trim());
            return Double.isFinite(parsed) ? parsed : fallback;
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
