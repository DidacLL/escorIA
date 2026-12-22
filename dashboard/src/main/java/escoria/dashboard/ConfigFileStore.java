package escoria.dashboard;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Discovers, parses, validates, and saves ordinary owner-editable configuration and information
 * files directly under local directories (no Core protocol changes required).
 */
final class ConfigFileStore {

    enum Kind {
        PROPERTIES,
        JSON,
        TEXT,
        BINARY
    }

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
        try (InputStream in = Files.newInputStream(file)) {
            props.load(in);
        }
        var ordered = new LinkedHashMap<String, String>();
        props.stringPropertyNames().stream()
            .sorted(String.CASE_INSENSITIVE_ORDER)
            .forEach(k -> ordered.put(k, props.getProperty(k, "")));
        return ordered;
    }

    static void writeProperties(Path file, Map<String, String> entries, String comment) throws IOException {
        ensureParent(file);
        var props = new Properties();
        for (var entry : entries.entrySet()) {
            String key = entry.getKey() == null ? "" : entry.getKey().strip();
            if (!key.isEmpty()) {
                props.setProperty(key, entry.getValue() == null ? "" : entry.getValue());
            }
        }
        try (OutputStream out = Files.newOutputStream(file)) {
            props.store(out, comment);
        }
    }

    static String readLeadingComments(Path file) throws IOException {
        var comments = new java.util.ArrayList<String>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String trimmed = line.strip();
            if (trimmed.isEmpty()) continue;
            if (trimmed.startsWith("#") || trimmed.startsWith("!")) {
                String text = trimmed.substring(1).strip();
                if (!text.isEmpty() && !text.matches("[A-Z][a-z]{2} [A-Z][a-z]{2} \\d{2} .*")) {
                    comments.add(text);
                }
            } else {
                break;
            }
        }
        return String.join("\n", comments);
    }

    static String describe(Path file, Kind kind) {
        String name = file.getFileName() == null ? "" : file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.equals("escoria.properties") || name.equals("models.properties")) {
            return "Core settings (local models, binaries, and shared escorIA options).";
        }
        if (name.equals("dashboard.properties")) {
            return "Dashboard settings (keyboard shortcuts, Home buttons, and UI preferences).";
        }
        if (name.equals("companion.properties")) {
            return "Companion settings (shortcuts, window behavior, and assigned Routines).";
        }
        return switch (kind) {
            case PROPERTIES -> "Key/value settings file. Edit entries below, or switch to Raw text to add # comment notes.";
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
        Files.writeString(file, content == null ? "" : content, StandardCharsets.UTF_8);
    }

    static String formatJson(String raw) {
        var node = JSON.readTree(raw == null || raw.isBlank() ? "{}" : raw);
        return JSON.writerWithDefaultPrettyPrinter().writeValueAsString(node);
    }

    static void writeJson(Path file, String raw) throws IOException {
        // Validate before touching disk so malformed JSON never overwrites a working config.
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
