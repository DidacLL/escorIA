package escoria.operations.similarity;

import escoria.toolkit.TextProcessing;
import java.util.regex.Pattern;

/** Shared normalization for deterministic text-pair comparisons. */
final class SimilarityText {

    private static final Pattern WHITESPACE = Pattern.compile("(?U)\\s+");

    private SimilarityText() {}

    static String normalize(String text) {
        return WHITESPACE.matcher(TextProcessing.normalize(text)).replaceAll(" ").strip();
    }
}
