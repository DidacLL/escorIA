package escoria.core.recognition;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.jna.Platform;
import escoria.core.Settings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IllformedLocaleException;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static escoria.core.files.LocalFiles.requireAbsolute;

final class RecognitionSettings {
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    private static final Set<String> INITIAL_TAGS = Set.of("en", "es", "ca");
    private static final List<String> VOSK_DLLS =
            List.of("libvosk.dll", "libstdc++-6.dll", "libgcc_s_seh-1.dll", "libwinpthread-1.dll");

    private RecognitionSettings() {}

    static JsonNode tesseract(Settings settings) {
        var defaults = JSON.objectNode().putNull("traineddataDirectory");
        defaults.set("languages", tesseractLanguages());
        settings.register("recognition.ocr.tesseract", "tesseract.json", defaults, true, RecognitionSettings::assessTesseract);
        return settings.effective("recognition.ocr.tesseract");
    }

    static JsonNode vosk(Settings settings) {
        var defaults = JSON.objectNode();
        defaults.putObject("models");
        settings.register("recognition.speech.vosk", "vosk.json", defaults, true, RecognitionSettings::assessVosk);
        return settings.effective("recognition.speech.vosk");
    }

    static String languageTag(String value) {
        if (value.isBlank()) throw new IllegalArgumentException("Expected a nonempty language tag");
        try {
            return new Locale.Builder().setLanguageTag(value).build().toLanguageTag();
        } catch (IllformedLocaleException invalid) {
            throw new IllegalArgumentException("Invalid language tag: " + value, invalid);
        }
    }

    static String model(JsonNode mapping, String languageTag, String engine) throws IOException {
        var model = mapping.path(languageTag);
        if (model.isTextual()) return model.textValue();
        if (INITIAL_TAGS.contains(languageTag)) {
            throw new IOException(engine + " model is unavailable for " + languageTag + "; check its settings");
        }
        throw new IllegalArgumentException("Unsupported " + engine + " language: " + languageTag);
    }

    private static ObjectNode tesseractLanguages() {
        return JSON.objectNode().put("en", "eng").put("es", "spa").put("ca", "cat");
    }

    private static Settings.Assessment assessTesseract(JsonNode saved) {
        var effective = JSON.objectNode();
        var languages = effective.putObject("languages");
        var problems = new ArrayList<String>();
        if (!saved.isObject()) {
            problems.add("Tesseract settings must be an object");
            return new Settings.Assessment(effective, problems);
        }
        Path directory = configuredPath(saved.path("traineddataDirectory"), "Tesseract traineddata directory", problems);
        if (directory != null && !Files.isDirectory(directory)) {
            problems.add("Tesseract traineddata directory is unavailable: " + directory);
            directory = null;
        }
        if (directory != null) effective.put("traineddataDirectory", directory.toString());
        var entries = saved.has("languages") ? saved.get("languages") : tesseractLanguages();
        var seen = new HashSet<String>();
        if (!entries.isObject()) problems.add("Tesseract languages must map language tags to traineddata names");
        else for (var entry : entries.properties()) {
            String tag = configuredTag(entry.getKey(), seen, problems);
            if (tag == null || entry.getValue().isNull()) continue;
            String name = entry.getValue().textValue();
            if (name == null || !name.matches("[A-Za-z0-9_][A-Za-z0-9_.-]*")) {
                problems.add("Expected a traineddata name for " + tag);
                continue;
            }
            if (directory != null) {
                Path file = directory.resolve(name + ".traineddata");
                if (readableFile(file)) languages.put(tag, name);
                else problems.add("Tesseract model is unavailable for " + tag + ": " + file);
            }
        }
        return new Settings.Assessment(effective, problems);
    }

    private static Settings.Assessment assessVosk(JsonNode saved) {
        var effective = JSON.objectNode();
        var models = effective.putObject("models");
        var problems = new ArrayList<String>();
        if (!saved.isObject()) {
            problems.add("Vosk settings must be an object");
            return new Settings.Assessment(effective, problems);
        }
        JsonNode binding = saved.path("nativeLibrary");
        if (binding.isMissingNode()) {
            String installed = System.getProperty("escoria.vosk.library");
            if (installed != null) binding = JSON.textNode(installed);
        }
        Path library = configuredPath(binding, "Vosk native library", problems);
        if (library != null) {
            String problem = nativeLibraryProblem(library);
            if (problem == null) effective.put("nativeLibrary", library.toString());
            else problems.add(problem);
        }
        var entries = saved.path("models");
        var seen = new HashSet<String>();
        if (!entries.isMissingNode() && !entries.isObject()) {
            problems.add("Vosk models must map language tags to model directories");
        } else for (var entry : entries.properties()) {
            String tag = configuredTag(entry.getKey(), seen, problems);
            if (tag == null || entry.getValue().isNull()) continue;
            Path directory = configuredPath(entry.getValue(), "Vosk model for " + tag, problems);
            if (directory != null) {
                if (voskModelExists(directory)) models.put(tag, directory.toString());
                else problems.add("Vosk model directory is unavailable for " + tag + ": " + directory);
            }
        }
        return new Settings.Assessment(effective, problems);
    }

    static String nativeLibraryProblem(Path library) {
        if (!readableFile(library)) return "Vosk native library is unavailable: " + library;
        if (Platform.isWindows()) {
            if (!"x86-64".equals(Platform.ARCH) || !library.getFileName().toString().equalsIgnoreCase("libvosk.dll")) {
                return "Windows Vosk requires the x64 libvosk.dll from the selected distribution";
            }
            for (String file : VOSK_DLLS) {
                Path dependency = library.resolveSibling(file);
                if (!readableFile(dependency)) return "Vosk Windows native payload is incomplete: " + dependency;
            }
        }
        return null;
    }

    static boolean voskModelExists(Path directory) {
        return readableFile(directory.resolve("am/final.mdl")) || readableFile(directory.resolve("final.mdl"));
    }

    static boolean readableFile(Path file) {
        return Files.isRegularFile(file) && Files.isReadable(file);
    }

    private static Path configuredPath(JsonNode node, String label, List<String> problems) {
        if (node.isNull() || node.isMissingNode()) return null;
        try {
            if (!node.isTextual()) throw new IllegalArgumentException("expected an absolute path string");
            return requireAbsolute(Path.of(node.textValue()));
        } catch (IllegalArgumentException invalid) {
            problems.add(label + ": " + invalid.getMessage());
            return null;
        }
    }

    private static String configuredTag(String key, Set<String> seen, List<String> problems) {
        try {
            String tag = languageTag(key);
            if (!seen.add(tag)) throw new IllegalArgumentException("Duplicate language tag: " + key);
            return tag;
        } catch (IllegalArgumentException invalid) {
            problems.add(invalid.getMessage());
            return null;
        }
    }
}
