package escoria.core;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IllformedLocaleException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/** Registers and validates Plan D startup-loaded settings groups. */
public final class PlanDSettings {
    public static final String CHOOSE_RANKED_LEXICAL = "choose.ranked.lexical";
    public static final String CHOOSE_RANKED_E5 = "choose.ranked.e5";
    public static final String CLASSIFY_EXAMPLES_NEAREST = "classify.examples.nearest";
    public static final String CLASSIFY_NB = "classify.nb";
    public static final String ENCODER_E5 = "encoder.e5";
    public static final String GENERATOR_QWEN = "generator.qwen";
    public static final String SUMMARIZE_STOPWORDS = "summarize.stopwords";

    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    private static final Set<String> RANKED_CHOICE_KEYS = Set.of("minimum", "lead");
    private static final Set<String> NEAREST_KEYS = Set.of("minimum", "margin");
    private static final Set<String> NB_KEYS = Set.of("minimumLogLead");
    private static final Set<String> E5_KEYS = Set.of("enabled", "modelDirectory", "threads");
    private static final Set<String> QWEN_KEYS = Set.of(
            "enabled", "executablePath", "modelPath", "port", "contextSize",
            "threads", "maxTokens", "startupTimeoutSeconds", "queueTimeoutSeconds", "requestTimeoutSeconds");
    private static final Set<String> STOPWORDS_KEYS = Set.of("filesByLanguage");

    private PlanDSettings() {}

    public static void register(Settings settings) {
        Objects.requireNonNull(settings, "settings");

        settings.register(CHOOSE_RANKED_LEXICAL, "choose-ranked-lexical.json",
                rankedChoiceDefaults(), true, PlanDSettings::assessRankedLexical);
        settings.register(CHOOSE_RANKED_E5, "choose-ranked-e5.json",
                rankedChoiceDefaults(), true, PlanDSettings::assessRankedE5);
        settings.register(CLASSIFY_EXAMPLES_NEAREST, "classify-examples-nearest.json",
                nearestDefaults(), true, PlanDSettings::assessNearest);
        settings.register(CLASSIFY_NB, "classify-nb.json",
                nbDefaults(), true, PlanDSettings::assessNb);
        settings.register(ENCODER_E5, "encoder-e5.json",
                e5Defaults(), true, PlanDSettings::assessE5);
        settings.register(GENERATOR_QWEN, "generator-qwen.json",
                qwenDefaults(), true, PlanDSettings::assessQwen);
        settings.register(SUMMARIZE_STOPWORDS, "summarize-stopwords.json",
                stopwordsDefaults(), true, PlanDSettings::assessStopwords);
    }

    private static ObjectNode rankedChoiceDefaults() {
        return JSON.objectNode().putNull("minimum").putNull("lead");
    }

    private static ObjectNode nearestDefaults() {
        return JSON.objectNode().put("minimum", 0.0).put("margin", 0.0);
    }

    private static ObjectNode nbDefaults() {
        return JSON.objectNode().put("minimumLogLead", 0.0);
    }

    private static ObjectNode e5Defaults() {
        return JSON.objectNode()
                .put("enabled", false)
                .putNull("modelDirectory")
                .put("threads", 2);
    }

    private static ObjectNode qwenDefaults() {
        return JSON.objectNode()
                .put("enabled", false)
                .putNull("executablePath")
                .putNull("modelPath")
                .put("port", 0)
                .put("contextSize", 4096)
                .put("threads", 4)
                .put("maxTokens", 512)
                .put("startupTimeoutSeconds", 60)
                .put("queueTimeoutSeconds", 120)
                .put("requestTimeoutSeconds", 120);
    }

    private static ObjectNode stopwordsDefaults() {
        var root = JSON.objectNode();
        root.set("filesByLanguage", JSON.objectNode());
        return root;
    }

    private static Settings.Assessment assessRankedLexical(JsonNode saved) {
        return assessRankedChoice(saved, 0.0, false, 1.0, 1.0);
    }

    private static Settings.Assessment assessRankedE5(JsonNode saved) {
        return assessRankedChoice(saved, -1.0, true, 1.0, 2.0);
    }

    private static Settings.Assessment assessRankedChoice(
            JsonNode saved, double minLower, boolean minLowerInclusive, double minUpper, double leadUpper) {
        var problems = new ArrayList<String>();
        if (!requireExactObjectKeys(saved, RANKED_CHOICE_KEYS, problems)) {
            return invalid(problems);
        }
        JsonNode minimumNode = saved.get("minimum");
        JsonNode leadNode = saved.get("lead");
        if (minimumNode.isNull() && leadNode.isNull()) {
            return new Settings.Assessment(saved, problems);
        }
        if (minimumNode.isNull() || leadNode.isNull()) {
            problems.add("Both 'minimum' and 'lead' must be configured together or both null");
            return invalid(problems);
        }
        Double minimum = requireFiniteDouble(minimumNode, "minimum", problems);
        if (minimum != null) {
            boolean lowerOk = minLowerInclusive ? minimum >= minLower : minimum > minLower;
            if (!lowerOk || minimum > minUpper) {
                String bracket = minLowerInclusive ? "[" : "(";
                problems.add("'minimum' must be in " + bracket + minLower + ", " + minUpper + "]");
            }
        }
        Double lead = requireFiniteDouble(leadNode, "lead", problems);
        if (lead != null && (lead <= 0.0 || lead > leadUpper)) {
            problems.add("'lead' must be in (0.0, " + leadUpper + "]");
        }
        return problems.isEmpty() ? new Settings.Assessment(saved, problems) : invalid(problems);
    }

