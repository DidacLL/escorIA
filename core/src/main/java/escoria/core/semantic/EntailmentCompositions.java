package escoria.core.semantic;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.semantic.ChoiceResult;
import escoria.callable.semantic.ChooseByCriterion;
import escoria.callable.semantic.CriterionChoiceRequest;
import escoria.callable.semantic.EvidenceClaim;
import escoria.callable.semantic.EvidenceVerdict;
import escoria.callable.semantic.JudgeEvidence;

import java.text.BreakIterator;
import java.util.Locale;

import static escoria.callable.semantic.EvidenceVerdict.SUPPORTED;
import static escoria.callable.semantic.EvidenceVerdict.UNDETERMINED;
import static escoria.core.semantic.SemanticOperations.NO_CHOICE;
import static escoria.core.semantic.SemanticOperations.choice;
import static escoria.core.semantic.SemanticOperations.validateAlternatives;

public final class EntailmentCompositions {
    private static final String ENTAILMENT = "judge.evidence.nli";

    private EntailmentCompositions() {}

    /** Assesses a condition independently against each alternative's description. */
    public static final class Choose extends Operation<CriterionChoiceRequest, ChoiceResult>
            implements ChooseByCriterion {
        public Choose(RuntimeBindings bindings) {
            super(bindings);
        }

        @Override
        protected ChoiceResult execute(CriterionChoiceRequest input) throws Exception {
            validateAlternatives(input.criterion(), input.candidates());
            if (input.candidates().isEmpty()) return NO_CHOICE;

            var entailment = operations().require(ENTAILMENT, JudgeEvidence.class);
            String supportedId = null;
            boolean uncertain = false;
            for (var candidate : input.candidates()) {
                var verdict = entailment.call(new EvidenceClaim(candidate.text(), input.criterion()));
                switch (verdict) {
                    case SUPPORTED -> {
                        if (supportedId != null) return NO_CHOICE;
                        supportedId = candidate.id();
                    }
                    case UNDETERMINED -> uncertain = true;
                    case CONTRADICTED -> { }
                }
            }
            return uncertain || supportedId == null ? NO_CHOICE : choice(supportedId);
        }
    }

    /** Resolves evidence whose relevant statements can be assessed separately. */
    public static final class JudgeSentences extends Operation<EvidenceClaim, EvidenceVerdict>
            implements JudgeEvidence {
        public JudgeSentences(RuntimeBindings bindings) {
            super(bindings);
        }

        @Override
        protected EvidenceVerdict execute(EvidenceClaim input) throws Exception {
            if (input.claim().isBlank()) throw new IllegalArgumentException("Expected a nonblank claim");
            if (input.evidence().isBlank()) return UNDETERMINED;

            var entailment = operations().require(ENTAILMENT, JudgeEvidence.class);
            var boundaries = BreakIterator.getSentenceInstance(Locale.ROOT);
            boundaries.setText(input.evidence());
            var combined = UNDETERMINED;
            for (int start = boundaries.first(), end = boundaries.next();
                    end != BreakIterator.DONE; start = end, end = boundaries.next()) {
                var sentence = input.evidence().substring(start, end).strip();
                if (sentence.isEmpty()) continue;
                var verdict = entailment.call(new EvidenceClaim(sentence, input.claim()));
                if (verdict == UNDETERMINED) continue;
                if (combined != UNDETERMINED && combined != verdict) return UNDETERMINED;
                combined = verdict;
            }
            return combined;
        }
    }
}
