package escoria.core.text;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.semantic.EncodeTextRequest;
import escoria.callable.semantic.E5Role;
import escoria.callable.text.*;
import escoria.core.Settings;
import escoria.core.semantic.E5Encoder;
import escoria.core.semantic.SemanticOperations;

import java.io.IOException;
import java.nio.file.Files;
import java.text.BreakIterator;
import java.util.*;

import static escoria.core.text.TextOperations.*;

public final class ExtractiveSummary extends Operation<SummaryRequest, SummaryResult> implements SummarizeText {
    private static final String LEXICAL = "text.summarize.extractive";
    private static final String SEMANTIC = "text.summarize.e5";
    private final Settings settings;
    private final E5Encoder encoder;
    private final double minimum;

    public static void registerSettings(Settings settings) {
        var json = JsonNodeFactory.instance;
        var empty = json.objectNode();
        settings.register(LEXICAL, LEXICAL + ".json", empty, false, saved -> {
            boolean valid = saved.isObject() && saved.properties().stream().allMatch(entry -> file(entry.getValue()) != null);
            return new Settings.Assessment(valid ? saved : json.nullNode(),
                    valid ? List.of() : List.of("Expected language tags mapped to absolute stopword paths"));
        });
        settings.register(SEMANTIC, SEMANTIC + ".json", json.objectNode().put("minimum", 0.75), true, saved -> {
            var value = saved.path("minimum");
            boolean valid = value.isNumber() && value.doubleValue() >= -1 && value.doubleValue() <= 1;
            return new Settings.Assessment(valid ? saved : json.nullNode(),
                    valid ? List.of() : List.of("Expected a cosine minimum in [-1, 1]"));
        });
    }

    public ExtractiveSummary(RuntimeBindings bindings, Settings settings, E5Encoder encoder) {
        super(bindings);
        this.settings = settings;
        this.encoder = encoder;
        minimum = settings.effective(SEMANTIC).path("minimum").asDouble(Double.NaN);
    }

    public String unavailableReason() {
        if (encoder == null) return settings.effective(LEXICAL).isObject() ? null : "Invalid stopword settings";
        return Double.isFinite(minimum) ? encoder.unavailableReason() : "Invalid semantic summary minimum";
    }

    private record Candidate(TextSpan span, List<String> words) {}
    private record Ranked(int index, double score) {}

    @Override protected SummaryResult execute(SummaryRequest input) throws Exception {
        validateSources(input.sources(), input.maxChars());
        validateText(input.focus());
        Locale locale = locale(input.languageTag());
        Set<String> stop = stopWords(locale);
        var candidates = new ArrayList<Candidate>();
        var seen = new HashSet<Object>();
        for (var part : input.sources()) {
            for (var sentence : sentences(part, locale)) {
                var words = words(sentence.text(), locale).stream().filter(word -> !stop.contains(word)).toList();
                if (seen.add(words.isEmpty() ? sentence.text() : words)) candidates.add(new Candidate(sentence, words));
            }
        }
        if (candidates.isEmpty()) return new SummaryResult("", List.of());
        var ranked = new ArrayList<Ranked>();
        if (encoder != null && !input.focus().isBlank()) {
            var query = encoder.encode(new EncodeTextRequest(input.focus(), E5Role.QUERY)).values();
            for (int i = 0; i < candidates.size(); i++) {
                var passage = encoder.encode(new EncodeTextRequest(candidates.get(i).span().text(), E5Role.PASSAGE)).values();
                double score = SemanticOperations.cosine(query, passage);
                if (score >= minimum) ranked.add(new Ranked(i, score));
            }
        } else {
            var allFocus = words(input.focus(), locale);
            var focus = new HashSet<>(allFocus);
            focus.removeAll(stop);
            if (focus.isEmpty()) focus.addAll(allFocus);
            var corpus = new HashMap<String, Long>();
            if (focus.isEmpty()) {
                for (var candidate : candidates) {
                    for (String word : candidate.words()) corpus.merge(word, 1L, Math::addExact);
                }
            }
            for (int i = 0; i < candidates.size(); i++) {
                var distinct = new HashSet<>(candidates.get(i).words());
                if (focus.isEmpty()) {
                    double score = distinct.stream().mapToLong(corpus::get).average().orElse(0);
                    ranked.add(new Ranked(i, score));
                } else {
                    double score = distinct.stream().filter(focus::contains).count() / (double) focus.size();
                    if (score > 0) ranked.add(new Ranked(i, score));
                }
            }
        }
        ranked.sort(Comparator.comparingDouble(Ranked::score).reversed().thenComparingInt(Ranked::index));
        var selected = new TreeSet<Integer>();
        long length = 0;
        for (var rank : ranked) {
            long cost = candidates.get(rank.index()).span().text().length() + (selected.isEmpty() ? 0L : 1L);
            if (length + cost <= input.maxChars()) {
                selected.add(rank.index());
                length += cost;
            }
        }
        var excerpts = selected.stream().map(index -> candidates.get(index).span()).toList();
        return new SummaryResult(String.join("\n", excerpts.stream().map(TextSpan::text).toList()), excerpts);
    }

    private Set<String> stopWords(Locale locale) throws IOException {
        var config = settings.effective(LEXICAL);
        if (!config.isObject()) throw new IOException("Invalid stopword settings");
        var path = file(config.path(locale.toLanguageTag()));
        if (path == null) return Set.of();
        var result = new HashSet<String>();
        for (String line : Files.readAllLines(path)) {
            var words = words(line.strip(), locale);
            if (line.isBlank()) continue;
            if (words.size() != 1 || !words.getFirst().equals(line.strip().toLowerCase(Locale.ROOT))) {
                throw new IOException("Expected one stopword per nonblank line in " + path);
            }
            result.add(words.getFirst());
        }
        return result;
    }

    private static List<String> words(String text, Locale locale) {
        var iterator = BreakIterator.getWordInstance(locale);
        iterator.setText(text);
        var words = new ArrayList<String>();
        for (int start = iterator.first(), end = iterator.next(); end != BreakIterator.DONE;
             start = end, end = iterator.next()) {
            String token = text.substring(start, end);
            if (token.codePoints().anyMatch(Character::isLetterOrDigit)) words.add(token.toLowerCase(Locale.ROOT));
        }
        return words;
    }
}