    private static Settings.Assessment assessNearest(JsonNode saved) {
        var problems = new ArrayList<String>();
        if (!requireExactObjectKeys(saved, NEAREST_KEYS, problems)) {
            return invalid(problems);
        }
        Double minimum = requireFiniteDouble(saved.get("minimum"), "minimum", problems);
        if (minimum != null && (minimum < 0.0 || minimum > 1.0)) {
            problems.add("'minimum' must be in [0.0, 1.0]");
        }
        Double margin = requireFiniteDouble(saved.get("margin"), "margin", problems);
        if (margin != null && (margin < 0.0 || margin > 1.0)) {
            problems.add("'margin' must be in [0.0, 1.0]");
        }
        return problems.isEmpty() ? new Settings.Assessment(saved, problems) : invalid(problems);
    }

    private static Settings.Assessment assessNb(JsonNode saved) {
        var problems = new ArrayList<String>();
        if (!requireExactObjectKeys(saved, NB_KEYS, problems)) {
            return invalid(problems);
        }
        Double minimumLogLead = requireFiniteDouble(saved.get("minimumLogLead"), "minimumLogLead", problems);
        if (minimumLogLead != null && minimumLogLead < 0.0) {
            problems.add("'minimumLogLead' must be >= 0.0");
        }
        return problems.isEmpty() ? new Settings.Assessment(saved, problems) : invalid(problems);
    }

    private static Settings.Assessment assessE5(JsonNode saved) {
        var problems = new ArrayList<String>();
        if (!requireExactObjectKeys(saved, E5_KEYS, problems)) {
            return invalid(problems);
        }
        Boolean enabled = requireBoolean(saved.get("enabled"), "enabled", problems);
        String modelDirectory = requireNullableNonblankString(saved.get("modelDirectory"), "modelDirectory", problems);
        Integer threads = requireIntInRange(saved.get("threads"), "threads", 1, Integer.MAX_VALUE, problems);
        if (Boolean.TRUE.equals(enabled)) {
            if (modelDirectory == null) {
                problems.add("'modelDirectory' is required when 'enabled' is true");
            } else {
                try {
                    Path dir = Path.of(modelDirectory);
                    if (!Files.isDirectory(dir)) {
                        problems.add("'modelDirectory' must be an existing directory: " + modelDirectory);
                    } else {
                        if (!Files.isRegularFile(dir.resolve("tokenizer.json"))) {
                            problems.add("Missing 'tokenizer.json' in E5 model directory: " + modelDirectory);
                        }
                        boolean hasOnnx = Files.isRegularFile(dir.resolve("model_quantized.onnx"))
                                || Files.isRegularFile(dir.resolve("onnx").resolve("model_quantized.onnx"))
                                || Files.isRegularFile(dir.resolve("e5.onnx"));
                        if (!hasOnnx) {
                            problems.add("Missing E5 ONNX model (model_quantized.onnx, onnx/model_quantized.onnx, or e5.onnx) in: "
                                    + modelDirectory);
                        }
                    }
                } catch (InvalidPathException e) {
                    problems.add("Invalid 'modelDirectory' path: " + e.getMessage());
                }
            }
        }
        if (threads != null && threads < 1) {
            problems.add("'threads' must be >= 1");
        }
        return problems.isEmpty() ? new Settings.Assessment(saved, problems) : invalid(problems);
    }

