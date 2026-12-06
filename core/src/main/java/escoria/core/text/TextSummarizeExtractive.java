package escoria.core.text;

import com.fasterxml.jackson.databind.JsonNode;
import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.text.SummaryRequest;
import escoria.callable.text.SummaryResult;
import escoria.callable.text.SummarizeText;
import escoria.callable.text.TextPart;
import escoria.callable.text.TextSpan;
import escoria.core.PlanDSettings;
import escoria.core.Settings;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IllformedLocaleException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Extractive summarization via locale-aware BreakIterator segmentation and lexical ranking. */
final class TextSummarizeExtractive extends Operation<SummaryRequest, SummaryResult> implements SummarizeText {
    private final Settings settings;

    TextSummarizeExtractive(RuntimeBindings bindings, Settings settings) {
        super(bindings);
        this.settings = settings;
    }

    @Override
    protected SummaryResult execute(SummaryRequest input) {
        TextValidation.requireInput(input, "request");
        TextValidation.validateSources(input.sources());
        TextValidation.requireWellFormedUnicode(input.focus(), "focus");
        Locale locale = TextValidation.requireLanguageLocale(input.languageTag());
        int maxChars = TextValidation.requirePositive(input.maxChars(), "maxChars");

        Set<String> stopwords = loadStopwords(locale, input.languageTag());
        List<Candidate> candidates = extractDistinctCandidates(input.sources(), locale, stopwords);
        if (candidates.isEmpty()) {
            return new SummaryResult("", List.of());
        }

        List<ScoredCandidate> eligible = scoreCandidates(candidates, input.focus(), locale, stopwords);
        if (eligible.isEmpty()) {
            return new SummaryResult("", List.of());
        }

        eligible.sort(Comparator
                .comparingDouble(ScoredCandidate::score).reversed()
                .thenComparingInt(c -> c.candidate().partIndex())
                .thenComparingInt(c -> c.candidate().start())
                .thenComparingInt(c -> c.candidate().end()));

        long usedChars = 0;
        List<Candidate> selected = new ArrayList<>();
        for (ScoredCandidate scored : eligible) {
            Candidate candidate = scored.candidate();
            int separator = selected.isEmpty() ? 0 : 1;
            long needed = (long) separator + candidate.text().length();
            if (usedChars + needed <= maxChars) {
                selected.add(candidate);
                usedChars += needed;
            }
        }
        if (selected.isEmpty()) {
            return new SummaryResult("", List.of());
        }

        selected.sort(Comparator
                .comparingInt(Candidate::partIndex)
                .thenComparingInt(Candidate::start)
                .thenComparingInt(Candidate::end));

        StringBuilder joined = new StringBuilder();
        List<TextSpan> excerpts = new ArrayList<>(selected.size());
        for (int i = 0; i < selected.size(); i++) {
            Candidate c = selected.get(i);
            if (i > 0) {
                joined.append('\n');
            }
            joined.append(c.text());
            excerpts.add(new TextSpan(c.sourceId(), c.start(), c.end(), c.text()));
        }
        return new SummaryResult(joined.toString(), List.copyOf(excerpts));
    }

