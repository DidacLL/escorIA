package escoria.toolkit;

import java.text.BreakIterator;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.regex.Pattern;

/**
 * Optional Developer Toolkit helpers for lightweight text normalization, tokenization,
 * sentence splitting, edit distance, and vector similarity.
 */
public final class TextProcessing {

    private static final Pattern NON_WORD = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");

    private TextProcessing() {}

    /** Lowercases text and strips diacritics (useful for Catalan/Spanish/English lexical matching). */
    public static String normalize(String text) {
        if (text == null) {
            return "";
        }
        String decomposed = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return MARKS.matcher(decomposed).replaceAll("");
    }

    /** Splits normalized text into non-empty alphanumeric tokens. */
    public static List<String> tokenize(String text) {
        String normalized = normalize(text).strip();
        if (normalized.isEmpty()) {
            return List.of();
        }
        var tokens = new ArrayList<String>();
        for (String token : NON_WORD.split(normalized)) {
            if (!token.isEmpty()) {
                tokens.add(token);
            }
        }
        return tokens;
    }

    /** Counts token frequencies in {@code text}. */
    public static Map<String, Integer> termFrequencies(String text) {
        var counts = new HashMap<String, Integer>();
        for (String token : tokenize(text)) {
            counts.merge(token, 1, Integer::sum);
        }
        return counts;
    }

    /** Splits text into non-blank sentences. */
    public static List<String> sentences(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        var result = new ArrayList<String>();
        var sentences = BreakIterator.getSentenceInstance(Locale.ROOT);
        sentences.setText(text);
        for (int start = sentences.first(), end = sentences.next(); end != BreakIterator.DONE;
            start = end, end = sentences.next()) {
            String trimmed = text.substring(start, end).strip();
            if (!trimmed.isEmpty()) {
                result.add(trimmed);
            }
        }
        return result;
    }

    /** Selects distinct source sentences by recurring terms. The default is three sentences. */
    public static String summarize(String text, int maxSentences) {
        var distinctSentences = new ArrayList<String>();
        var termSets = new ArrayList<Set<String>>();
        var seen = new HashSet<String>();
        var sentenceFrequency = new HashMap<String, Integer>();
        for (String sentence : sentences(text)) {
            if (!seen.add(normalize(sentence))) {
                continue;
            }
            Set<String> terms = Set.copyOf(tokenize(sentence));
            distinctSentences.add(sentence);
            termSets.add(terms);
            for (String term : terms) {
                sentenceFrequency.merge(term, 1, Integer::sum);
            }
        }

        record Scored(int index, double score) {}
        var scored = new ArrayList<Scored>(distinctSentences.size());
        for (int i = 0; i < distinctSentences.size(); i++) {
            double score = termSets.get(i).stream().mapToInt(sentenceFrequency::get).average().orElse(0.0);
            scored.add(new Scored(i, score));
        }
        // Choose by coverage, then present the passages in their source order.
        int limit = maxSentences > 0 ? maxSentences : 3;
        return scored.stream()
            .sorted(Comparator.comparingDouble(Scored::score).reversed().thenComparingInt(Scored::index))
            .limit(limit)
            .map(Scored::index)
            .sorted()
            .map(distinctSentences::get)
            .collect(Collectors.joining(" "));
    }

    /** Standard Levenshtein edit distance between two strings. */
    public static int levenshtein(String a, String b) {
        int m = a.length();
        int n = b.length();
        int[] prev = new int[n + 1];
        int[] curr = new int[n + 1];
        for (int j = 0; j <= n; j++) {
            prev[j] = j;
        }
        for (int i = 1; i <= m; i++) {
            curr[0] = i;
            for (int j = 1; j <= n; j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                curr[j] = Math.min(Math.min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] swap = prev;
            prev = curr;
            curr = swap;
        }
        return prev[n];
    }

    /** Cosine similarity between two dense float vectors (returns 0.0 for zero-norm or mismatched lengths). */
    public static double cosine(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length || a.length == 0) {
            return 0.0;
        }
        double dot = 0.0;
        double normA = 0.0;
        double normB = 0.0;
        for (int i = 0; i < a.length; i++) {
            dot += (double) a[i] * b[i];
            normA += (double) a[i] * a[i];
            normB += (double) b[i] * b[i];
        }
        double denom = Math.sqrt(normA) * Math.sqrt(normB);
        return denom == 0.0 ? 0.0 : dot / denom;
    }

    /** Softmax over a small array of logits. */
    public static double[] softmax(float[] logits) {
        double max = Double.NEGATIVE_INFINITY;
        for (float v : logits) {
            if (!Float.isFinite(v)) {
                throw new IllegalArgumentException("Expected finite class scores.");
            }
            if (v > max) {
                max = v;
            }
        }
        double[] exp = new double[logits.length];
        double sum = 0.0;
        for (int i = 0; i < logits.length; i++) {
            exp[i] = Math.exp(logits[i] - max);
            sum += exp[i];
        }
        for (int i = 0; i < exp.length; i++) {
            exp[i] /= sum;
        }
        return exp;
    }
}
