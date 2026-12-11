package escoria.core.text;

import escoria.callable.semantic.E5Role;
import escoria.callable.text.EvidenceRequest;
import escoria.callable.text.EvidenceResult;
import escoria.callable.text.LineFormatRequest;
import escoria.callable.text.ReformulationResult;
import escoria.callable.text.SummaryRequest;
import escoria.callable.text.SummaryResult;
import escoria.callable.text.TextPart;
import escoria.callable.text.TextSpan;
import escoria.core.semantic.E5Encoder;

import java.io.IOException;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

public final class ExtractiveText {
    private static final Comparator<ScoredSpan> BY_SCORE = Comparator
            .comparingDouble(ScoredSpan::score).reversed().thenComparingInt(ScoredSpan::index);

    private ExtractiveText() {}

    public static EvidenceResult match(List<TextPart> sources, Pattern pattern, int group, int limit) {
        validateSources(sources);
        requirePositive(limit, "maximum matches");
        int groups = pattern.matcher("").groupCount();
        if (group < 0 || group > groups) throw new IllegalArgumentException("Invalid capture group " + group);
        var matches = new ArrayList<TextSpan>();
        for (var source : sources) {
            var part = new LinkedHashSet<TextSpan>();
            var matcher = pattern.matcher(source.text());
            while (matcher.find()) {
                int start = matcher.start(group);
                int end = matcher.end(group);
                if (start < 0 || start == end || splitsPair(source.text(), start) || splitsPair(source.text(), end)) continue;
                part.add(span(source, start, end));
                if (matches.size() + part.size() == limit) break;
            }
            part.stream().sorted(Comparator.comparingInt(TextSpan::start).thenComparingInt(TextSpan::end))
                    .forEach(matches::add);
            if (matches.size() == limit) break;
        }
        return new EvidenceResult(matches);
    }

    public static EvidenceResult literal(EvidenceRequest input) {
        validateText(input.criterion());
        if (input.criterion().isBlank()) throw new IllegalArgumentException("Expected a nonblank evidence criterion");
        return match(input.sources(), Pattern.compile(Pattern.quote(input.criterion()),
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE), 0, input.maxMatches());
    }

    public static EvidenceResult passages(EvidenceRequest input, E5Encoder encoder, double minimum) throws IOException {
        validateSources(input.sources());
        validateText(input.criterion());
        if (input.criterion().isBlank()) throw new IllegalArgumentException("Expected a nonblank evidence criterion");
        requirePositive(input.maxMatches(), "maximum matches");
        var spans = sentences(input.sources(), Locale.ROOT);
        if (spans.isEmpty()) return new EvidenceResult(List.of());
        var scores = e5Scores(spans, input.criterion(), encoder, minimum);
        return new EvidenceResult(scores.stream().sorted(BY_SCORE).limit(input.maxMatches())
                .mapToInt(ScoredSpan::index).sorted().mapToObj(spans::get).toList());
    }

    public static SummaryResult summarize(SummaryRequest input, Set<String> stopwords,
                                          E5Encoder encoder, double minimum) throws IOException {
        validateSources(input.sources());
        validateText(input.focus());
        requirePositive(input.maxChars(), "maximum characters");
        Locale language = language(input.languageTag());
        var spans = new ArrayList<TextSpan>();
        var tokens = new ArrayList<List<String>>();
        var seen = new HashSet<List<String>>();
        var seenWithoutWords = new HashSet<String>();
        for (var span : sentences(input.sources(), language)) {
            var words = words(span.text(), language, stopwords);
            if (words.isEmpty() ? seenWithoutWords.add(span.text()) : seen.add(words)) {
                spans.add(span);
                tokens.add(words);
            }
        }
        if (spans.isEmpty()) return new SummaryResult("", List.of());
        List<ScoredSpan> scores = encoder != null && !input.focus().isBlank()
                ? e5Scores(spans, input.focus(), encoder, minimum)
                : lexicalScores(tokens, input.focus(), language, stopwords);
        scores.sort(BY_SCORE);
        var selected = new boolean[spans.size()];
        int remaining = input.maxChars();
        boolean any = false;
        for (var score : scores) {
            int length = spans.get(score.index()).text().length();
            int separator = any ? 1 : 0;
            if (length <= remaining - separator) {
                selected[score.index()] = true;
                remaining -= length + separator;
                any = true;
            }
        }
        var excerpts = IntStream.range(0, spans.size()).filter(index -> selected[index]).mapToObj(spans::get).toList();
        return new SummaryResult(excerpts.stream().map(TextSpan::text).collect(Collectors.joining("\n")), excerpts);
    }

