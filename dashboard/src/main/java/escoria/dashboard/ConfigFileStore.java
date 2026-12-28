package escoria.dashboard;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Discovers, parses, validates, and saves ordinary owner-editable configuration and information
 * files directly under local directories (no Core protocol changes or hardcoded schemas required).
 */
final class ConfigFileStore {

    enum Kind {
        PROPERTIES,
        JSON,
        TEXT,
        BINARY
    }

    /**
     * One property entry parsed purely from a {@code .properties} file (including commented
     * template lines {@code # key=default} and self-describing {@code #} comments).
     */
    record PropertyEntry(
        String key,
        String value,
        String defaultValue,
        String section,
        String title,
        String description,
        List<String> choices,
        Double min,
        Double max,
        String hint,
        boolean advanced,
        boolean active
    ) {
        PropertyEntry(String key, String value, String defaultValue, String description, boolean active) {
            this(key, value, defaultValue, "", "", description == null ? "" : description,
                List.of(), null, null, "", false, active);
        }

        PropertyEntry withValue(String newValue, boolean newActive) {
            return new PropertyEntry(
                key, newValue, defaultValue, section, title, description,
                choices, min, max, hint, advanced, newActive
            );
        }
    }

    private static final Pattern COMMENTED_PROPERTY =
        Pattern.compile("^([A-Za-z][A-Za-z0-9_.-]*)\\s*=(.*)$");
    private static final Pattern SECTION_HEADER =
        Pattern.compile("^-{2,}\\s*(.+?)\\s*-{2,}$");
    private static final Pattern CHOICES_TAG =
        Pattern.compile("\\[([^\\]]+\\|[^\\]]+)\\]");
    private static final Pattern RANGE_TAG =
        Pattern.compile("\\((-?\\d+(?:\\.\\d+)?)\\.\\.(-?\\d+(?:\\.\\d+)?)\\)");
    private static final Pattern HINT_TAG =
        Pattern.compile("\\((file|folder|shortcut|#RRGGBB)\\)", Pattern.CASE_INSENSITIVE);

    private static final ObjectMapper JSON = JsonMapper.builder().build();

    private static final Set<String> TEXT_EXTENSIONS = Set.of(
        "txt", "md", "markdown", "yaml", "yml", "toml", "ini", "cfg", "conf", "csv", "tsv", "xml", "log", "java"
    );

    private ConfigFileStore() {}

    static List<Path> discover(Path root) {
        if (root == null || !Files.isDirectory(root)) {
            return List.of();
        }
        try (Stream<Path> stream = Files.walk(root)) {
            return stream
                .filter(Files::isRegularFile)
                .sorted(Comparator.comparing(p -> root.relativize(p).toString().toLowerCase(Locale.ROOT)))
                .toList();
        } catch (IOException unreadable) {
            return List.of();
        }
    }

    static Kind kindOf(Path file) {
        String name = file.getFileName() == null ? "" : file.getFileName().toString().toLowerCase(Locale.ROOT);
        int dot = name.lastIndexOf('.');
        String ext = dot < 0 ? "" : name.substring(dot + 1);
        if (ext.equals("properties")) return Kind.PROPERTIES;
        if (ext.equals("json")) return Kind.JSON;
        if (TEXT_EXTENSIONS.contains(ext) || name.equals("readme") || name.equals("license")) return Kind.TEXT;
        return Kind.BINARY;
    }

    static Map<String, String> readProperties(Path file) throws IOException {
        var props = new Properties();
        try (var in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            props.load(in);
        } catch (IllegalArgumentException malformed) {
            throw new IOException("Invalid properties syntax", malformed);
        }
        var ordered = new LinkedHashMap<String, String>();
        props.stringPropertyNames().stream()
            .sorted(String.CASE_INSENSITIVE_ORDER)
            .forEach(k -> ordered.put(k, props.getProperty(k, "")));
        return ordered;
    }