    private static Settings.Assessment assessQwen(JsonNode saved) {
        var problems = new ArrayList<String>();
        if (!requireExactObjectKeys(saved, QWEN_KEYS, problems)) {
            return invalid(problems);
        }
        Boolean enabled = requireBoolean(saved.get("enabled"), "enabled", problems);
        String executablePath = requireNullableNonblankString(saved.get("executablePath"), "executablePath", problems);
        String modelPath = requireNullableNonblankString(saved.get("modelPath"), "modelPath", problems);
        requireIntInRange(saved.get("port"), "port", 0, 65535, problems);
        Integer contextSize = requireIntInRange(saved.get("contextSize"), "contextSize", 1, Integer.MAX_VALUE, problems);
        requireIntInRange(saved.get("threads"), "threads", 1, Integer.MAX_VALUE, problems);
        Integer maxTokens = requireIntInRange(saved.get("maxTokens"), "maxTokens", 1, Integer.MAX_VALUE, problems);
        requireIntInRange(saved.get("startupTimeoutSeconds"), "startupTimeoutSeconds", 1, Integer.MAX_VALUE, problems);
        requireIntInRange(saved.get("queueTimeoutSeconds"), "queueTimeoutSeconds", 1, Integer.MAX_VALUE, problems);
        requireIntInRange(saved.get("requestTimeoutSeconds"), "requestTimeoutSeconds", 1, Integer.MAX_VALUE, problems);

        if (contextSize != null && maxTokens != null && maxTokens > contextSize) {
            problems.add("'maxTokens' must be <= 'contextSize'");
        }
        if (Boolean.TRUE.equals(enabled)) {
            if (executablePath == null) {
                problems.add("'executablePath' is required when 'enabled' is true");
            } else {
                checkRegularFile(executablePath, "executablePath", problems);
            }
            if (modelPath == null) {
                problems.add("'modelPath' is required when 'enabled' is true");
            } else {
                checkRegularFile(modelPath, "modelPath", problems);
            }
        }
        return problems.isEmpty() ? new Settings.Assessment(saved, problems) : invalid(problems);
    }

    private static Settings.Assessment assessStopwords(JsonNode saved) {
        var problems = new ArrayList<String>();
        if (!requireExactObjectKeys(saved, STOPWORDS_KEYS, problems)) {
            return invalid(problems);
        }
        JsonNode filesNode = saved.get("filesByLanguage");
        if (!filesNode.isObject()) {
            problems.add("'filesByLanguage' must be a JSON object");
            return invalid(problems);
        }
        filesNode.properties().forEach(entry -> {
            String tag = entry.getKey();
            JsonNode value = entry.getValue();
            if (tag.isBlank()) {
                problems.add("Stopword language tag must not be blank");
            } else {
                try {
                    Locale locale = new Locale.Builder().setLanguageTag(tag).build();
                    if (locale.getLanguage().isEmpty() || "und".equalsIgnoreCase(tag)) {
                        problems.add("Invalid or undetermined BCP 47 language tag: " + tag);
                    }
                } catch (IllformedLocaleException e) {
                    problems.add("Invalid BCP 47 language tag '" + tag + "': " + e.getMessage());
                }
            }
            if (!value.isTextual() || value.textValue().isBlank()) {
                problems.add("Stopword file path for '" + tag + "' must be a nonblank string");
            } else {
                checkRegularFile(value.textValue(), "filesByLanguage." + tag, problems);
            }
        });
        return problems.isEmpty() ? new Settings.Assessment(saved, problems) : invalid(problems);
    }

    private static Settings.Assessment invalid(List<String> problems) {
        return new Settings.Assessment(JSON.nullNode(), problems);
    }

    private static boolean requireExactObjectKeys(JsonNode node, Set<String> expected, List<String> problems) {
        if (node == null || !node.isObject()) {
            problems.add("Settings must be a JSON object");
            return false;
        }
        var actual = new LinkedHashSet<String>();
        node.fieldNames().forEachRemaining(actual::add);
        for (String key : expected) {
            if (!actual.contains(key)) {
                problems.add("Missing required setting '" + key + "'");
            }
        }
        for (String key : actual) {
            if (!expected.contains(key)) {
                problems.add("Unknown setting '" + key + "'");
            }
        }
        return actual.equals(expected);
    }

    private static Double requireFiniteDouble(JsonNode node, String field, List<String> problems) {
        if (node == null || !node.isNumber()) {
            problems.add("'" + field + "' must be a finite number");
            return null;
        }
        double value = node.doubleValue();
        if (!Double.isFinite(value)) {
            problems.add("'" + field + "' must be finite");
            return null;
        }
        return value;
    }

    private static Boolean requireBoolean(JsonNode node, String field, List<String> problems) {
        if (node == null || !node.isBoolean()) {
            problems.add("'" + field + "' must be a boolean");
            return null;
        }
        return node.booleanValue();
    }

    private static Integer requireIntInRange(
            JsonNode node, String field, int minInclusive, int maxInclusive, List<String> problems) {
        if (node == null || !node.isIntegralNumber() || !node.canConvertToInt()) {
            problems.add("'" + field + "' must be an integer");
            return null;
        }
        int value = node.intValue();
        if (value < minInclusive || value > maxInclusive) {
            problems.add("'" + field + "' must be between " + minInclusive + " and " + maxInclusive);
            return null;
        }
        return value;
    }

    private static String requireNullableNonblankString(JsonNode node, String field, List<String> problems) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isTextual() || node.textValue().isBlank()) {
            problems.add("'" + field + "' must be null or a nonblank string");
            return null;
        }
        return node.textValue();
    }

    private static void checkRegularFile(String rawPath, String field, List<String> problems) {
        try {
            Path path = Path.of(rawPath);
            if (!Files.isRegularFile(path)) {
                problems.add("'" + field + "' must refer to an existing regular file: " + rawPath);
            }
        } catch (InvalidPathException e) {
            problems.add("Invalid path for '" + field + "': " + e.getMessage());
        }
    }
}
