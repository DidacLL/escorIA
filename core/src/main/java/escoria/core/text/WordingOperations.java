package escoria.core.text;

import com.fasterxml.jackson.databind.JsonNode;
import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.text.ReformulateText;
import escoria.callable.text.ReformulationRequest;
import escoria.callable.text.ReformulationResult;
import escoria.callable.text.WordingEdit;
import escoria.callable.text.WordingEditsRequest;
import escoria.core.Settings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

import static escoria.core.text.TextOperations.JSON;
import static escoria.core.text.TextOperations.boundary;
import static escoria.core.text.TextOperations.locale;
import static escoria.core.text.TextOperations.nonblank;
import static escoria.core.text.TextOperations.validateText;

public final class WordingOperations {
    public static final String EDITS = "text.reformulate.edits";
    public static final String RULES = "text.reformulate.rules";

    private WordingOperations() {}

    public static final class ApplyEdits extends Operation<WordingEditsRequest, ReformulationResult> {
        public ApplyEdits(RuntimeBindings bindings) {
            super(bindings);
        }

        @Override
        protected ReformulationResult execute(WordingEditsRequest input) {
            String text = input.text();
            validateText(text);
            var ordered = input.edits().stream().sorted(Comparator.comparingInt(WordingEdit::startInclusive)).toList();
            var output = new StringBuilder();
            int copied = 0;
            int previousStart = -1;
            for (var edit : ordered) {
                int start = edit.startInclusive();
                int end = edit.endExclusive();
                if (start < copied || start == previousStart || end > text.length()
                        || !boundary(text, start) || !boundary(text, end)) {
                    throw new IllegalArgumentException("Overlapping, repeated or invalid wording edit range: " + start + ".." + end);
                }
                validateText(edit.replacement());
                output.append(text, copied, start).append(edit.replacement());
                previousStart = start;
                copied = end;
            }
            return new ReformulationResult(output.append(text, copied, text.length()).toString());
        }
    }

    private record Rule(Pattern pattern, String replacement) {}

    /** Chooses original ranges and their replacements using a named, retained wording policy. */
    public static final class ByRules extends Operation<ReformulationRequest, ReformulationResult>
            implements ReformulateText {
        private final Settings settings;

        public ByRules(RuntimeBindings bindings, Settings settings) {
            super(bindings);
            this.settings = settings;
            settings.registerFile(RULES);
        }

        public String unavailableReason() {
            return settings.configuredFile(RULES) == null ? "Configure a wording rules file" : null;
        }

        @Override
        protected ReformulationResult execute(ReformulationRequest input) throws Exception {
            validateText(input.text());
            nonblank(input.purpose());
            locale(input.languageTag());
            if (input.maxChars() <= 0) throw new IllegalArgumentException("Expected a positive character bound");
            if (input.text().isBlank()) return new ReformulationResult("");

            Path path = settings.configuredFile(RULES);
            if (path == null) throw new IOException("No wording rules configured");
            var rules = selectedRules(path, input.purpose());
            var edits = new ArrayList<WordingEdit>();
            long chars = input.text().length();
            for (var rule : rules) {
                var matcher = rule.pattern().matcher(input.text());
                var buffer = new StringBuilder();
                int previousEnd = 0;
                while (matcher.find()) {
                    int start = matcher.start();
                    int end = matcher.end();
                    if (start == end) throw new IllegalArgumentException("Wording rules must match nonempty text");
                    matcher.appendReplacement(buffer, rule.replacement());
                    String replacement = buffer.substring(start - previousEnd);
                    buffer.setLength(0);
                    previousEnd = end;
                    if (replacement.equals(matcher.group())) continue;
                    edits.add(new WordingEdit(start, end, replacement));
                    chars += (long) replacement.length() - (end - start);
                }
            }

            if (edits.isEmpty()) return new ReformulationResult("");
            if (chars > input.maxChars()) throw new IllegalArgumentException("Reformulation exceeds the requested character bound");
            return operations().require(EDITS, WordingEditsRequest.class, ReformulationResult.class)
                    .call(new WordingEditsRequest(input.text(), edits));
        }
    }

    private static List<Rule> selectedRules(Path path, String purpose) throws IOException {
        var document = JSON.readTree(Files.readString(path));
        if (document == null || !document.isObject()) throw new IOException("Expected a wording policy object in " + path);
        var selected = new ArrayList<Rule>();
        var configured = document.path(purpose);
        if (configured.isMissingNode()) return selected;
        if (!configured.isArray()) throw new IOException("Expected a wording rule array for " + purpose);
        for (JsonNode rule : configured) {
            if (!rule.path("pattern").isTextual() || !rule.path("replacement").isTextual()) {
                throw new IOException("Expected pattern and replacement strings for " + purpose);
            }
            String replacement = rule.get("replacement").textValue();
            validateText(replacement);
            selected.add(new Rule(Pattern.compile(rule.get("pattern").textValue()), replacement));
        }
        return selected;
    }
}
