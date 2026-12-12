package escoria.core.semantic;

import com.fasterxml.jackson.databind.ObjectMapper;
import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.semantic.ChoiceResult;
import escoria.callable.semantic.ChooseByCriterion;
import escoria.callable.semantic.CriterionChoiceRequest;
import escoria.callable.semantic.EvidenceClaim;
import escoria.callable.semantic.EvidenceVerdict;
import escoria.callable.semantic.JudgeEvidence;
import escoria.core.text.LocalCompletion;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import static escoria.callable.semantic.EvidenceVerdict.UNDETERMINED;
import static escoria.core.semantic.SemanticOperations.NO_CHOICE;
import static escoria.core.semantic.SemanticOperations.choice;
import static escoria.core.semantic.SemanticOperations.validateAlternatives;

public final class DecisionOperations {
    private static final ObjectMapper JSON = new ObjectMapper();

    private DecisionOperations() {}

    static String choiceContext(CriterionChoiceRequest input, List<String> labels) throws Exception {
        var task = new StringBuilder("Criterion: ")
                .append(JSON.writeValueAsString(input.criterion())).append("\nAlternatives:\n");
        task.append(labels.getFirst().strip()).append(": unresolved\n");
        for (int i = 0; i < input.candidates().size(); i++) {
            var candidate = input.candidates().get(i);
            task.append(labels.get(i + 1).strip()).append(": ")
                    .append(JSON.writeValueAsString(candidate.text()));
            if (!candidate.aliases().isEmpty()) {
                task.append(" aliases=").append(JSON.writeValueAsString(candidate.aliases()));
            }
            task.append('\n');
        }
        return task.append("Selected label:").toString();
    }

    private static String grammar(List<String> labels) {
        return "root ::= " + labels.stream().map(label -> "\"" + label + "\"")
                .collect(Collectors.joining(" | ")) + "\n";
    }

    static ChoiceResult resolved(CriterionChoiceRequest input, int labelIndex) {
        return labelIndex == 0 ? NO_CHOICE : choice(input.candidates().get(labelIndex - 1).id());
    }

    public static final class ChooseConstrained extends Operation<CriterionChoiceRequest, ChoiceResult>
            implements ChooseByCriterion {
        private final LocalCompletion completion;

        public ChooseConstrained(RuntimeBindings bindings, LocalCompletion completion) {
            super(bindings);
            this.completion = completion;
        }

        @Override protected ChoiceResult execute(CriterionChoiceRequest input) throws Exception {
            validateAlternatives(input.criterion(), input.candidates());
            if (input.candidates().isEmpty()) return NO_CHOICE;
            int width = Integer.toString(input.candidates().size()).length();
            var labels = new ArrayList<String>(input.candidates().size() + 1);
            for (int i = 0; i <= input.candidates().size(); i++) {
                labels.add(String.format(Locale.ROOT, "%0" + width + "d", i));
            }
            String context = """
                    Select one supplied alternative that best satisfies the criterion.
                    If none qualifies, information is missing, or there is no unique best alternative, use the unresolved label.
                    Reply with the label alone.
                    """ + choiceContext(input, labels);
            String label = completion.complete(context, grammar(labels));
            int index = labels.indexOf(label);
            if (index < 0) throw new IllegalArgumentException("Unrecognized constrained choice label: " + label);
            return resolved(input, index);
        }
    }

    public static final class JudgeConstrained extends Operation<EvidenceClaim, EvidenceVerdict>
            implements JudgeEvidence {
        private static final String VERDICTS = grammar(List.of("SUPPORTED", "CONTRADICTED", "UNDETERMINED"));
        private final LocalCompletion completion;

        public JudgeConstrained(RuntimeBindings bindings, LocalCompletion completion) {
            super(bindings);
            this.completion = completion;
        }

        @Override protected EvidenceVerdict execute(EvidenceClaim input) throws Exception {
            if (input.claim().isBlank()) throw new IllegalArgumentException("Expected a nonblank claim");
            if (input.evidence().isBlank()) return UNDETERMINED;
            String prompt = """
                    Judge only whether the supplied evidence supports or contradicts the supplied claim.
                    Reply SUPPORTED if the evidence supports the claim.
                    Reply CONTRADICTED if the evidence supports the opposite.
                    Reply UNDETERMINED if the evidence is insufficient or conflicting.
                    Evidence: %s
                    Claim: %s
                    Verdict:""".formatted(JSON.writeValueAsString(input.evidence()), JSON.writeValueAsString(input.claim()));
            return EvidenceVerdict.valueOf(completion.complete(prompt, VERDICTS));
        }
    }
}