    private static List<ScoredSpan> e5Scores(List<TextSpan> spans, String criterion, E5Encoder encoder,
                                             double minimum) throws IOException {
        var query = encoder.encode(criterion, E5Role.QUERY);
        var scores = new ArrayList<ScoredSpan>();
        for (int index = 0; index < spans.size(); index++) {
            double score = E5Encoder.cosine(query, encoder.encode(spans.get(index).text(), E5Role.PASSAGE));
            if (score >= minimum) scores.add(new ScoredSpan(index, score));
        }
        return scores;
    }

    private static List<ScoredSpan> lexicalScores(List<List<String>> sentences, String focus,
                                                  Locale language, Set<String> stopwords) {
        var focusWords = Set.copyOf(words(focus, language, stopwords));
        if (focusWords.isEmpty()) focusWords = Set.copyOf(words(focus, language, Set.of()));
        var corpus = new HashMap<String, Long>();
        if (focusWords.isEmpty()) {
            sentences.forEach(tokens -> tokens.forEach(token -> corpus.merge(token, 1L, Long::sum)));
        }
        var scores = new ArrayList<ScoredSpan>(sentences.size());
        for (int index = 0; index < sentences.size(); index++) {
            var unique = Set.copyOf(sentences.get(index));
            if (focusWords.isEmpty()) {
                scores.add(new ScoredSpan(index, unique.stream().mapToLong(corpus::get).average().orElse(0)));
            } else {
                long matches = unique.stream().filter(focusWords::contains).count();
                if (matches > 0) scores.add(new ScoredSpan(index, (double) matches / focusWords.size()));
            }
        }
        return scores;
    }

    private static List<TextSpan> sentences(List<TextPart> sources, Locale language) {
        var iterator = BreakIterator.getSentenceInstance(language);
        var result = new ArrayList<TextSpan>();
        for (var source : sources) {
            String text = source.text();
            iterator.setText(text);
            for (int start = iterator.first(), end = iterator.next(); end != BreakIterator.DONE;
                 start = end, end = iterator.next()) {
                String sentence = text.substring(start, end);
                String stripped = sentence.stripLeading();
                if (!stripped.isEmpty()) {
                    int offset = start + sentence.length() - stripped.length();
                    result.add(span(source, offset, offset + stripped.stripTrailing().length()));
                }
            }
        }
        return result;
    }

    private static List<String> words(String text, Locale language, Set<String> stopwords) {
        var iterator = BreakIterator.getWordInstance(language);
        iterator.setText(text);
        var words = new ArrayList<String>();
        for (int start = iterator.first(), end = iterator.next(); end != BreakIterator.DONE;
             start = end, end = iterator.next()) {
            String word = text.substring(start, end).toLowerCase(Locale.ROOT);
            if (word.codePoints().anyMatch(Character::isLetterOrDigit) && !stopwords.contains(word)) words.add(word);
        }
        return words;
    }

    public static Locale language(String tag) {
        return new Locale.Builder().setLanguageTag(tag).build();
    }

    public static ReformulationResult format(LineFormatRequest input) {
        validateText(input.text());
        var lines = input.text().lines().map(String::strip).filter(line -> !line.isBlank()).toList();
        String formatted = switch (input.form()) {
            case BULLETS -> lines.stream().map(line -> "- " + line).collect(Collectors.joining("\n"));
            case NUMBERED -> IntStream.range(0, lines.size()).mapToObj(index -> (index + 1) + ". " + lines.get(index))
                    .collect(Collectors.joining("\n"));
            case PARAGRAPH -> String.join(" ", lines);
        };
        return new ReformulationResult(formatted);
    }

    public static void validateText(String text) {
        if (text.codePoints().anyMatch(point -> point >= Character.MIN_SURROGATE && point <= Character.MAX_SURROGATE)) {
            throw new IllegalArgumentException("Expected well-formed Unicode text");
        }
    }

    private static void validateSources(List<TextPart> sources) {
        var ids = new HashSet<String>();
        for (var source : sources) {
            validateText(source.sourceId());
            validateText(source.text());
            if (source.sourceId().isEmpty() || !ids.add(source.sourceId())) {
                throw new IllegalArgumentException("Expected distinct nonempty source IDs");
            }
        }
    }

    private static boolean splitsPair(String text, int index) {
        return index > 0 && index < text.length() && Character.isSurrogatePair(text.charAt(index - 1), text.charAt(index));
    }

    private static TextSpan span(TextPart source, int start, int end) {
        return new TextSpan(source.sourceId(), start, end, source.text().substring(start, end));
    }

    private static void requirePositive(int value, String field) {
        if (value <= 0) throw new IllegalArgumentException("Expected positive " + field);
    }

    private record ScoredSpan(int index, double score) {}
}
