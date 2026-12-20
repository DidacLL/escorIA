package escoria.families;

import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.extraction.OnnxQaExtract;
import escoria.operations.extraction.PatternExtract;
import escoria.routines.LocateAndExtractRoutine;

/**
 * Extracts a targeted value and its exact UTF-16 source span from text.
 *
 * <p>All implementations share uniform empty/missing-target semantics: null or blank
 * {@code sourceText}, null {@code target}, or no match yields
 * {@code new Result("", -1, -1, 0.0, false)}.
 */
public interface Extract extends Family<Extract.Input, Extract.Result> {

    record ExtractionTarget(String fieldName, String description, String patternHint) {}

    record Input(String sourceText, ExtractionTarget target) {}

    /**
     * Offsets index the original Java {@link String} using UTF-16 code units with exclusive {@code end}.
     * When {@code found} is {@code false}, {@code value} is {@code ""}, {@code start == -1},
     * {@code end == -1}, and {@code score == 0.0}.
     */
    record Result(String value, int start, int end, double score, boolean found) {}

    static Class<? extends Operation<Input, Result>> fastest() {
        return PatternExtract.class;
    }

    static Class<? extends Operation<Input, Result>> best() {
        return OnnxQaExtract.isConfigured() ? OnnxQaExtract.class : LocateAndExtractRoutine.class;
    }

    static Class<? extends Operation<Input, Result>> adaptive() {
        return LocateAndExtractRoutine.class;
    }
}
