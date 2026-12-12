package escoria.core.semantic;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import escoria.core.Settings;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class SemanticSettings {
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    public static final String LEXICAL_POLICY = "choose.ranked.lexical";
    public static final String E5_POLICY = "choose.ranked.e5";
    public static final String CHOICE_RULES = "choose.criterion.rules";
    public static final String JUDGMENT_RULES = "judge.evidence.rules";

    public record RankedPolicy(double minimum, double margin) {}

    private final Settings settings;

    public SemanticSettings(Settings settings) {
        this.settings = settings;
        settings.register(LEXICAL_POLICY, LEXICAL_POLICY + ".json", JSON.objectNode(), true,
                saved -> policy(saved, false));
        settings.register(E5_POLICY, E5_POLICY + ".json", JSON.objectNode(), true,
                saved -> policy(saved, true));
        settings.register(CHOICE_RULES, CHOICE_RULES + ".json", JSON.objectNode(), false, SemanticSettings::ruleFile);
        settings.register(JUDGMENT_RULES, JUDGMENT_RULES + ".json", JSON.objectNode(), false, SemanticSettings::ruleFile);
    }

    private static Settings.Assessment policy(JsonNode saved, boolean e5) {
        var effective = JSON.objectNode();
        var problems = new ArrayList<String>();
        if (!saved.isObject()) {
            problems.add("Expected an object with minimum and margin");
        } else if (!saved.isEmpty()) {
            double minimum = numeric(saved.path("minimum"));
            double margin = numeric(saved.path("margin"));
            if (!Double.isFinite(minimum) || minimum > 1 || (e5 ? minimum < -1 : minimum <= 0)) {
                problems.add(e5 ? "minimum must be in [-1, 1]" : "minimum must be in (0, 1]");
            }
            if (!Double.isFinite(margin) || margin <= 0 || margin > (e5 ? 2 : 1)) {
                problems.add(e5 ? "margin must be in (0, 2]" : "margin must be in (0, 1]");
            }
            if (problems.isEmpty()) effective.put("minimum", minimum).put("margin", margin);
        }
        return new Settings.Assessment(effective, problems);
    }

    private static double numeric(JsonNode value) {
        return value.isNumber() ? value.doubleValue() : Double.NaN;
    }

    private static Settings.Assessment ruleFile(JsonNode saved) {
        var effective = JSON.objectNode();
        if (!saved.isObject()) {
            return new Settings.Assessment(effective, List.of("Expected an object with an optional path"));
        }
        var path = saved.path("path");
        if (path.isMissingNode() || path.isNull()) return new Settings.Assessment(effective, List.of());
        if (!path.isTextual() || path.textValue().isBlank()) {
            return new Settings.Assessment(effective, List.of("Expected a nonblank path"));
        }
        try {
            var resolved = Path.of(path.textValue());
            if (!resolved.isAbsolute()) {
                return new Settings.Assessment(effective, List.of("Expected an absolute rule file path"));
            }
            return new Settings.Assessment(effective.put("path", resolved.normalize().toString()), List.of());
        } catch (InvalidPathException failure) {
            return new Settings.Assessment(effective, List.of("Invalid rule file path: " + failure.getMessage()));
        }
    }

    public RankedPolicy rankedPolicy(String group) {
        JsonNode effective = settings.effective(group);
        return effective.has("minimum") ? new RankedPolicy(effective.path("minimum").doubleValue(),
                effective.path("margin").doubleValue()) : null;
    }

    public Path configuredRuleFile(String group) {
        JsonNode effective = settings.effective(group);
        return effective.has("path") ? Path.of(effective.path("path").textValue()) : null;
    }
}
