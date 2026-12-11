package escoria.core;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.text.EvidenceRequest;
import escoria.callable.text.EvidenceResult;
import escoria.callable.text.ExtractEvidence;
import escoria.callable.text.LineFormatRequest;
import escoria.callable.text.PatternExtractionRequest;
import escoria.callable.text.ReformulationResult;
import escoria.callable.text.SummarizeText;
import escoria.callable.text.SummaryRequest;
import escoria.callable.text.SummaryResult;
import escoria.core.semantic.E5Encoder;
import escoria.core.text.ExtractiveText;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

final class TextOperations {
    private static final String STOPWORDS = "summarize.stopwords";
    private static final String PASSAGES = "text.extract.e5-passages";
    private static final String FOCUSED = "text.summarize.e5-focused";
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    private TextOperations() {}

    static void register(Operations operations, RuntimeBindings bindings, Settings settings,
                         E5Operations.Registration e5) {
        settings.register(STOPWORDS, "summary-stopwords.json",
                JSON.objectNode().set("filesByLanguage", JSON.objectNode()), false, TextOperations::assessStopwords);
        operations.register(bindings, "text.extract.regex", "Extract using a regular expression",
                "Return source spans matching a Java regex and capture group.",
                PatternExtractionRequest.class, EvidenceResult.class,
                input -> ExtractiveText.match(input.sources(), Pattern.compile(input.regex()),
                        input.captureGroup(), input.maxMatches()));
        operations.register(new Operations.Entry<>("text.extract.literal", "Extract literal evidence",
                "Find a literal phrase in the supplied text, ignoring Unicode letter case.",
                EvidenceRequest.class, EvidenceResult.class, new Evidence(bindings, ExtractiveText::literal)));
        operations.register(new Operations.Entry<>("text.summarize.extractive", "Summarize by selecting sentences",
                "Select complete source sentences by lexical focus or overall word frequencies.",
                SummaryRequest.class, SummaryResult.class, new Summary(bindings, settings, null, 0)));
        operations.register(bindings, "text.reformulate.lines", "Format lines",
                "Present nonblank lines as bullets, a numbered list, or a paragraph.",
                LineFormatRequest.class, ReformulationResult.class, ExtractiveText::format);
        RuleReformulation.register(operations, bindings, settings);
        LocalTextReformulation.register(operations, bindings, settings);

        Double passagesMinimum = minimum(settings, PASSAGES, "e5-passages.json");
        Double focusedMinimum = minimum(settings, FOCUSED, "e5-focused-summary.json");
        operations.register(new Operations.Entry<>(PASSAGES, "Extract relevant source passages",
                "Select exact original sentence spans using E5 query/passage relevance and a configured minimum.",
                EvidenceRequest.class, EvidenceResult.class, new Evidence(bindings,
                        input -> ExtractiveText.passages(input, e5.encoder(), passagesMinimum)),
                availability(e5, PASSAGES, passagesMinimum)));
        operations.register(new Operations.Entry<>(FOCUSED, "Summarize using semantic focus",
                "Select source sentences with E5 focus relevance, or corpus frequency for an empty focus.",
                SummaryRequest.class, SummaryResult.class,
                new Summary(bindings, settings, e5.encoder(), focusedMinimum == null ? 0 : focusedMinimum),
                availability(e5, FOCUSED, focusedMinimum)));
    }

    private static Double minimum(Settings settings, String group, String file) {
        settings.register(group, file, JSON.objectNode(), true, saved -> {
            var effective = JSON.objectNode();
            var value = saved.path("minimum");
            if (value.isNumber() && Double.isFinite(value.doubleValue())
                    && value.doubleValue() >= -1 && value.doubleValue() <= 1) {
                effective.set("minimum", value);
                return new Settings.Assessment(effective, java.util.List.of());
            }
            return new Settings.Assessment(effective, java.util.List.of("Supply a relevance minimum between -1 and 1"));
        });
        var value = settings.effective(group).path("minimum");
        return value.isNumber() ? value.doubleValue() : null;
    }

    private static String availability(E5Operations.Registration e5, String group, Double minimum) {
        return e5.unavailableReason() != null ? e5.unavailableReason()
                : minimum == null ? "Configure a relevance minimum in " + group : null;
    }

    private static Settings.Assessment assessStopwords(JsonNode saved) {
        var effective = JSON.objectNode();
        var paths = effective.putObject("filesByLanguage");
        var problems = new ArrayList<String>();
        var declarations = saved.path("filesByLanguage");
        if (!declarations.isObject()) {
            problems.add("Provide a filesByLanguage object of language tags and UTF-8 stopword paths");
        } else {
            for (var entry : declarations.properties()) {
                try {
                    String tag = ExtractiveText.language(entry.getKey()).toLanguageTag();
                    if (!entry.getValue().isTextual() || !Path.of(entry.getValue().textValue()).isAbsolute()) {
                        problems.add("Expected an absolute stopword path for " + tag);
                    } else {
                        paths.set(tag, entry.getValue());
                    }
                } catch (InvalidPathException | java.util.IllformedLocaleException invalid) {
                    problems.add("Invalid stopword entry " + entry.getKey() + ": " + invalid.getMessage());
                }
            }
        }
        return new Settings.Assessment(effective, problems);
    }

    private static final class Evidence extends Operation<EvidenceRequest, EvidenceResult> implements ExtractEvidence {
        private final Operations.Body<EvidenceRequest, EvidenceResult> work;

        Evidence(RuntimeBindings bindings, Operations.Body<EvidenceRequest, EvidenceResult> work) {
            super(bindings);
            this.work = work;
        }

        @Override
        protected EvidenceResult execute(EvidenceRequest input) throws Exception {
            return work.execute(input);
        }
    }

    private static final class Summary extends Operation<SummaryRequest, SummaryResult> implements SummarizeText {
        private final Settings settings;
        private final E5Encoder encoder;
        private final double minimum;

        Summary(RuntimeBindings bindings, Settings settings, E5Encoder encoder, double minimum) {
            super(bindings);
            this.settings = settings;
            this.encoder = encoder;
            this.minimum = minimum;
        }

        @Override
        protected SummaryResult execute(SummaryRequest input) throws IOException {
            String tag = ExtractiveText.language(input.languageTag()).toLanguageTag();
            var path = settings.effective(STOPWORDS).path("filesByLanguage").path(tag);
            Set<String> stopwords = Set.of();
            if (path.isTextual()) {
                try (var lines = Files.lines(Path.of(path.textValue()))) {
                    stopwords = lines.map(String::strip).filter(word -> !word.isEmpty())
                            .map(word -> word.toLowerCase(Locale.ROOT)).collect(Collectors.toUnmodifiableSet());
                }
            }
            return ExtractiveText.summarize(input, stopwords, encoder, minimum);
        }
    }
}