    private Set<String> loadStopwords(Locale requestLocale, String rawTag) {
        JsonNode effective = settings.effective(PlanDSettings.SUMMARIZE_STOPWORDS);
        if (effective == null || effective.isNull() || !effective.isObject()) {
            throw new IllegalStateException(
                    "Settings for '" + PlanDSettings.SUMMARIZE_STOPWORDS + "' are invalid");
        }
        JsonNode filesByLanguage = effective.get("filesByLanguage");
        if (filesByLanguage == null || !filesByLanguage.isObject()) {
            throw new IllegalStateException(
                    "Settings for '" + PlanDSettings.SUMMARIZE_STOPWORDS + "' missing 'filesByLanguage'");
        }

        String exactPath = null;
        String baseLanguagePath = null;
        String requestCanonical = requestLocale.toLanguageTag();
        String requestLang = requestLocale.getLanguage();

        var entries = filesByLanguage.properties();
        for (var entry : entries) {
            String key = entry.getKey();
            JsonNode val = entry.getValue();
            if (!val.isTextual() || val.textValue().isBlank()) {
                throw new IllegalStateException("Invalid stopword path for language '" + key + "'");
            }
            Locale keyLocale;
            try {
                keyLocale = new Locale.Builder().setLanguageTag(key).build();
            } catch (IllformedLocaleException e) {
                throw new IllegalStateException("Invalid stopword language tag '" + key + "'", e);
            }
            if (keyLocale.toLanguageTag().equalsIgnoreCase(requestCanonical)) {
                exactPath = val.textValue();
                break;
            }
            if (baseLanguagePath == null
                    && keyLocale.getLanguage().equalsIgnoreCase(requestLang)
                    && keyLocale.getCountry().isEmpty()
                    && keyLocale.getScript().isEmpty()
                    && keyLocale.getVariant().isEmpty()) {
                baseLanguagePath = val.textValue();
            }
        }

        String chosenPath = exactPath != null ? exactPath : baseLanguagePath;
        if (chosenPath == null) {
            return Set.of();
        }
        try {
            List<String> lines = Files.readAllLines(Path.of(chosenPath), StandardCharsets.UTF_8);
            Set<String> stopwords = new HashSet<>();
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                if (i == 0 && !line.isEmpty() && line.charAt(0) == '\uFEFF') {
                    line = line.substring(1);
                }
                String stripped = line.strip();
                if (stripped.isEmpty() || stripped.startsWith("#")) {
                    continue;
                }
                stopwords.add(stripped.toLowerCase(Locale.ROOT));
            }
            return stopwords;
        } catch (IOException | InvalidPathException e) {
            throw new IllegalStateException(
                    "Failed to read stopword file for '" + rawTag + "': " + chosenPath, e);
        }
    }

    private static List<Candidate> extractDistinctCandidates(
            List<TextPart> sources, Locale locale, Set<String> stopwords) {
        List<Candidate> candidates = new ArrayList<>();
        Set<DedupKey> seen = new HashSet<>();
        BreakIterator sentenceIter = BreakIterator.getSentenceInstance(locale);
        BreakIterator wordIter = BreakIterator.getWordInstance(locale);

        for (int partIndex = 0; partIndex < sources.size(); partIndex++) {
            TextPart part = sources.get(partIndex);
            String text = part.text();
            if (text.isBlank()) {
                continue;
            }
            sentenceIter.setText(text);
            int start = sentenceIter.first();
            for (int end = sentenceIter.next(); end != BreakIterator.DONE; start = end, end = sentenceIter.next()) {
                int[] trimmed = TextValidation.trimWhitespaceBounds(text, start, end);
                int s = trimmed[0];
                int e = trimmed[1];
                if (s >= e) {
                    continue;
                }
                if (!TextValidation.isSurrogateBoundary(text, s)
                        || !TextValidation.isSurrogateBoundary(text, e)) {
                    continue;
                }
                String sentenceText = text.substring(s, e);
                Tokenized tokenized = tokenize(sentenceText, wordIter, stopwords);
                DedupKey key = new DedupKey(
                        tokenized.filteredTokens(),
                        tokenized.filteredTokens().isEmpty() ? sentenceText : null);
                if (seen.add(key)) {
                    candidates.add(new Candidate(
                            partIndex,
                            part.sourceId(),
                            s,
                            e,
                            sentenceText,
                            tokenized.filteredTokens(),
                            Set.copyOf(tokenized.filteredTokens()),
                            Set.copyOf(tokenized.unfilteredTokens())));
                }
            }
        }
        return candidates;
    }

    private static List<ScoredCandidate> scoreCandidates(
            List<Candidate> candidates, String focus, Locale locale, Set<String> stopwords) {
        if (!focus.isBlank()) {
            BreakIterator wordIter = BreakIterator.getWordInstance(locale);
            Tokenized focusTokens = tokenize(focus, wordIter, stopwords);
            Set<String> filteredFocus = new LinkedHashSet<>(focusTokens.filteredTokens());
            if (!filteredFocus.isEmpty()) {
                return scoreFocused(candidates, filteredFocus, true);
            }
            Set<String> unfilteredFocus = new LinkedHashSet<>(focusTokens.unfilteredTokens());
            if (!unfilteredFocus.isEmpty()) {
                return scoreFocused(candidates, unfilteredFocus, false);
            }
        }
        return scoreGeneral(candidates);
    }

    private static List<ScoredCandidate> scoreFocused(
            List<Candidate> candidates, Set<String> focusTokens, boolean useFiltered) {
        List<ScoredCandidate> eligible = new ArrayList<>();
        int denom = focusTokens.size();
        for (Candidate candidate : candidates) {
            Set<String> candidateTokens = useFiltered
                    ? candidate.filteredDistinct()
                    : candidate.unfilteredDistinct();
            int hits = 0;
            for (String token : focusTokens) {
                if (candidateTokens.contains(token)) {
                    hits++;
                }
            }
            if (hits > 0) {
                eligible.add(new ScoredCandidate(candidate, (double) hits / denom));
            }
        }
        return eligible;
    }

    private static List<ScoredCandidate> scoreGeneral(List<Candidate> candidates) {
        Map<String, Integer> corpusCounts = new HashMap<>();
        for (Candidate candidate : candidates) {
            for (String token : candidate.filteredTokens()) {
                corpusCounts.merge(token, 1, Integer::sum);
            }
        }
        List<ScoredCandidate> scored = new ArrayList<>(candidates.size());
        for (Candidate candidate : candidates) {
            Set<String> distinct = candidate.filteredDistinct();
            double score;
            if (distinct.isEmpty()) {
                score = 0.0;
            } else {
                long sum = 0;
                for (String token : distinct) {
                    sum += corpusCounts.getOrDefault(token, 0);
                }
                score = (double) sum / distinct.size();
            }
            scored.add(new ScoredCandidate(candidate, score));
        }
        return scored;
    }

    private static Tokenized tokenize(String text, BreakIterator wordIter, Set<String> stopwords) {
        wordIter.setText(text);
        List<String> unfiltered = new ArrayList<>();
        List<String> filtered = new ArrayList<>();
        int start = wordIter.first();
        for (int end = wordIter.next(); end != BreakIterator.DONE; start = end, end = wordIter.next()) {
            String token = text.substring(start, end);
            if (token.codePoints().anyMatch(Character::isLetterOrDigit)) {
                String lower = token.toLowerCase(Locale.ROOT);
                unfiltered.add(lower);
                if (!stopwords.contains(lower)) {
                    filtered.add(lower);
                }
            }
        }
        return new Tokenized(List.copyOf(unfiltered), List.copyOf(filtered));
    }

    private record Tokenized(List<String> unfilteredTokens, List<String> filteredTokens) {}

    private record DedupKey(List<String> tokens, String exactIfEmpty) {}

    private record Candidate(
            int partIndex,
            String sourceId,
            int start,
            int end,
            String text,
            List<String> filteredTokens,
            Set<String> filteredDistinct,
            Set<String> unfilteredDistinct) {}

    private record ScoredCandidate(Candidate candidate, double score) {}
}
