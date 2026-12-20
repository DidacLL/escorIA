package escoria.operations.extraction;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.Extract;
import escoria.toolkit.TextProcessing;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic structured extraction over text using explicit {@code patternHint} regexes,
 * labeled {@code fieldName: value} / {@code fieldName = value} pairs, ISO-8601 dates/timestamps,
 * and numeric quantities with optional units.
 */
public class PatternExtract extends Operation<Extract.Input, Extract.Result> implements Extract {

    private static final Pattern ISO_TEMPORAL = Pattern.compile(
        "\\b\\d{4}-(?:0[1-9]|1[0-2])-(?:0[1-9]|[12]\\d|3[01])"
            + "(?:[T ](?:[01]\\d|2[0-3]):[0-5]\\d(?::[0-5]\\d(?:\\.\\d+)?)?(?:Z|[+-](?:[01]\\d|2[0-3]):?[0-5]\\d)?)?\\b"
    );

    private static final Pattern NUMERIC_WITH_UNIT = Pattern.compile(
        "(?<![\\p{L}\\p{N}._-])"
            + "([+-]?(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d+)?)"
            + "(?:[ \\t]*(%|°[CF]?|[A-Za-zµμ]+(?:/[A-Za-z]+)?))?"
            + "(?![\\p{L}\\p{N}_])"
    );

    private static final Pattern CAMEL_OR_SEPARATOR = Pattern.compile("(?<=[a-z0-9])(?=[A-Z])|[_\\-\\s]+");

    private static final Set<String> NON_UNIT_WORDS = Set.of(
        "a", "an", "and", "are", "as", "at", "be", "before", "after", "between", "but", "by",
        "for", "from", "had", "has", "have", "if", "in", "into", "is", "it", "nor", "not", "of",
        "on", "onto", "or", "over", "per", "since", "so", "than", "that", "the", "this", "to",
        "under", "until", "was", "were", "when", "where", "which", "with", "yet",
        "al", "de", "del", "el", "en", "i", "la", "o", "y"
    );

    private static final Set<String> TEMPORAL_HINT_TOKENS = Set.of(
        "date", "time", "timestamp", "deadline", "day", "month", "year", "when",
        "created", "updated", "expires", "expiry", "issued", "born", "birth",
        "start", "started", "end", "ended", "data", "fecha"
    );

    private static final Set<String> NUMERIC_HINT_TOKENS = Set.of(
        "amount", "price", "cost", "total", "sum", "count", "number", "num", "qty", "quantity",
        "weight", "mass", "height", "width", "length", "depth", "distance", "speed", "velocity",
        "temp", "temperature", "age", "score", "rate", "percent", "percentage", "ratio", "size",
        "duration", "limit", "threshold", "max", "min", "balance", "budget", "fee", "tax",
        "salary", "revenue", "volume", "area", "pressure", "voltage", "power", "energy",
        "capacity", "units", "kg", "g", "mg", "km", "m", "cm", "mm", "ms", "usd", "eur", "gbp"
    );

    public PatternExtract(Core core) {
        super(core);
    }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        Objects.requireNonNull(input, "input");
        String sourceText = input.sourceText();
        ExtractionTarget target = input.target();
        if (sourceText == null || sourceText.isBlank() || target == null) {
            return notFound();
        }

        if (target.patternHint() != null && !target.patternHint().isBlank()) {
            return matchPatternHint(sourceText, target.patternHint());
        }

        if (target.fieldName() != null && !target.fieldName().isBlank()) {
            Result labeled = matchLabeledField(sourceText, target.fieldName());
            if (labeled.found()) {
                return labeled;
            }
        }

