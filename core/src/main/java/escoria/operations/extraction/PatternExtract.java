package escoria.operations.extraction;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.families.Extract;
import escoria.toolkit.TextProcessing;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic, language-agnostic structured extraction over text.
 *
 * <p>Applies three explicit structural stages in priority order (never English-question parsing
 * or hardcoded language keyword dictionaries):
 * <ol>
 *   <li>Explicit {@code patternHint} regular expression (capturing group 1, or full match).</li>
 *   <li>Labeled {@code fieldName: value} / {@code fieldName = value} extraction (camelCase and
 *       separator tolerant).</li>
 *   <li>Structural typed fallback: ISO-8601 dates/timestamps and numeric quantities (with compact,
 *       unambiguous unit suffixes), ranked by local token overlap with {@code fieldName} and
 *       {@code description}.</li>
 * </ol>
 */
@Describe(title = "Pattern Extract", category = "Search, Extract & Verify", value = "Finds a labeled field value (like 'Total: 42 kg') or a regex match inside text.")
public class PatternExtract extends Operation<Extract.Input, Extract.Result> implements Extract {

    private static final Pattern ISO_TEMPORAL = Pattern.compile(
        "\\b\\d{4}-(?:0[1-9]|1[0-2])-(?:0[1-9]|[12]\\d|3[01])"
            + "(?:[T ](?:[01]\\d|2[0-3]):[0-5]\\d(?::[0-5]\\d(?:\\.\\d+)?)?(?:Z|[+-](?:[01]\\d|2[0-3]):?[0-5]\\d)?)?\\b"
    );

    /**
     * Matches numeric literals plus an optional unit suffix:
     * <ul>
     *   <li>Group 1: numeric literal.</li>
     *   <li>Group 2: unambiguous symbol units ({@code %}, {@code °C}, {@code °F}).</li>
     *   <li>Group 3: directly attached alphanumeric suffixes ({@code 25ms}, {@code 10kg}).</li>
     *   <li>Group 4: space-separated alphanumeric token attached only when explicitly referenced
     *       in the caller's target tokens (language-agnostic, no hardcoded stopword list).</li>
     * </ul>
     */
    private static final Pattern NUMERIC_WITH_UNIT = Pattern.compile(
        "(?<![\\p{L}\\p{N}._-])"
            + "([+-]?(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d+)?)"
            + "(?:[ \\t]*(%|°[CF]?)|([A-Za-zµμ]+(?:/[A-Za-z]+)?)|[ \\t]+([A-Za-zµμ]+(?:/[A-Za-z]+)?))?"
            + "(?![\\p{L}\\p{N}_])"
    );

    private static final Pattern CAMEL_OR_SEPARATOR = Pattern.compile("(?<=[a-z0-9])(?=[A-Z])|[_\\-\\s]+");

    public PatternExtract(Core core) {
        super(core);
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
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
        // Stop at another labeled field delimiter (;/|), sentence-ending period, line break, or end of text.
        Pattern labeled = Pattern.compile(
            "(?<![\\p{L}\\p{N}_])" + fieldPattern
                + "[ \\t]*[:=][ \\t]*(.+?)(?=\\s*(?:[;|]\\s*[\\p{L}\\p{N}_\\- ]{1,40}\\s*[:=]|\\.(?:\\s|$)|\\r?\\n|$))",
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
        // Allow zero or more separators so camelCase ("maxLoad") matches both "maxLoad:" and "max load:".
        return String.join("[\\s_\\-]*", quoted);
    }

    private record Candidate(int start, int end) {}

    private static Result matchTypedFallback(String sourceText, ExtractionTarget target) {
        var temporalCandidates = new ArrayList<Candidate>();
        Matcher temporalMatcher = ISO_TEMPORAL.matcher(sourceText);
        while (temporalMatcher.find()) {
            int s = temporalMatcher.start();
            int e = temporalMatcher.end();
            if (!sourceText.substring(s, e).isBlank()) {
                temporalCandidates.add(new Candidate(s, e));
            }
        }

        var hintTokens = new HashSet<String>();
        if (target.fieldName() != null) {
            hintTokens.addAll(TextProcessing.tokenize(target.fieldName()));
        }
        if (target.description() != null) {
            hintTokens.addAll(TextProcessing.tokenize(target.description()));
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
            if (numericMatcher.start(2) >= 0) {
                spanEnd = numericMatcher.end(2);
            } else if (numericMatcher.start(3) >= 0) {
                spanEnd = numericMatcher.end(3);
            } else if (numericMatcher.start(4) >= 0
                && hintTokens.contains(TextProcessing.normalize(numericMatcher.group(4)))) {
                spanEnd = numericMatcher.end(4);
            }
            if (!sourceText.substring(numStart, spanEnd).isBlank()) {
                numericCandidates.add(new Candidate(numStart, spanEnd));
            }
        }

        var pool = new ArrayList<Candidate>(temporalCandidates.size() + numericCandidates.size());
        pool.addAll(temporalCandidates);
        pool.addAll(numericCandidates);
        if (pool.isEmpty()) {
            return notFound();
        }

        Candidate best = pool.getFirst();
        double bestScore = scoreCandidate(sourceText, best, hintTokens);
        for (int i = 1; i < pool.size(); i++) {
            Candidate next = pool.get(i);
            double nextScore = scoreCandidate(sourceText, next, hintTokens);
            if (nextScore > bestScore) {
                best = next;
                bestScore = nextScore;
            }
        }
        return verified(sourceText, best.start(), best.end(), bestScore);
    }

    private static double scoreCandidate(String sourceText, Candidate candidate, Set<String> hintTokens) {
        double score = 0.65;
        if (!hintTokens.isEmpty()) {
            // Rank structural candidates purely by local token overlap near the span (language-agnostic).
            int windowStart = Math.max(0, candidate.start() - 80);
            int windowEnd = Math.min(sourceText.length(), candidate.end() + 40);
            var localTokens = new HashSet<>(TextProcessing.tokenize(sourceText.substring(windowStart, windowEnd)));
            int overlap = 0;
            for (String token : hintTokens) {
                if (localTokens.contains(token)) {
                    overlap++;
                }
            }
            score += Math.min(0.25, 0.05 * overlap);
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
