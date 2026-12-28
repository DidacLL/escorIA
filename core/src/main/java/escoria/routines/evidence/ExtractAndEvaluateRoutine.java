package escoria.routines.evidence;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Routine;
import escoria.families.EvidenceEvaluate;
import escoria.families.Extract;
import escoria.operations.evidence.StructuredPredicateEvaluate;
import escoria.routines.extraction.LocateAndExtractRoutine;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Composed evidence evaluation routine: extracts the target value from {@code sourceText}
 * via {@link LocateAndExtractRoutine}, parses it into a typed value using the predicate's
 * kind and unit hints, and evaluates it deterministically via {@link StructuredPredicateEvaluate}.
 */
@Describe(title = "Extract & Evaluate", category = "Search, Extract & Verify", value = "Finds a specific field in text and checks whether its value meets a condition (such as a number limit or date).")
public class ExtractAndEvaluateRoutine extends Routine<EvidenceEvaluate.Input, EvidenceEvaluate.Result>
    implements EvidenceEvaluate {

    public ExtractAndEvaluateRoutine(Core core) {
        super(core);
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        Objects.requireNonNull(input, "input");
        if (input.sourceText() == null || input.sourceText().isBlank() || input.claim() == null) {
            return unresolved("Source text and claim are required.");
        }

        StructuredPredicateEvaluate.PredicateSpec predicate = input.claim().structuredPredicate();
        Extract.ExtractionTarget target = input.claim().extractionTarget();
        // Treat blank factKey or blank fieldName as absent for Dashboard OperationInput compatibility.
        if (predicate == null || predicate.factKey() == null || predicate.factKey().isBlank()
            || target == null || target.fieldName() == null || target.fieldName().isBlank()) {
            return unresolved("Structured predicate and extraction target are required.");
        }

        StructuredPredicateEvaluate.TypedValue hintTarget = resolveHintTarget(predicate);
        if (hintTarget == null || hintTarget.kind() == null) {
            return unresolved("Missing target kind hint for '" + predicate.factKey() + "'.");
        }

        // Stage 1: locate and extract the raw value span from sourceText.
        Extract.Result extracted = core.run(
            LocateAndExtractRoutine.class,
            new Extract.Input(input.sourceText(), target)
        ).await();
        if (!extracted.found() || extracted.value() == null || extracted.value().isBlank()) {
            return unresolved("Could not extract field '" + target.fieldName() + "' from source text.");
        }

        // Stage 2: parse the extracted span into the typed value expected by the predicate.
        StructuredPredicateEvaluate.TypedValue parsedValue;
        try {
            parsedValue = StructuredPredicateEvaluate.TypedValue.parse(
                extracted.value(),
                hintTarget.kind(),
                hintTarget.unit()
            );
        } catch (IllegalArgumentException failure) {
            return unresolved("Failed to parse extracted value '" + extracted.value()
                + "' as " + hintTarget.kind() + ": " + failure.getMessage());
        }

        // Stage 3: evaluate the structured predicate deterministically on the parsed fact.
        StructuredPredicateEvaluate.Result evaluation = core.run(
            StructuredPredicateEvaluate.class,
            new StructuredPredicateEvaluate.Input(
                List.of(new StructuredPredicateEvaluate.Fact(predicate.factKey(), parsedValue)),
                predicate
            )
        ).await();

        Double score = evaluation.verdict() == Verdict.UNRESOLVED ? null : 1.0;
        return new Result(evaluation.verdict(), score, evaluation.explanation());
    }

    private static StructuredPredicateEvaluate.TypedValue resolveHintTarget(
        StructuredPredicateEvaluate.PredicateSpec predicate
    ) {
        if (predicate.target() != null && predicate.target().kind() != null) {
            return predicate.target();
        }
        if (predicate.values() != null) {
            for (var candidate : predicate.values()) {
                if (candidate != null && candidate.kind() != null) {
                    return candidate;
                }
            }
        }
        return null;
    }

    private static Result unresolved(String explanation) {
        return new Result(Verdict.UNRESOLVED, null, explanation);
    }
}