    /**
     * Parses both active {@code key=value} lines and commented template lines ({@code # key=default})
     * in file order, reading self-describing section headers ({@code # --- Section ---}) and per-key
     * comments directly from the file so Dashboard needs zero hardcoded schemas.
     */
    static List<PropertyEntry> readPropertyEntries(Path file) throws IOException {
        if (file == null || !Files.isRegularFile(file)) {
            return List.of();
        }
        var lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        var byKey = new LinkedHashMap<String, PropertyEntry>();
        var pendingComments = new ArrayList<String>();
        String currentSection = "";
        boolean currentAdvanced = false;

        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            String stripped = line.strip();
            if (stripped.isEmpty()) {
                pendingComments.clear();
                continue;
            }
            if (stripped.startsWith("#") || stripped.startsWith("!")) {
                String body = stripped.substring(1).strip();
                if (body.isEmpty()) {
                    pendingComments.clear();
                    continue;
                }
                if (body.matches("[A-Z][a-z]{2} [A-Z][a-z]{2} \\d{2} .*")) {
                    continue;
                }
                Matcher sectionMatcher = SECTION_HEADER.matcher(body);
                if (sectionMatcher.matches()) {
                    String header = sectionMatcher.group(1).strip();
                    if (header.toLowerCase(Locale.ROOT).startsWith("advanced:")) {
                        currentAdvanced = true;
                        currentSection = header.substring("advanced:".length()).strip();
                    } else {
                        currentAdvanced = false;
                        currentSection = header;
                    }
                    pendingComments.clear();
                    continue;
                }
                Matcher propMatcher = COMMENTED_PROPERTY.matcher(body);
                if (propMatcher.matches()) {
                    String key = propMatcher.group(1).strip();
                    String defaultVal = propMatcher.group(2).strip();
                    String rawNote = String.join(" ", pendingComments);
                    pendingComments.clear();
                    PropertyEntry parsed = buildEntry(key, "", defaultVal, currentSection, rawNote, currentAdvanced, false);
                    PropertyEntry existing = byKey.get(key);
                    if (existing == null || !existing.active()) {
                        byKey.put(key, parsed);
                    }
                } else {
                    pendingComments.add(body);
                }
                continue;
            }

            var block = new ArrayList<String>();
            block.add(line);
            while (hasContinuation(lines.get(i)) && i + 1 < lines.size()) {
                block.add(lines.get(++i));
            }
            var parsedProps = new Properties();
            try {
                parsedProps.load(new StringReader(String.join("\n", block)));
            } catch (IllegalArgumentException malformed) {
                throw new IOException("Invalid properties syntax", malformed);
            }
            String rawNote = String.join(" ", pendingComments);
            pendingComments.clear();
            for (String key : parsedProps.stringPropertyNames()) {
                String value = parsedProps.getProperty(key, "");
                PropertyEntry existing = byKey.get(key);
                String defVal = existing == null ? "" : existing.defaultValue();
                PropertyEntry entry = buildEntry(key, value, defVal, currentSection, rawNote, currentAdvanced, true);
                if (existing != null && rawNote.isEmpty() && !existing.description().isEmpty()) {
                    entry = new PropertyEntry(
                        key, value, defVal,
                        existing.section().isEmpty() ? entry.section() : existing.section(),
                        existing.title().isEmpty() ? entry.title() : existing.title(),
                        existing.description(),
                        existing.choices().isEmpty() ? entry.choices() : existing.choices(),
                        existing.min() != null ? existing.min() : entry.min(),
                        existing.max() != null ? existing.max() : entry.max(),
                        existing.hint().isEmpty() ? entry.hint() : existing.hint(),
                        existing.advanced(),
                        true
                    );
                }
                byKey.put(key, entry);
            }
        }
        return List.copyOf(byKey.values());
    }

    private static PropertyEntry buildEntry(
        String key,
        String value,
        String defaultValue,
        String currentSection,
        String rawComment,
        boolean advanced,
        boolean active
    ) {
        String note = rawComment == null ? "" : rawComment.strip();
        List<String> choices = List.of();
        Double min = null;
        Double max = null;
        String hint = "";

        Matcher choicesMatcher = CHOICES_TAG.matcher(note);
        if (choicesMatcher.find()) {
            var list = new ArrayList<String>();
            for (String part : choicesMatcher.group(1).split("\\|")) {
                String c = part.strip();
                if (!c.isEmpty()) list.add(c);
            }
            choices = List.copyOf(list);
            note = (note.substring(0, choicesMatcher.start()) + note.substring(choicesMatcher.end())).strip();
        }

        Matcher rangeMatcher = RANGE_TAG.matcher(note);
        if (rangeMatcher.find()) {
            try {
                min = Double.parseDouble(rangeMatcher.group(1));
                max = Double.parseDouble(rangeMatcher.group(2));
                note = (note.substring(0, rangeMatcher.start()) + note.substring(rangeMatcher.end())).strip();
            } catch (NumberFormatException ignored) {}
        }

        Matcher hintMatcher = HINT_TAG.matcher(note);
        if (hintMatcher.find()) {
            hint = hintMatcher.group(1).toLowerCase(Locale.ROOT);
            note = (note.substring(0, hintMatcher.start()) + note.substring(hintMatcher.end())).strip();
        }

        String title = "";
        String description = note;
        int colon = note.indexOf(':');
        if (colon > 0 && colon < 56 && colon + 1 < note.length() && Character.isWhitespace(note.charAt(colon + 1))) {
            title = note.substring(0, colon).strip();
            description = note.substring(colon + 1).strip();
        }
        if (title.isEmpty()) {
            title = labelOf(key);
        }
        String section = currentSection != null && !currentSection.isBlank() ? currentSection : groupOf(key);
        return new PropertyEntry(
            key, value, defaultValue, section, title, description,
            choices, min, max, hint, advanced, active
        );
    }

    /**
     * Persists structured {@link PropertyEntry} rows while preserving all comments and formatting.
     * Commented template lines ({@code # key=default}) are uncommented in place when activated, and
     * active template entries cleared by the user are commented back out cleanly.
     */
    static void writePropertyEntries(Path file, List<PropertyEntry> entries, String comment) throws IOException {
        var byKey = new LinkedHashMap<String, PropertyEntry>();
        for (PropertyEntry entry : entries) {
            if (entry != null && entry.key() != null && !entry.key().isBlank()) {
                byKey.put(entry.key().strip(), entry);
            }
        }

        if (!Files.exists(file)) {
            var activeOnly = new LinkedHashMap<String, String>();
            for (PropertyEntry entry : byKey.values()) {
                if (entry.active()) {
                    activeOnly.put(entry.key().strip(), entry.value() == null ? "" : entry.value());
                }
            }
            writeProperties(file, activeOnly, comment);
            return;
        }

        var oldActive = readProperties(file);
        var remaining = new LinkedHashMap<String, PropertyEntry>(byKey);
        var lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        var updated = new ArrayList<String>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            String stripped = line.strip();
            if (stripped.isEmpty()) {
                updated.add(line);
                continue;
            }
            if (stripped.startsWith("#") || stripped.startsWith("!")) {
                String body = stripped.substring(1).strip();
                Matcher matcher = COMMENTED_PROPERTY.matcher(body);
                if (matcher.matches()) {
                    String key = matcher.group(1).strip();
                    PropertyEntry target = remaining.remove(key);
                    if (target != null && target.active()) {
                        updated.add(propertyLine(key, target.value() == null ? "" : target.value()));
                    } else {
                        updated.add(line);
                    }
                } else {
                    updated.add(line);
                }
                continue;
            }

            var block = new ArrayList<String>();
            block.add(line);
            while (hasContinuation(lines.get(i)) && i + 1 < lines.size()) {
                block.add(lines.get(++i));
            }
            var parsed = new Properties();
            parsed.load(new StringReader(String.join("\n", block)));
            for (String key : parsed.stringPropertyNames()) {
                PropertyEntry target = remaining.remove(key);
                if (target == null) {
                    continue;
                }
                if (target.active()) {
                    String newValue = target.value() == null ? "" : target.value();
                    if (newValue.equals(oldActive.get(key))) {
                        updated.addAll(block);
                    } else {
                        updated.add(propertyLine(key, newValue));
                    }
                } else if (target.defaultValue() != null) {
                    updated.add("# " + key + "=" + target.defaultValue());
                }
            }
        }
        for (PropertyEntry entry : remaining.values()) {
            if (entry.active()) {
                updated.add(propertyLine(entry.key().strip(), entry.value() == null ? "" : entry.value()));
            }
        }
        writeText(file, String.join("\n", updated) + "\n");
    }

    static void writeProperties(Path file, Map<String, String> entries, String comment) throws IOException {
        var props = new Properties();
        entries.forEach(props::setProperty);
        if (!Files.exists(file)) {
            var writer = new StringWriter();
            props.store(writer, comment);
            writeText(file, writer.toString());
            return;
        }
        var old = readProperties(file);
        if (old.equals(entries)) return;
        var remaining = new LinkedHashMap<>(entries);
        var lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        var updated = new ArrayList<String>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            String stripped = line.stripLeading();
            if (stripped.isEmpty() || stripped.startsWith("#") || stripped.startsWith("!")) {
                updated.add(line);
                continue;
            }
            var block = new ArrayList<String>();
            block.add(line);
            while (hasContinuation(lines.get(i)) && i + 1 < lines.size()) block.add(lines.get(++i));
            var parsed = new Properties();
            parsed.load(new StringReader(String.join("\n", block)));
            for (String key : parsed.stringPropertyNames()) {
                if (entries.containsKey(key)) {
                    String value = entries.get(key);
                    if (value.equals(old.get(key))) updated.addAll(block);
                    else if (remaining.containsKey(key)) updated.add(propertyLine(key, value));
                    remaining.remove(key);
                }
            }
        }
        remaining.forEach((key, value) -> updated.add(propertyLine(key, value)));
        writeText(file, String.join("\n", updated) + "\n");
    }

    static String groupOf(String key) {
        if (key == null || key.isBlank()) {
            return "General";
        }
        int lastDot = key.lastIndexOf('.');
        if (lastDot <= 0) {
            return "General";
        }
        String prefix = key.substring(0, lastDot);
        String[] segments = prefix.split("\\.");
        var pretty = new ArrayList<String>(segments.length);
        for (String seg : segments) {
            if (!seg.isEmpty()) {
                pretty.add(humanizeSegment(seg));
            }
        }
        return pretty.isEmpty() ? "General" : String.join(" · ", pretty);
    }

    static String labelOf(String key) {
        if (key == null || key.isBlank()) {
            return "";
        }
        int lastDot = key.lastIndexOf('.');
        String leaf = lastDot >= 0 && lastDot + 1 < key.length() ? key.substring(lastDot + 1) : key;
        return humanizeSegment(leaf);
    }

    static String humanizeToken(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        if (raw.equals("CPU") || raw.equals("CUDA") || raw.equals("ONNX")) {
            return raw;
        }
        if (raw.equals("DIRECT_ML")) {
            return "DirectML";
        }
        if (raw.equals("HEX")) {
            return "Hexagon";
        }
        String cleaned = raw.replace('_', ' ').replace('-', ' ').toLowerCase(Locale.ROOT).strip();
        if (cleaned.isEmpty()) {
            return raw;
        }
        return Character.toUpperCase(cleaned.charAt(0)) + cleaned.substring(1);
    }

    private static String humanizeSegment(String raw) {
        String lower = raw.toLowerCase(Locale.ROOT);
        return switch (lower) {
            case "onnx" -> "ONNX";
            case "nli" -> "NLI";
            case "qa" -> "QA";
            case "djl" -> "DJL";
            case "ocr" -> "OCR";
            default -> OperationInput.humanizeFieldName(raw);
        };
    }

    private static boolean hasContinuation(String line) {
        int index = line.length();
        while (index > 0 && line.charAt(index - 1) == '\\') index--;
        return (line.length() - index) % 2 != 0;
    }

    private static String propertyLine(String key, String value) {
        var single = new Properties();
        single.setProperty(key, value);
        var writer = new StringWriter();
        try {
            single.store(writer, null);
        } catch (IOException impossible) {
            throw new java.io.UncheckedIOException(impossible);
        }
        return writer.toString().lines().skip(1).findFirst().orElseThrow();
    }

    static String readLeadingComments(Path file) throws IOException {
        if (file == null || !Files.isRegularFile(file)) {
            return "";
        }
        var comments = new ArrayList<String>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String trimmed = line.strip();
            if (trimmed.isEmpty()) {
                if (!comments.isEmpty()) break;
                continue;
            }
            if (trimmed.startsWith("#") || trimmed.startsWith("!")) {
                String text = trimmed.substring(1).strip();
                if (text.isEmpty()) {
                    if (!comments.isEmpty()) break;
                    continue;
                }
                if (SECTION_HEADER.matcher(text).matches() || COMMENTED_PROPERTY.matcher(text).matches()) {
                    break;
                }
                if (!text.matches("[A-Z][a-z]{2} [A-Z][a-z]{2} \\d{2} .*")) {
                    comments.add(text);
                }
            } else {
                break;
            }
        }
        return String.join("\n", comments);
    }

    static String describe(Path file, Kind kind) {
        if (kind == Kind.PROPERTIES && file != null && Files.isRegularFile(file)) {
            try {
                String leading = readLeadingComments(file);
                if (!leading.isBlank()) {
                    var lines = leading.lines().map(String::strip).filter(s -> !s.isEmpty()).toList();
                    if (lines.size() > 1) {
                        return String.join(" ", lines.subList(1, lines.size()));
                    }
                    return lines.getFirst();
                }
            } catch (IOException ignored) {}
        }
        String name = file == null || file.getFileName() == null ? "" : file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.equals("escoria.properties")) {
            return "Core settings (local models, binaries, and shared escorIA options).";
        }
        if (name.equals("dashboard.properties")) {
            return "Dashboard settings (keyboard shortcuts, Home buttons, and UI preferences).";
        }
        if (name.equals("companion.properties")) {
            return "Companion settings (presentation and interaction preferences). Established trigger bindings are configured through Core.";
        }
        return switch (kind) {
            case PROPERTIES -> "Key/value settings file discovered from disk. Edit settings below or switch to Raw file.";
            case JSON -> "Structured JSON file. Format and syntax are validated automatically before saving.";
            case TEXT -> "Plain UTF-8 text file. Changes are saved directly to disk.";
            case BINARY -> "Non-text file (for example a model or asset). Use Open externally to inspect it.";
        };
    }

    static String readText(Path file) throws IOException {
        return Files.readString(file, StandardCharsets.UTF_8);
    }

    static void writeText(Path file, String content) throws IOException {
        ensureParent(file);
        Path target = Files.exists(file) ? file.toRealPath() : file.toAbsolutePath();
        Path temporary = Files.createTempFile(target.getParent(), ".escoria-edit-", ".tmp");
        try {
            Files.writeString(temporary, content == null ? "" : content, StandardCharsets.UTF_8);
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unavailable) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    static String formatJson(String raw) {
        var node = JSON.readTree(raw == null || raw.isBlank() ? "{}" : raw);
        return JSON.writerWithDefaultPrettyPrinter().writeValueAsString(node);
    }

    static void writeJson(Path file, String raw) throws IOException {
        String pretty = formatJson(raw);
        writeText(file, pretty + "\n");
    }

    private static void ensureParent(Path file) throws IOException {
        Path parent = file.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
    }
}
