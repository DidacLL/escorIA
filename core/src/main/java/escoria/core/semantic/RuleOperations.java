package escoria.core.semantic;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.semantic.ChoiceResult;
import escoria.callable.semantic.ChooseByCriterion;
import escoria.callable.semantic.CriterionChoiceRequest;
import escoria.callable.semantic.EvidenceClaim;
import escoria.callable.semantic.EvidenceVerdict;
import escoria.callable.semantic.JudgeEvidence;
import escoria.core.Settings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import static escoria.callable.semantic.EvidenceVerdict.CONTRADICTED;
import static escoria.callable.semantic.EvidenceVerdict.SUPPORTED;
import static escoria.callable.semantic.EvidenceVerdict.UNDETERMINED;
import static escoria.core.semantic.SemanticOperations.NO_CHOICE;
import static escoria.core.semantic.SemanticOperations.choice;
import static escoria.core.semantic.SemanticOperations.validateAlternatives;

public final class RuleOperations {
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private RuleOperations() {}

    private record Preference(Pattern pattern, double weight) {}

    private record ChoiceRule(List<Pattern> required, List<Pattern> excluded, List<Preference> preferences) {
        boolean eligible(String candidate) {
            return required.stream().allMatch(pattern -> pattern.matcher(candidate).find())
                    && !matches(excluded, candidate);
        }

        double score(String candidate) {
            double score = 0;
            for (var preference : preferences) {
                if (preference.pattern().matcher(candidate).find()) score += preference.weight();
            }
            if (!Double.isFinite(score)) throw new IllegalArgumentException("Nonfinite rule preference sum");
            return score;
        }

        static ChoiceRule parse(JsonNode node) {
            var preferences = new ArrayList<Preference>();
            for (JsonNode preference : array(node, "preferences")) {
                var weight = preference.path("weight");
                if (!weight.isNumber() || !Double.isFinite(weight.doubleValue())) {
                    throw new IllegalArgumentException("Preference weight must be a finite number");
                }
                preferences.add(new Preference(regex(preference.path("pattern")), weight.doubleValue()));
            }
            return new ChoiceRule(patterns(node, "required"), patterns(node, "excluded"), preferences);
        }
    }

    private record JudgmentRule(List<Pattern> support, List<Pattern> contradict) {
        static JudgmentRule parse(JsonNode value) {
            return new JudgmentRule(patterns(value, "support"), patterns(value, "contradict"));
        }
    }

    private static boolean matches(List<Pattern> patterns, String text) {
        return patterns.stream().anyMatch(pattern -> pattern.matcher(text).find());
    }

    private static JsonNode array(JsonNode node, String name) {
        JsonNode value = node.path(name);
        if (!value.isArray()) throw new IllegalArgumentException("Expected rule array " + name);
        return value;
    }

    private static Pattern regex(JsonNode node) {
        if (!node.isTextual()) throw new IllegalArgumentException("Expected a Java regex string");
        return Pattern.compile(node.textValue());
    }

    private static List<Pattern> patterns(JsonNode node, String name) {
        var compiled = new ArrayList<Pattern>();
        for (JsonNode source : array(node, name)) compiled.add(regex(source));
        return compiled;
    }

    private static JsonNode read(Path file) throws IOException {
        if (file == null) throw new IllegalStateException("No rule file configured");
        try (var stream = Files.newInputStream(file)) {
            JsonNode rules = JSON.readTree(stream);
            if (rules == null || !rules.isObject()) throw new IOException("Expected an object of rules");
            return rules;
        } catch (IOException failure) {
            throw new IOException("Cannot read rule file " + file + ": " + failure.getMessage(), failure);
        }
    }

    public static final class Choose extends Operation<CriterionChoiceRequest, ChoiceResult>
            implements ChooseByCriterion {
        private final Settings settings;

        public Choose(RuntimeBindings bindings, Settings settings) {
            super(bindings);
            this.settings = settings;
        }

        @Override protected ChoiceResult execute(CriterionChoiceRequest input) throws IOException {
            validateAlternatives(input.criterion(), input.candidates());
            Path file = settings.configuredFile(SemanticSettings.CHOICE_RULES);
            JsonNode configured = read(file).get(input.criterion());
            if (configured == null) return NO_CHOICE;
            ChoiceRule rule = ChoiceRule.parse(configured);
            double highest = Double.NEGATIVE_INFINITY;
            String selected = null;
            for (var candidate : input.candidates()) {
                if (!rule.eligible(candidate.text())) continue;
                double score = rule.score(candidate.text());
                if (score > highest) {
                    highest = score;
                    selected = candidate.id();
                } else if (score == highest) {
                    selected = null;
                }
            }
            return selected == null ? NO_CHOICE : choice(selected);
        }
    }

    public static final class Judge extends Operation<EvidenceClaim, EvidenceVerdict> implements JudgeEvidence {
        private final Settings settings;

        public Judge(RuntimeBindings bindings, Settings settings) {
            super(bindings);
            this.settings = settings;
        }

        @Override protected EvidenceVerdict execute(EvidenceClaim input) throws IOException {
            if (input.claim().isBlank()) throw new IllegalArgumentException("Expected a nonblank claim");
            if (input.evidence().isBlank()) return UNDETERMINED;
            Path file = settings.configuredFile(SemanticSettings.JUDGMENT_RULES);
            JsonNode configured = read(file).get(input.claim());
            if (configured == null) return UNDETERMINED;
            JudgmentRule rule = JudgmentRule.parse(configured);
            boolean supported = matches(rule.support(), input.evidence());
            boolean contradicted = matches(rule.contradict(), input.evidence());
            if (supported == contradicted) return UNDETERMINED;
            return supported ? SUPPORTED : CONTRADICTED;
        }
    }
}
