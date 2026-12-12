package escoria.core.recognition;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.core.Settings;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IllformedLocaleException;
import java.util.List;
import java.util.Locale;

public final class RecognitionSettings {
    static final String TESSERACT = "tesseract";
    static final String VOSK = "vosk";
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    private static final int OCR_ENGINE = 1;
    private static final int SPEECH_RATE = 16_000;

    private RecognitionSettings() {}

    public static Path bundledVoskLibrary() {
        var source = RecognitionSettings.class.getProtectionDomain().getCodeSource();
        if (source == null || !"file".equals(source.getLocation().getProtocol())) return null;
        try {
            Path jar = Path.of(source.getLocation().toURI());
            if (!Files.isRegularFile(jar)) return null;
            Path library = jar.resolveSibling("native").resolve("vosk").resolve("libvosk.dll");
            return Files.isRegularFile(library) ? library : null;
        } catch (java.net.URISyntaxException | IllegalArgumentException invalid) {
            return null;
        }
    }

    public static void register(Settings settings, Path bundledVoskLibrary) {
        var ocrDefaults = JSON.objectNode().putNull("dataDirectory").put("engineMode", OCR_ENGINE);
        ocrDefaults.putObject("languages").put("en", "eng").put("es", "spa").put("ca", "cat");
        settings.register(TESSERACT, "tesseract.json", ocrDefaults, false, RecognitionSettings::assessTesseract);
        var speechDefaults = JSON.objectNode();
        speechDefaults.putObject("languages");
        settings.register(VOSK, "vosk.json", speechDefaults, false, saved -> assessVosk(saved, bundledVoskLibrary));
    }

    private static Settings.Assessment assessTesseract(JsonNode saved) {
        if (!saved.isObject()) return invalid("Tesseract settings must be an object");
        var problems = new ArrayList<String>();
        var effective = JSON.objectNode();
        var directory = absolutePath(saved.path("dataDirectory"), "Tesseract dataDirectory", problems);
        var mode = optionalInt(saved.path("engineMode"), OCR_ENGINE, 0, 3, "Tesseract engineMode", problems);
        if (directory != null) {
            effective.put("dataDirectory", directory.toString());
            if (!Files.isDirectory(directory)) problems.add("Cannot find Tesseract data directory: " + directory);
        }
        if (mode != null) effective.put("engineMode", mode);
        var mapped = effective.putObject("languages");
        var languages = saved.path("languages");
        if (languages.isMissingNode()) {
            languages = JSON.objectNode().put("en", "eng").put("es", "spa").put("ca", "cat");
        }
        if (!languages.isObject()) {
            problems.add("Tesseract languages must map language tags to traineddata names");
        } else {
            for (var entry : languages.properties()) {
                var tag = configuredTag(entry.getKey(), mapped, problems);
                var value = entry.getValue();
                if (tag == null) continue;
                if (!value.isTextual() || value.textValue().isBlank()) {
                    problems.add("Expected a traineddata name for " + entry.getKey());
                    continue;
                }
                var name = value.textValue();
                try {
                    if (directory != null && !Files.isRegularFile(trainedData(directory, name))) {
                        problems.add("Cannot find traineddata for " + tag + ": " + trainedData(directory, name));
                    } else {
                        mapped.put(tag, name);
                    }
                } catch (InvalidPathException failure) {
                    problems.add("Invalid traineddata name for " + tag + ": " + name);
                }
            }
        }
        return new Settings.Assessment(effective, problems);
    }

    private static Settings.Assessment assessVosk(JsonNode saved, Path bundledLibrary) {
        if (!saved.isObject()) return invalid("Vosk settings must be an object");
        var problems = new ArrayList<String>();
        var effective = JSON.objectNode();
        var nativeValue = saved.path("nativeLibrary");
        var library = nativeValue.isMissingNode() || nativeValue.isNull()
                ? bundledLibrary : absolutePath(nativeValue, "Vosk nativeLibrary", problems);
        if (library != null) {
            if (Files.isRegularFile(library)) effective.put("nativeLibrary", library.toString());
            else problems.add("Cannot find Vosk library: " + library);
        }
        var mapped = effective.putObject("languages");
        var languages = saved.path("languages");
        if (languages.isMissingNode()) return new Settings.Assessment(effective, problems);
        if (!languages.isObject()) {
            problems.add("Vosk languages must map language tags to model settings");
        } else {
            for (var entry : languages.properties()) {
                var tag = configuredTag(entry.getKey(), mapped, problems);
                if (tag == null) continue;
                var value = entry.getValue();
                if (!value.isObject()) {
                    problems.add("Vosk settings for " + tag + " must be an object");
                    continue;
                }
                var directory = absolutePath(value.path("modelDirectory"), "Vosk modelDirectory for " + tag, problems);
                var rate = optionalInt(value.path("sampleRate"), SPEECH_RATE, 1, Integer.MAX_VALUE,
                        "Vosk sampleRate for " + tag, problems);
                if (directory == null) {
                    problems.add("Vosk modelDirectory is required for " + tag);
                } else if (!Files.isDirectory(directory)) {
                    problems.add("Cannot find Vosk model directory for " + tag + ": " + directory);
                } else if (rate != null) {
                    mapped.putObject(tag).put("modelDirectory", directory.toString()).put("sampleRate", rate);
                }
            }
        }
        return new Settings.Assessment(effective, problems);
    }

    static Path trainedData(Path directory, String language) {
        return directory.resolve(language + ".traineddata");
    }

    static String languageTag(String tag) {
        try {
            return new Locale.Builder().setLanguageTag(tag).build().toLanguageTag();
        } catch (IllformedLocaleException failure) {
            throw new IllegalArgumentException("Invalid language tag: " + tag, failure);
        }
    }

    private static String configuredTag(String key, ObjectNode mapped, List<String> problems) {
        try {
            String tag = languageTag(key);
            if (!mapped.has(tag)) return tag;
            problems.add("Duplicate language tag: " + key);
        } catch (IllegalArgumentException failure) {
            problems.add(failure.getMessage());
        }
        return null;
    }

    private static Settings.Assessment invalid(String problem) {
        return new Settings.Assessment(JSON.nullNode(), List.of(problem));
    }

    private static Path absolutePath(JsonNode value, String field, List<String> problems) {
        if (value.isMissingNode() || value.isNull()) return null;
        if (value.isTextual()) {
            try {
                var path = Path.of(value.textValue());
                if (path.isAbsolute()) return path;
            } catch (InvalidPathException invalid) {
                // Report the same settings problem for invalid syntax and a relative path.
            }
        }
        problems.add(field + " must be an absolute path");
        return null;
    }

    private static Integer optionalInt(JsonNode value, int fallback, int minimum, int maximum,
                                       String field, List<String> problems) {
        if (value.isMissingNode()) return fallback;
        if (value.isIntegralNumber() && value.canConvertToInt()
                && value.intValue() >= minimum && value.intValue() <= maximum) return value.intValue();
        problems.add(field + " must be an integer between " + minimum + " and " + maximum);
        return null;
    }
}
