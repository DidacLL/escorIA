package escoria.families;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.protocol.InputHint;
import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.extraction.OnnxQaExtract;
import escoria.operations.extraction.PatternExtract;
import escoria.routines.extraction.LocateAndExtractRoutine;

/**
 * Extracts a targeted value and its exact UTF-16 source span from text.
 *
 * <p>All implementations share uniform empty/missing-target semantics: null or blank
 * {@code sourceText}, null {@code target}, or no match yields
 * {@code new Result("", -1, -1, 0.0, false)}.
 */
public interface Extract extends Family<Extract.Input, Extract.Result> {

    @Describe("Field name, optional description, and optional regex hint describing what to extract.")
    record ExtractionTarget(
        @Describe(value = "Field label or key name to look for.", inputHint = InputHint.SHORT_TEXT) String fieldName,
        @Describe("Optional natural-language description or question for QA extraction.") String description,
        @Describe(value = "Optional regular expression hint.", inputHint = InputHint.SHORT_TEXT) String patternHint
    ) {}

    @Describe("Source text and target specification describing the value to extract.")
    record Input(
        @Describe("Source text to extract from.") String sourceText,
        @Describe("Specification of the target field or span to extract.") ExtractionTarget target
    ) {}

    /**
     * Offsets index the original Java {@link String} using UTF-16 code units with exclusive {@code end}.
     * When {@code found} is {@code false}, {@code value} is {@code ""}, {@code start == -1},
     * {@code end == -1}, and {@code score == 0.0}.
     */
    @Describe("Extracted value, exact UTF-16 source span [start, end), score, and found flag.")
    record Result(
        @Describe("Extracted substring, or empty string when not found.") String value,
        @Describe("Inclusive UTF-16 start offset in sourceText (-1 when not found).") int start,
        @Describe("Exclusive UTF-16 end offset in sourceText (-1 when not found).") int end,
        @Describe("Method-specific match score (0.0 when not found).") double score,
        @Describe("True when a matching value was found.") boolean found
    ) {}

    static Class<? extends Operation<Input, Result>> fastest() {
        return PatternExtract.class;
    }

    static Class<? extends Operation<Input, Result>> best() {
        return OnnxQaExtract.isConfigured() ? OnnxQaExtract.class : LocateAndExtractRoutine.class;
    }

    /** Selects the best configured implementation for this Core's application root. */
    static Class<? extends Operation<Input, Result>> best(Core core) {
        return OnnxQaExtract.isConfigured(java.util.Objects.requireNonNull(core, "core").getRoot())
            ? OnnxQaExtract.class : LocateAndExtractRoutine.class;
    }

    static Class<? extends Operation<Input, Result>> adaptive() {
        return LocateAndExtractRoutine.class;
    }

    /** Uses the configured QA method when resources permit, with windowed lexical extraction as fallback. */
    static Class<? extends Operation<Input, Result>> adaptive(Core core) {
        return OnnxQaExtract.isAdaptiveCandidate(core) ? OnnxQaExtract.class : LocateAndExtractRoutine.class;
    }
}
