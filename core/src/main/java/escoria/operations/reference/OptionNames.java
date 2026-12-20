package escoria.operations.reference;

import escoria.families.OptionResolve;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Shared normalization and candidate resolution helpers for {@link OptionResolve}. */
public final class OptionNames {

    private static final double MARGIN_EPSILON = 1e-12;

    private OptionNames() {}

    public static String normalize(String value) {
        if (value == null) {
            return "";
        }
        return Normalizer.normalize(value.strip(), Normalizer.Form.NFC)
            .toLowerCase(Locale.ROOT).replaceAll("\\h+", " ");
    }

    public static List<String> names(OptionResolve.Option option) {
        var names = new ArrayList<String>();
        String primary = normalize(option.name());
        if (!primary.isEmpty()) {
            names.add(primary);
        }
        if (option.aliases() != null) {
            for (String alias : option.aliases()) {
                String normalized = normalize(alias);
                if (!normalized.isEmpty()) {
                    names.add(normalized);
                }
            }
        }
        return names;
    }

    public static List<String> rawNames(OptionResolve.Option option) {
        var names = new ArrayList<String>();
        if (option.name() != null && !option.name().isBlank()) {
            names.add(option.name());
        }
        if (option.aliases() != null) {
            for (String alias : option.aliases()) {
                if (alias != null && !alias.isBlank()) {
                    names.add(alias);
                }
            }
        }
        return names;
    }

    public static OptionResolve.Result resolve(LinkedHashSet<String> ids) {
        if (ids.isEmpty()) {
            return new OptionResolve.Result(OptionResolve.Status.UNRESOLVED, null, List.of());
        }
        if (ids.size() == 1) {
            return new OptionResolve.Result(OptionResolve.Status.SELECTED, ids.getFirst(), List.of());
        }
        return new OptionResolve.Result(OptionResolve.Status.AMBIGUOUS, null, List.copyOf(ids));
    }

    /**
     * Resolves distinct option scores using {@code minSimilarity} and {@code ambiguityMargin}.
     * Selects the unique best option when {@code best >= minSimilarity} and
     * {@code (best - secondBest) >= ambiguityMargin}; otherwise returns {@code AMBIGUOUS}
     * with all distinct option IDs within {@code ambiguityMargin} of {@code best}, or
     * {@code UNRESOLVED} if {@code best < minSimilarity}.
     */
    public static OptionResolve.Result resolveByScore(
        Map<String, Double> bestPerOption,
        double minSimilarity,
        double ambiguityMargin
    ) {
        if (bestPerOption.isEmpty()) {
            return new OptionResolve.Result(OptionResolve.Status.UNRESOLVED, null, List.of());
        }
        var ranked = bestPerOption.entrySet().stream()
            .sorted(Map.Entry.<String, Double>comparingByValue(Comparator.reverseOrder()))
            .toList();
        // Reject everything below minSimilarity as UNRESOLVED.
        double bestScore = ranked.getFirst().getValue();
        if (!Double.isFinite(bestScore) || bestScore < minSimilarity) {
            return new OptionResolve.Result(OptionResolve.Status.UNRESOLVED, null, List.of());
        }
        // Collect all options within ambiguityMargin of the best score; select only if unique.
        double threshold = ambiguityMargin == 0.0
            ? bestScore
            : bestScore - ambiguityMargin + MARGIN_EPSILON;
        var competing = new ArrayList<String>();
        for (var entry : ranked) {
            double score = entry.getValue();
            if (score == bestScore || (ambiguityMargin > 0.0 && score > threshold)) {
                competing.add(entry.getKey());
            }
        }
        if (competing.size() == 1) {
            return new OptionResolve.Result(OptionResolve.Status.SELECTED, competing.getFirst(), List.of());
        }
        return new OptionResolve.Result(OptionResolve.Status.AMBIGUOUS, null, List.copyOf(competing));
    }
}
