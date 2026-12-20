package escoria.operations.summarization;

import escoria.toolkit.TextProcessing;

import java.util.HashSet;
import java.util.List;

/** Shared sentence preparation for the extractive strategies. */
final class SummarySentences {

    private SummarySentences() {}

    static List<String> distinct(String text) {
        var seen = new HashSet<String>();
        return TextProcessing.sentences(text).stream()
            .filter(sentence -> seen.add(TextProcessing.normalize(sentence)))
            .toList();
    }

    static int limit(int requested, int available) {
        return Math.min(requested > 0 ? requested : 3, available);
    }
}
