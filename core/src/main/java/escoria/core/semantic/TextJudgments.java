package escoria.core.semantic;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.semantic.EvidenceClaim;
import escoria.callable.semantic.EvidenceVerdict;
import escoria.callable.semantic.JudgeRequest;
import escoria.callable.semantic.Judgment;
import escoria.callable.semantic.TextCriterion;
import escoria.callable.semantic.TextCriterionMode;
import escoria.callable.semantic.TextRange;
import escoria.core.Settings;
import escoria.core.text.QwenLocalGenerator;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Text judgment Operations (judge.text-condition, judge.support.qwen). */
final class TextJudgments {
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private TextJudgments() {}

    static final class TextCondition extends Operation<JudgeRequest, Judgment> {
        TextCondition(RuntimeBindings bindings) {
            super(bindings);
        }

        @Override
        protected Judgment execute(JudgeRequest input) {
            Objects.requireNonNull(input, "input");
            String evidence = Objects.requireNonNull(input.evidence(), "evidence");
            TextCriterion criterion = Objects.requireNonNull(input.criterion(), "criterion");
            TextCriterionMode mode = Objects.requireNonNull(criterion.mode(), "mode");
            String expression = Objects.requireNonNull(criterion.expression(), "expression");

            int flags = criterion.ignoreCase() ? (Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE) : 0;
            if (mode == TextCriterionMode.CONTAINS_LITERAL) {
                if (expression.isEmpty()) {
                    throw new IllegalArgumentException("Literal expression must not be empty");
                }
                Pattern pattern = Pattern.compile(Pattern.quote(expression), flags);
                Matcher matcher = pattern.matcher(evidence);
                return matcher.find()
                        ? new Judgment(true, Optional.of(new TextRange(matcher.start(), matcher.end())))
                        : new Judgment(false, Optional.empty());
            }

            Pattern pattern = Pattern.compile(expression, flags);
            Matcher matcher = pattern.matcher(evidence);
            boolean matched = mode == TextCriterionMode.MATCHES_REGEX ? matcher.matches() : matcher.find();
            return matched
                    ? new Judgment(true, Optional.of(new TextRange(matcher.start(), matcher.end())))
                    : new Judgment(false, Optional.empty());
        }
    }

    static final class SupportQwen extends Operation<EvidenceClaim, EvidenceVerdict> {
        private static final String SYSTEM_PROMPT =
                "Evaluate the claim using only the supplied evidence. "
                        + "SUPPORTED means the evidence supports the claim; "
                        + "CONTRADICTED means it supports the opposite; "
                        + "otherwise return UNDETERMINED.";
        private static final ObjectNode SCHEMA = verdictSchema();

        private final Settings settings;
        private final QwenLocalGenerator qwen;

        SupportQwen(RuntimeBindings bindings, Settings settings, QwenLocalGenerator qwen) {
            super(bindings);
            this.settings = Objects.requireNonNull(settings, "settings");
            this.qwen = Objects.requireNonNull(qwen, "qwen");
        }

        @Override
        protected EvidenceVerdict execute(EvidenceClaim input) throws Exception {
            Objects.requireNonNull(input, "input");
            Objects.requireNonNull(input.evidence(), "evidence");
            SemanticValidation.requireNonBlank(input.claim(), "claim");
            Optional<String> unavailable = qwen.unavailabilityReason();
            if (unavailable.isPresent()) {
                throw new IllegalStateException(unavailable.get());
            }
            if (input.evidence().isBlank()) {
                return EvidenceVerdict.UNDETERMINED;
            }

            String userPrompt = serializePrompt(input.evidence(), input.claim());
            int maxTokens = Math.min(TextChoices.configuredQwenMaxTokens(settings), 64);

            JsonNode output = qwen.completeJson(SYSTEM_PROMPT, userPrompt, SCHEMA, maxTokens);
            if (!output.isObject() || output.size() != 1 || !output.has("label") || !output.get("label").isTextual()) {
                throw new IllegalStateException("Malformed support verdict JSON from Qwen: " + output);
            }
            String label = output.get("label").textValue();
            return switch (label) {
                case "SUPPORTED" -> EvidenceVerdict.SUPPORTED;
                case "CONTRADICTED" -> EvidenceVerdict.CONTRADICTED;
                case "UNDETERMINED" -> EvidenceVerdict.UNDETERMINED;
                default -> throw new IllegalStateException("Unexpected verdict label from Qwen: " + label);
            };
        }

        private static ObjectNode verdictSchema() {
            var enumArray = JSON.arrayNode()
                    .add("SUPPORTED")
                    .add("CONTRADICTED")
                    .add("UNDETERMINED");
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

        private static String serializePrompt(String evidence, String claim) {
            try {
                return MAPPER.writeValueAsString(Map.of("evidence", evidence, "claim", claim));
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("Failed to serialize support judgment prompt", e);
            }
        }
    }
}
