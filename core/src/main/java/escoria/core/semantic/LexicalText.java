package escoria.core.semantic;

import java.text.Normalizer;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

import static java.text.Normalizer.Form.NFC;

/** The shared Stage 1 lexical normalization and tokenization. */
public final class LexicalText {
    private static final Pattern TOKEN = Pattern.compile("[\\p{L}\\p{M}\\p{Nd}]+");

    private LexicalText() {}

    public static String normalize(String text) {
        return Normalizer.normalize(Normalizer.normalize(text, NFC).toLowerCase(Locale.ROOT), NFC).strip();
    }

    public static List<String> tokens(String text) {
        return TOKEN.matcher(normalize(text)).results().map(MatchResult::group).toList();
    }

    public static List<String> terms(String text) {
        return tokens(text).stream().distinct().sorted().toList();
    }

    static void validateTerms(List<String> terms) {
        String previous = null;
        for (String term : terms) {
            if (!TOKEN.matcher(term).matches() || !normalize(term).equals(term)
                    || (previous != null && previous.compareTo(term) >= 0)) {
                throw new IllegalArgumentException("Expected sorted, distinct, normalized lexical terms: " + term);
            }
            previous = term;
        }
    }

    public static double jaccard(Collection<String> left, Collection<String> right) {
        var uniqueLeft = new HashSet<>(left);
        var uniqueRight = new HashSet<>(right);
        int rightSize = uniqueRight.size();
        uniqueRight.retainAll(uniqueLeft);
        int intersection = uniqueRight.size();
        long union = (long) uniqueLeft.size() + rightSize - intersection;
        return union == 0 ? 1 : (double) intersection / union;
    }

    static double relevance(List<String> query, List<String> candidate) {
        return query.isEmpty() || candidate.isEmpty() ? 0 : jaccard(query, candidate);
    }

    static double editSimilarity(String left, String right) {
        String longer = normalize(left);
        String shorter = normalize(right);
        int longerLength = longer.codePointCount(0, longer.length());
        int shorterLength = shorter.codePointCount(0, shorter.length());
        if (longerLength < shorterLength) {
            String swap = longer;
            longer = shorter;
            shorter = swap;
            int length = longerLength;
            longerLength = shorterLength;
            shorterLength = length;
        }
        if (longerLength == 0) return 1;
        int[] points = shorter.codePoints().toArray();
        int[] previous = new int[shorterLength + 1];
        int[] current = new int[shorterLength + 1];
        for (int j = 0; j < previous.length; j++) previous[j] = j;
        for (int i = 1, offset = 0; i <= longerLength; i++) {
            int point = longer.codePointAt(offset);
            offset += Character.charCount(point);
            current[0] = i;
            for (int j = 1; j <= shorterLength; j++) {
                int substitute = previous[j - 1] + (point == points[j - 1] ? 0 : 1);
                current[j] = Math.min(substitute, Math.min(previous[j], current[j - 1]) + 1);
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return 1 - (double) previous[shorterLength] / longerLength;
    }
}
