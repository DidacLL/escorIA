package escoria.toolkit;

import ai.onnxruntime.OrtException;
import escoria.families.TextExtract;

import java.util.Set;

/** Finds source spans with a local ONNX extractive QA export with a no-answer score. */
public final class OnnxAnswers {

    private OnnxAnswers() {}

    /**
     * Searches overlapping windows with a loaded QA model. Answer offsets refer to the supplied
     * context, with an exclusive end. The score is the span's logit margin over no answer.
     * The caller owns the model and chooses the window sizes.
     */
    public static TextExtract.Result find(
        OnnxSupport.LoadedModel model, String context, String question,
        int windowChars, int overlapChars, int maxAnswerTokens
    ) throws OrtException {
        if (windowChars <= 0 || overlapChars < 0 || overlapChars >= windowChars || maxAnswerTokens <= 0) {
            throw new IllegalArgumentException("Expected a positive window and answer limit, and overlap smaller than the window.");
        }
        if (context == null || context.isBlank()) {
            return new TextExtract.Result("", -1, -1, 0.0, false);
        }

        // Overlap gives a span that straddles a window boundary a chance to appear whole.
        TextExtract.Result best = new TextExtract.Result("", -1, -1, 0.0, false);
        for (int offset = 0; offset < context.length(); offset += windowChars - overlapChars) {
            int endOffset = offset + Math.min(windowChars, context.length() - offset);
            // Keep a surrogate pair intact when it straddles the window boundary.
            int windowStart = splitsCodePoint(context, offset) ? offset - 1 : offset;
            int windowEnd = splitsCodePoint(context, endOffset) ? endOffset + 1 : endOffset;
            String window = context.substring(windowStart, windowEnd);
            TextExtract.Result candidate = findInWindow(model, question, window, windowStart, maxAnswerTokens);
            if (candidate.found() && candidate.score() > best.score()) {
                best = candidate;
            }
            if (endOffset == context.length()) {
                break;
            }
        }
        return best;
    }

    private static TextExtract.Result findInWindow(
        OnnxSupport.LoadedModel model, String question, String window, int baseOffset, int maxAnswerTokens
    ) throws OrtException {
        var encoded = model.tokenizer().encode(question, window);
        try (var result = OnnxSupport.run(model, encoded, Set.of("start_logits", "end_logits"))) {
            float[] startLogits = ((float[][]) result.get("start_logits").orElseThrow().getValue())[0];
            float[] endLogits = ((float[][]) result.get("end_logits").orElseThrow().getValue())[0];

            var offsets = encoded.getCharTokenSpans();
            var sequences = encoded.getSequenceIds();
            int tokenCount = offsets.length;
            if (startLogits.length != tokenCount || endLogits.length != tokenCount || tokenCount == 0) {
                throw new IllegalArgumentException("Expected one QA start and end score per input token.");
            }

            // Supported exports use the initial classification token to score an absent answer.
            double noAnswer = (double) startLogits[0] + endLogits[0];
            int bestStart = -1;
            int bestEnd = -1;
            double bestMargin = 0.0;

            for (int start = 1; start < tokenCount; start++) {
                // In the tokenizer's input pair, the question is sequence 0 and the context is 1.
                if (sequences[start] != 1 || offsets[start] == null) {
                    continue;
                }
                int endLimit = start + Math.min(maxAnswerTokens, tokenCount - start);
                for (int end = start; end < endLimit && sequences[end] == 1; end++) {
                    if (offsets[end] == null || offsets[end].getEnd() <= offsets[start].getStart()) {
                        continue;
                    }
                    double margin = (double) startLogits[start] + endLogits[end] - noAnswer;
                    if (margin > bestMargin) {
                        bestMargin = margin;
                        bestStart = offsets[start].getStart();
                        bestEnd = offsets[end].getEnd();
                    }
                }
            }

            if (bestStart < 0) {
                return new TextExtract.Result("", -1, -1, 0.0, false);
            }
            // DJL reports Unicode code point offsets. Java substring indexes UTF-16 units.
            int charStart = window.offsetByCodePoints(0, bestStart);
            int charEnd = window.offsetByCodePoints(charStart, bestEnd - bestStart);
            String span = window.substring(charStart, charEnd);
            return new TextExtract.Result(span, baseOffset + charStart, baseOffset + charEnd, bestMargin, !span.isBlank());
        }
    }

    private static boolean splitsCodePoint(String text, int offset) {
        return offset > 0 && offset < text.length()
            && Character.isSurrogatePair(text.charAt(offset - 1), text.charAt(offset));
    }
}
