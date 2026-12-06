package escoria.core.semantic;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.callable.Operation;
import escoria.callable.Routine;
import escoria.callable.RuntimeBindings;
import escoria.callable.semantic.ChoiceResult;
import escoria.callable.semantic.ChooseText;
import escoria.callable.semantic.CriterionChoiceRequest;
import escoria.callable.semantic.RankText;
import escoria.callable.semantic.RankedResult;
import escoria.callable.semantic.ScoredId;
import escoria.callable.semantic.SelectionRequest;
import escoria.callable.semantic.TextCandidate;
import escoria.core.PlanDSettings;
import escoria.core.Settings;
import escoria.core.text.QwenLocalGenerator;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Referent and criterion choice Operations (choose.alias, choose.ranked.*, choose.criterion.qwen). */
final class TextChoices {
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private TextChoices() {}

    record Policy(double minimum, double lead) {}

    record PolicyAssessment(Policy policy, String unavailableReason) {
        static PolicyAssessment ok(Policy policy) {
            return new PolicyAssessment(policy, null);
        }

        static PolicyAssessment unavailable(String reason) {
            return new PolicyAssessment(null, reason);
        }
    }

    static PolicyAssessment assessLexicalPolicy(Settings settings) {
        return assessPolicy(settings, PlanDSettings.CHOOSE_RANKED_LEXICAL, 0.0, false, 1.0, 1.0);
    }

    static PolicyAssessment assessE5Policy(Settings settings) {
        return assessPolicy(settings, PlanDSettings.CHOOSE_RANKED_E5, -1.0, true, 1.0, 2.0);
    }

    private static PolicyAssessment assessPolicy(
            Settings settings,
            String group,
            double minLower,
            boolean minLowerInclusive,
            double minUpper,
            double leadUpper) {
        JsonNode effective = settings.effective(group);
        if (effective == null || effective.isNull() || !effective.isObject()) {
            return PolicyAssessment.unavailable("Settings for '" + group + "' are invalid");
        }
        JsonNode minNode = effective.get("minimum");
        JsonNode leadNode = effective.get("lead");
        if (minNode == null || minNode.isNull() || leadNode == null || leadNode.isNull()) {
            return PolicyAssessment.unavailable(
                    "Policy for '" + group + "' is not configured (set 'minimum' and 'lead')");
        }
        if (!minNode.isNumber() || !leadNode.isNumber()) {
            return PolicyAssessment.unavailable("Policy for '" + group + "' must contain numeric 'minimum' and 'lead'");
        }
        double minimum = minNode.doubleValue();
        double lead = leadNode.doubleValue();
        boolean minOk = Double.isFinite(minimum)
                && (minLowerInclusive ? minimum >= minLower : minimum > minLower)
                && minimum <= minUpper;
        boolean leadOk = Double.isFinite(lead) && lead > 0.0 && lead <= leadUpper;
        if (!minOk || !leadOk) {
            return PolicyAssessment.unavailable("Policy bounds for '" + group + "' are out of range");
        }
        return PolicyAssessment.ok(new Policy(minimum, lead));
    }

    static String combineReasons(String first, String second) {
        if (first == null) {
            return second;
        }
        if (second == null) {
            return first;
        }
        return first + "; " + second;
    }

    static final class Alias extends Operation<SelectionRequest, ChoiceResult> implements ChooseText {
        Alias(RuntimeBindings bindings) {
            super(bindings);
        }

        @Override
        protected ChoiceResult execute(SelectionRequest input) {
            Objects.requireNonNull(input, "input");
            SemanticValidation.requireNonBlank(input.query(), "query");
            SemanticValidation.validateCandidates(input.candidates());
            if (input.candidates().isEmpty()) {
                return new ChoiceResult(Optional.empty());
            }
            List<String> matched = SemanticValidation.resolveExactAliases(input.query(), input.candidates());
            return matched.size() == 1
                    ? new ChoiceResult(Optional.of(matched.getFirst()))
                    : new ChoiceResult(Optional.empty());
        }
    }

    static final class RankedLexical extends Routine<SelectionRequest, ChoiceResult> implements ChooseText {
        private final Settings settings;

        RankedLexical(RuntimeBindings bindings, Settings settings) {
            super(bindings);
            this.settings = Objects.requireNonNull(settings, "settings");
        }

        @Override
        protected ChoiceResult execute(SelectionRequest input) throws Exception {
            PolicyAssessment policy = assessLexicalPolicy(settings);
            if (policy.unavailableReason() != null) {
                throw new IllegalStateException(policy.unavailableReason());
            }
            return executeRankedChoice(input, "rank.lexical", policy.policy(), operations());
        }
    }

    static final class RankedE5 extends Routine<SelectionRequest, ChoiceResult> implements ChooseText {
        private final Settings settings;
        private final E5Encoder e5;

        RankedE5(RuntimeBindings bindings, Settings settings, E5Encoder e5) {
            super(bindings);
            this.settings = Objects.requireNonNull(settings, "settings");
            this.e5 = Objects.requireNonNull(e5, "e5");
        }

        @Override
        protected ChoiceResult execute(SelectionRequest input) throws Exception {
            Optional<String> e5Error = e5.unavailabilityReason();
            if (e5Error.isPresent()) {
                throw new IllegalStateException(e5Error.get());
            }
            PolicyAssessment policy = assessE5Policy(settings);
            if (policy.unavailableReason() != null) {
                throw new IllegalStateException(policy.unavailableReason());
            }
            return executeRankedChoice(input, "rank.e5", policy.policy(), operations());
        }
    }