        return matchTypedFallback(sourceText, target);
    }

    private static Result matchPatternHint(String sourceText, String patternHint) {
        Pattern pattern = Pattern.compile(patternHint);
        Matcher matcher = pattern.matcher(sourceText);
        while (matcher.find()) {
            int start = -1;
            int end = -1;
            if (matcher.groupCount() >= 1) {
                if (matcher.start(1) >= 0) {
                    start = matcher.start(1);
                    end = matcher.end(1);
                } else {
                    for (int g = 2; g <= matcher.groupCount(); g++) {
                        if (matcher.start(g) >= 0) {
                            start = matcher.start(g);
                            end = matcher.end(g);
                            break;
                        }
                    }
                }
            }
            if (start < 0) {
                start = matcher.start(0);
                end = matcher.end(0);
            }
            Result trimmed = trimmedResult(sourceText, start, end, 1.0);
            if (trimmed.found()) {
                return trimmed;
            }
        }
        return notFound();
    }

    private static Result matchLabeledField(String sourceText, String fieldName) {
        String fieldPattern = buildFlexibleFieldPattern(fieldName.strip());
        if (fieldPattern.isEmpty()) {
            return notFound();
        }
        Pattern labeled = Pattern.compile(
            "(?<![\\p{L}\\p{N}_])" + fieldPattern
                + "[ \\t]*[:=][ \\t]*(.+?)(?=\\s*(?:[;|]\\s*[\\p{L}\\p{N}_\\- ]{1,40}\\s*[:=]|\\r?\\n|$))",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
        );
        Matcher matcher = labeled.matcher(sourceText);
        while (matcher.find()) {
            Result candidate = trimmedResult(sourceText, matcher.start(1), matcher.end(1), 0.95);
            if (candidate.found()) {
                return candidate;
            }
        }
        return notFound();
    }

    private static String buildFlexibleFieldPattern(String fieldName) {
        String[] parts = CAMEL_OR_SEPARATOR.split(fieldName);
        var quoted = new ArrayList<String>(parts.length);
        for (String part : parts) {
            if (!part.isEmpty()) {
                quoted.add(Pattern.quote(part));
            }
        }
        if (quoted.isEmpty()) {
            return "";
        }
        return String.join("[\\s_\\-]+", quoted);
    }

    private record Candidate(int start, int end, String value, boolean temporal) {}

    private static Result matchTypedFallback(String sourceText, ExtractionTarget target) {
        var temporalCandidates = new ArrayList<Candidate>();
        Matcher temporalMatcher = ISO_TEMPORAL.matcher(sourceText);
        while (temporalMatcher.find()) {
            int s = temporalMatcher.start();
            int e = temporalMatcher.end();
            String val = sourceText.substring(s, e);
            if (!val.isBlank()) {
                temporalCandidates.add(new Candidate(s, e, val, true));
            }
        }

        var numericCandidates = new ArrayList<Candidate>();
        Matcher numericMatcher = NUMERIC_WITH_UNIT.matcher(sourceText);
        while (numericMatcher.find()) {
            int numStart = numericMatcher.start(1);
            int numEnd = numericMatcher.end(1);
            if (overlapsAny(numStart, numEnd, temporalCandidates)) {
                continue;
            }
            int spanEnd = numEnd;
            String unit = numericMatcher.group(2);
            if (unit != null && !unit.isBlank()
                && !NON_UNIT_WORDS.contains(unit.toLowerCase(Locale.ROOT))) {
                spanEnd = numericMatcher.end(2);
            }
            String val = sourceText.substring(numStart, spanEnd);
            if (!val.isBlank()) {
                numericCandidates.add(new Candidate(numStart, spanEnd, val, false));
            }
        }

        var hintTokens = new HashSet<String>();
        if (target.fieldName() != null) {
            hintTokens.addAll(TextProcessing.tokenize(target.fieldName()));
        }
        if (target.description() != null) {
            hintTokens.addAll(TextProcessing.tokenize(target.description()));
        }

        boolean wantsTemporal = containsAny(hintTokens, TEMPORAL_HINT_TOKENS);
        boolean wantsNumeric = containsAny(hintTokens, NUMERIC_HINT_TOKENS);

        List<Candidate> pool;
        if (wantsTemporal && !wantsNumeric && !temporalCandidates.isEmpty()) {
            pool = temporalCandidates;
        } else if (wantsNumeric && !wantsTemporal && !numericCandidates.isEmpty()) {
            pool = numericCandidates;
        } else if (!temporalCandidates.isEmpty() || !numericCandidates.isEmpty()) {
            pool = new ArrayList<>(temporalCandidates.size() + numericCandidates.size());
            pool.addAll(temporalCandidates);
            pool.addAll(numericCandidates);
        } else {
            return notFound();
        }

        Candidate best = pool.getFirst();
        double bestScore = scoreCandidate(sourceText, best, hintTokens, wantsTemporal, wantsNumeric);
        for (int i = 1; i < pool.size(); i++) {
            Candidate next = pool.get(i);
            double nextScore = scoreCandidate(sourceText, next, hintTokens, wantsTemporal, wantsNumeric);
            if (nextScore > bestScore) {
                best = next;
                bestScore = nextScore;
            }
        }
        return verified(sourceText, best.start(), best.end(), bestScore);
    }

    private static double scoreCandidate(
        String sourceText,
        Candidate candidate,
        Set<String> hintTokens,
        boolean wantsTemporal,
        boolean wantsNumeric
    ) {
        double score = 0.65;
        if ((candidate.temporal() && wantsTemporal) || (!candidate.temporal() && wantsNumeric)) {
            score += 0.1;
        }
        if (!hintTokens.isEmpty()) {
            int windowStart = Math.max(0, candidate.start() - 80);
            int windowEnd = Math.min(sourceText.length(), candidate.end() + 40);
            var localTokens = new HashSet<>(TextProcessing.tokenize(sourceText.substring(windowStart, windowEnd)));
            int overlap = 0;
            for (String token : hintTokens) {
                if (localTokens.contains(token)) {
                    overlap++;
                }
            }
            score += Math.min(0.15, 0.05 * overlap);
        }
        return score;
    }

    private static boolean overlapsAny(int start, int end, List<Candidate> spans) {
        for (Candidate span : spans) {
            if (start < span.end() && end > span.start()) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsAny(Set<String> tokens, Set<String> target) {
        for (String token : tokens) {
            if (target.contains(token)) {
                return true;
            }
        }
        return false;
    }

    private static Result trimmedResult(String sourceText, int rawStart, int rawEnd, double score) {
        int start = rawStart;
        int end = rawEnd;
        while (start < end && Character.isWhitespace(sourceText.charAt(start))) {
            start++;
        }
        while (end > start && Character.isWhitespace(sourceText.charAt(end - 1))) {
            end--;
        }
        if (start >= end) {
            return notFound();
        }
        return verified(sourceText, start, end, score);
    }

    private static Result verified(String sourceText, int start, int end, double score) {
        if (start < 0 || end > sourceText.length() || start >= end) {
            return notFound();
        }
        String value = sourceText.substring(start, end);
        if (value.isBlank()) {
            return notFound();
        }
        return new Result(value, start, end, score, true);
    }

    private static Result notFound() {
        return new Result("", -1, -1, 0.0, false);
    }
}
