package escoria.core.semantic;

import escoria.callable.semantic.SelectionRequest;
import escoria.callable.semantic.TextCandidate;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static java.text.Normalizer.Form.NFC;

public final class LexicalTokens {
    private static final Pattern TOKEN = Pattern.compile("[\\p{L}\\p{M}\\p{Nd}]+");

    private LexicalTokens() {}

    public static String normalize(String text) {
        String lowercase = Normalizer.normalize(text, NFC).toLowerCase(Locale.ROOT);
        return Normalizer.normalize(lowercase, NFC).strip();
    }

    public static List<String> tokens(String text) {
        return TOKEN.matcher(normalize(text)).results().map(match -> match.group()).toList();
    }

    public static Map<String, Long> frequencies(String text) {
        var frequencies = new HashMap<String, Long>();
        for (String token : tokens(text)) frequencies.merge(token, 1L, Long::sum);
        return frequencies;
    }

    public static double jaccard(Set<String> left, Set<String> right) {
        if (left.isEmpty() && right.isEmpty()) return 1;
        Set<String> smaller = left.size() <= right.size() ? left : right;
        Set<String> larger = smaller == left ? right : left;
        long intersection = smaller.stream().filter(larger::contains).count();
        return intersection / (double) (left.size() + (long) right.size() - intersection);
    }

    public static boolean isNormalizedToken(String text) {
        return TOKEN.matcher(text).matches() && text.equals(normalize(text));
    }

    public static void validateIds(List<String> ids) {
        var seen = new HashSet<String>();
        for (String id : ids) {
            if (id.isBlank()) throw new IllegalArgumentException("Candidate ID must not be blank");
            if (!seen.add(id)) throw new IllegalArgumentException("Duplicate candidate ID: " + id);
        }
    }

    public static void validateCandidates(String query, List<TextCandidate> candidates) {
        if (query.isBlank()) throw new IllegalArgumentException("Query must not be blank");
        validateIds(candidates.stream().map(TextCandidate::id).toList());
        for (TextCandidate candidate : candidates) {
            if (candidate.text().isBlank() || candidate.aliases().stream().anyMatch(String::isBlank)) {
                throw new IllegalArgumentException("Candidate text and aliases must not be blank: " + candidate.id());
            }
        }
    }

    public static List<String> aliasMatches(SelectionRequest input) {
        validateCandidates(input.query(), input.candidates());
        String query = normalize(input.query());
        var matches = new ArrayList<String>();
        for (TextCandidate candidate : input.candidates()) {
            if (query.equals(normalize(candidate.text())) || candidate.aliases().stream()
                    .anyMatch(alias -> query.equals(normalize(alias)))) {
                matches.add(candidate.id());
            }
        }
        return matches;
    }
}
