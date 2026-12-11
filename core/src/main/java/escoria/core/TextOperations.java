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
import escoria.callable.text.WordingEditsRequest;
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
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    private TextOperations() {}

    static void register(Operations operations, RuntimeBindings bindings, Settings settings) {
        settings.register(STOPWORDS, "summary-stopwords.json",
                JSON.objectNode().set("filesByLanguage", JSON.objectNode()), false, TextOperations::assessStopwords);
        operations.register(bindings, "text.extract.regex", "Extract using a regular expression",
                "Return source spans matching a Java regex and capture group.",
                PatternExtractionRequest.class, EvidenceResult.class,
                input -> ExtractiveText.match(input.sources(), Pattern.compile(input.regex()),
                        input.captureGroup(), input.maxMatches()));
        operations.register(new Operations.Entry<>("text.extract.literal", "Extract literal evidence",
                "Find a literal phrase in the supplied text, ignoring Unicode letter case.",
                EvidenceRequest.class, EvidenceResult.class, new Evidence(bindings)));
        operations.register(new Operations.Entry<>("text.summarize.extractive", "Summarize by selecting sentences",
                "Select complete source sentences by lexical focus or overall word frequencies.",
                SummaryRequest.class, SummaryResult.class, new Summary(bindings, settings)));
        operations.register(bindings, "text.reformulate.lines", "Format lines",
                "Present nonblank lines as bullets, a numbered list, or a paragraph.",
                LineFormatRequest.class, ReformulationResult.class, ExtractiveText::format);
        operations.register(bindings, "text.reformulate.edits", "Apply wording edits",
                "Replace supplied source ranges and preserve the original text between edits.",
                WordingEditsRequest.class, ReformulationResult.class, ExtractiveText::reformulate);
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
        Evidence(RuntimeBindings bindings) {
            super(bindings);
        }

        @Override
        protected EvidenceResult execute(EvidenceRequest input) {
            return ExtractiveText.literal(input);
        }
    }

    private static final class Summary extends Operation<SummaryRequest, SummaryResult> implements SummarizeText {
        private final Settings settings;

        Summary(RuntimeBindings bindings, Settings settings) {
            super(bindings);
            this.settings = settings;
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
            return ExtractiveText.summarize(input, stopwords);
        }
    }
}