    private static ChoiceResult executeRankedChoice(
            SelectionRequest input,
            String rankOperationId,
            Policy policy,
            escoria.callable.OperationLookup operations) throws Exception {
        Objects.requireNonNull(input, "input");
        SemanticValidation.requireNonBlank(input.query(), "query");
        SemanticValidation.validateCandidates(input.candidates());
        if (input.candidates().isEmpty()) {
            return new ChoiceResult(Optional.empty());
        }
        List<String> exactMatches = SemanticValidation.resolveExactAliases(input.query(), input.candidates());
        if (exactMatches.size() == 1) {
            return new ChoiceResult(Optional.of(exactMatches.getFirst()));
        }
        if (exactMatches.size() > 1) {
            return new ChoiceResult(Optional.empty());
        }

        RankedResult ranked = operations.require(rankOperationId, RankText.class).call(input);
        List<ScoredId> items = ranked.items();
        if (items.isEmpty()) {
            return new ChoiceResult(Optional.empty());
        }
        double top = items.getFirst().score().value();
        if (!Double.isFinite(top) || top < policy.minimum()) {
            return new ChoiceResult(Optional.empty());
        }
        if (items.size() == 1) {
            return new ChoiceResult(Optional.of(items.getFirst().id()));
        }
        double second = items.get(1).score().value();
        if (!Double.isFinite(second) || top <= second || (top - second) < policy.lead()) {
            return new ChoiceResult(Optional.empty());
        }
        return new ChoiceResult(Optional.of(items.getFirst().id()));
    }

    static final class CriterionQwen extends Operation<CriterionChoiceRequest, ChoiceResult> {
        private static final String SYSTEM_PROMPT =
                "Choose the single option justified by the criterion and the supplied descriptions. "
                        + "Return NONE for a tie or insufficient evidence.";

        private final Settings settings;
        private final QwenLocalGenerator qwen;

        CriterionQwen(RuntimeBindings bindings, Settings settings, QwenLocalGenerator qwen) {
            super(bindings);
            this.settings = Objects.requireNonNull(settings, "settings");
            this.qwen = Objects.requireNonNull(qwen, "qwen");
        }

        @Override
        protected ChoiceResult execute(CriterionChoiceRequest input) throws Exception {
            Objects.requireNonNull(input, "input");
            SemanticValidation.requireNonBlank(input.criterion(), "criterion");
            SemanticValidation.validateCandidates(input.candidates());
            Optional<String> unavailable = qwen.unavailabilityReason();
            if (unavailable.isPresent()) {
                throw new IllegalStateException(unavailable.get());
            }
            if (input.candidates().isEmpty()) {
                return new ChoiceResult(Optional.empty());
            }

            Map<String, String> options = new LinkedHashMap<>();
            Map<String, String> labelToOriginalId = new LinkedHashMap<>();
            List<String> labels = new ArrayList<>(input.candidates().size() + 1);
            for (int i = 0; i < input.candidates().size(); i++) {
                TextCandidate candidate = input.candidates().get(i);
                String label = "C" + i;
                options.put(label, candidate.text());
                labelToOriginalId.put(label, candidate.id());
                labels.add(label);
            }
            labels.add("NONE");

            ObjectNode schema = labelEnumSchema(labels);
            String userPrompt = serializePrompt(input.criterion(), options);
            int maxTokens = Math.min(configuredQwenMaxTokens(settings), 64);

            JsonNode output = qwen.completeJson(SYSTEM_PROMPT, userPrompt, schema, maxTokens);
            if (!output.isObject() || output.size() != 1 || !output.has("label") || !output.get("label").isTextual()) {
                throw new IllegalStateException("Malformed choice JSON from Qwen: " + output);
            }
            String chosenLabel = output.get("label").textValue();
            if ("NONE".equals(chosenLabel)) {
                return new ChoiceResult(Optional.empty());
            }
            String originalId = labelToOriginalId.get(chosenLabel);
            if (originalId == null) {
                throw new IllegalStateException("Unexpected choice label from Qwen: " + chosenLabel);
            }
            return new ChoiceResult(Optional.of(originalId));
        }

        private static ObjectNode labelEnumSchema(List<String> labels) {
            var enumArray = JSON.arrayNode();
            labels.forEach(enumArray::add);
            var labelSchema = JSON.objectNode().put("type", "string");
            labelSchema.set("enum", enumArray);
            var properties = JSON.objectNode();
            properties.set("label", labelSchema);
            var schema = JSON.objectNode().put("type", "object");
            schema.set("properties", properties);
            schema.set("required", JSON.arrayNode().add("label"));
            schema.put("additionalProperties", false);
            return schema;
        }

        private static String serializePrompt(String criterion, Map<String, String> options) {
            try {
                return MAPPER.writeValueAsString(Map.of("criterion", criterion, "options", options));
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("Failed to serialize criterion choice prompt", e);
            }
        }
    }

    static int configuredQwenMaxTokens(Settings settings) {
        JsonNode effective = settings.effective(PlanDSettings.GENERATOR_QWEN);
        int configured = effective != null ? effective.path("maxTokens").asInt(512) : 512;
        return Math.max(1, configured);
    }
}
