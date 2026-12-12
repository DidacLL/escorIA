package escoria.core.text;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.text.*;
import escoria.core.Settings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.BreakIterator;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public final class TextOperations {
    static final ObjectMapper JSON = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
            DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final String DICTIONARY = "text.extract.dictionary";
    static final Comparator<TextSpan> OFFSETS = Comparator.comparingInt(TextSpan::start).thenComparingInt(TextSpan::end);

    private TextOperations() {}

    static void validateText(String text) {
        if (!java.nio.charset.StandardCharsets.UTF_8.newEncoder().canEncode(text)) {
            throw new IllegalArgumentException("Expected well-formed Unicode text");
        }
    }

    public static void nonblank(String text) {
        validateText(text);
        if (text.isBlank()) throw new IllegalArgumentException("Expected nonblank text");
    }

    static Locale locale(String tag) {
        nonblank(tag);
        return new Locale.Builder().setLanguageTag(tag).build();
    }

    public static void validateSources(List<TextPart> sources, int maximum) {
        if (maximum <= 0) throw new IllegalArgumentException("Expected a positive result bound");
        var ids = new HashSet<String>();
        for (var part : sources) {
            validateText(part.sourceId());
            if (part.sourceId().isEmpty() || !ids.add(part.sourceId())) {
                throw new IllegalArgumentException("Empty or duplicate source ID: " + part.sourceId());
            }
            validateText(part.text());
        }
    }

    static boolean boundary(String text, int offset) {
        return offset == 0 || offset == text.length() || !Character.isLowSurrogate(text.charAt(offset));
    }

    public static TextSpan span(TextPart part, int start, int end) {
        return new TextSpan(part.sourceId(), start, end, part.text().substring(start, end));
    }

    static List<TextSpan> sentences(TextPart part, Locale locale) {
        var iterator = BreakIterator.getSentenceInstance(locale);
        iterator.setText(part.text());
        var sentences = new ArrayList<TextSpan>();
        for (int start = iterator.first(), end = iterator.next(); end != BreakIterator.DONE;
             start = end, end = iterator.next()) {
            String content = part.text().substring(start, end).stripLeading();
            int first = end - content.length();
            int last = first + content.stripTrailing().length();
            if (first < last) sentences.add(span(part, first, last));
        }
        return sentences;
    }

    private static EvidenceResult patterns(List<TextPart> sources, List<Pattern> patterns, int group, int maximum) {
        var result = new ArrayList<TextSpan>();
        for (var part : sources) {
            var spans = new TreeSet<>(OFFSETS);
            for (var pattern : patterns) {
                var matcher = pattern.matcher(part.text());
                while (matcher.find()) {
                    int start = matcher.start(group);
                    int end = matcher.end(group);
                    if (start < 0 || start == end || !boundary(part.text(), start) || !boundary(part.text(), end)) continue;
                    spans.add(span(part, start, end));
                    int left = maximum - result.size();
                    if (spans.size() > left) spans.pollLast();
                    if (group == 0 && spans.size() == left && start > spans.last().start()) break;
                }
            }
            result.addAll(spans);
            if (result.size() == maximum) break;
        }
        return new EvidenceResult(result);
    }

    private static Pattern literal(String expression) {
        nonblank(expression);
        return Pattern.compile(Pattern.quote(expression), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }

    public static final class Regex extends Operation<PatternExtractionRequest, EvidenceResult> {
        public Regex(RuntimeBindings bindings) { super(bindings); }
        @Override protected EvidenceResult execute(PatternExtractionRequest input) {
            validateSources(input.sources(), input.maxMatches());
            validateText(input.regex());
            var pattern = Pattern.compile(input.regex());
            if (input.captureGroup() < 0 || input.captureGroup() > pattern.matcher("").groupCount()) {
                throw new IllegalArgumentException("Unknown regex capture group: " + input.captureGroup());
            }
            return patterns(input.sources(), List.of(pattern), input.captureGroup(), input.maxMatches());
        }
    }

    public static final class Literal extends Operation<LiteralExtractionRequest, EvidenceResult> {
        public Literal(RuntimeBindings bindings) { super(bindings); }
        @Override protected EvidenceResult execute(LiteralExtractionRequest input) {
            validateSources(input.sources(), input.maxMatches());
            return patterns(input.sources(), List.of(literal(input.expression())), 0, input.maxMatches());
        }
    }

    public static final class Dictionary extends Operation<DictionaryExtractionRequest, EvidenceResult> {
        private final Settings settings;
        public Dictionary(RuntimeBindings bindings, Settings settings) {
            super(bindings);
            this.settings = settings;
            var defaults = JsonNodeFactory.instance.objectNode().putNull("path");
            settings.register(DICTIONARY, DICTIONARY + ".json", defaults, false, saved -> {
                if (saved.isObject() && saved.has("path") && (saved.get("path").isNull() || file(saved.get("path")) != null)) {
                    return new Settings.Assessment(saved, List.of());
                }
                return new Settings.Assessment(defaults, List.of("Expected an absolute dictionary path or null"));
            });
        }

        public String unavailableReason() {
            return file(settings.effective(DICTIONARY).path("path")) == null ? "Configure a dictionary path" : null;
        }

        @Override protected EvidenceResult execute(DictionaryExtractionRequest input) throws IOException {
            validateSources(input.sources(), input.maxMatches());
            nonblank(input.key());
            Path location = file(settings.effective(DICTIONARY).path("path"));
            if (location == null) throw new IOException("No dictionary configured");
            var dictionary = JSON.readTree(Files.readString(location));
            if (dictionary == null || !dictionary.isObject()) throw new IOException("Expected a dictionary object in " + location);
            var alternatives = new ArrayList<Pattern>();
            for (var entry : dictionary.properties()) {
                nonblank(entry.getKey());
                if (!entry.getValue().isArray() || entry.getValue().isEmpty()) {
                    throw new IOException("Expected a nonempty expression array for " + entry.getKey());
                }
                for (var expression : entry.getValue()) {
                    if (!expression.isTextual()) throw new IOException("Expected a literal expression for " + entry.getKey());
                    var compiled = literal(expression.textValue());
                    if (input.key().equals(entry.getKey())) alternatives.add(compiled);
                }
            }
            return patterns(input.sources(), alternatives, 0, input.maxMatches());
        }
    }

    static Path file(JsonNode node) {
        if (!node.isTextual()) return null;
        try {
            var path = Path.of(node.textValue());
            return path.isAbsolute() ? path : null;
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    public static final class Fields extends Operation<FieldExtractionRequest, EvidenceResult> {
        private static final Pattern END_OF_LINE = Pattern.compile("\\r\\n|\\R");
        public Fields(RuntimeBindings bindings) { super(bindings); }

        @Override protected EvidenceResult execute(FieldExtractionRequest input) {
            validateSources(input.sources(), input.maxMatches());
            nonblank(input.field());
            var results = new ArrayList<TextSpan>();
            for (var part : input.sources()) {
                var endings = END_OF_LINE.matcher(part.text());
                int start = 0;
                while (true) {
                    boolean more = endings.find();
                    int end = more ? endings.start() : part.text().length();
                    int delimiter = start;
                    while (delimiter < end && part.text().charAt(delimiter) != ':' && part.text().charAt(delimiter) != '=') {
                        delimiter++;
                    }
                    if (delimiter < end && input.field().equalsIgnoreCase(part.text().substring(start, delimiter).strip())) {
                        String value = part.text().substring(delimiter + 1, end).stripLeading();
                        int first = end - value.length();
                        int last = first + value.stripTrailing().length();
                        if (first < last) results.add(span(part, first, last));
                        if (results.size() == input.maxMatches()) return new EvidenceResult(results);
                    }
                    if (!more) break;
                    start = endings.end();
                }
            }
            return new EvidenceResult(results);
        }
    }

    public static final class Lines extends Operation<LineFormatRequest, ReformulationResult> {
        public Lines(RuntimeBindings bindings) { super(bindings); }

        @Override protected ReformulationResult execute(LineFormatRequest input) {
            validateText(input.text());
            var lines = input.text().lines().map(String::strip).filter(line -> !line.isEmpty()).toList();
            return new ReformulationResult(switch (input.form()) {
                case PARAGRAPH -> String.join(" ", lines);
                case BULLETS -> lines.stream().map(line -> "- " + line).collect(Collectors.joining("\n"));
                case NUMBERED -> java.util.stream.IntStream.range(0, lines.size())
                        .mapToObj(index -> (index + 1) + ". " + lines.get(index)).collect(Collectors.joining("\n"));
            });
        }
    }

    public static final class Rewrite extends Operation<DictionaryRewriteRequest, ReformulationResult> {
        public Rewrite(RuntimeBindings bindings) { super(bindings); }

        @Override protected ReformulationResult execute(DictionaryRewriteRequest input) {
            validateText(input.text());
            input.replacements().forEach((key, value) -> {
                validateText(key);
                validateText(value);
                if (key.isEmpty()) throw new IllegalArgumentException("Empty replacement key");
            });
            var keys = input.replacements().keySet().stream()
                    .sorted(Comparator.comparingInt(String::length).reversed()).toList();
            var output = new StringBuilder();
            String text = input.text();
            for (int offset = 0; offset < text.length();) {
                String found = null;
                for (var key : keys) {
                    if (text.startsWith(key, offset)) {
                        found = key;
                        break;
                    }
                }
                if (found != null) {
                    output.append(input.replacements().get(found));
                    offset += found.length();
                } else {
                    int point = text.codePointAt(offset);
                    output.appendCodePoint(point);
                    offset += Character.charCount(point);
                }
            }
            return new ReformulationResult(output.toString());
        }
    }

    public static final class Template extends Operation<TemplateRequest, ReformulationResult> {
        public Template(RuntimeBindings bindings) { super(bindings); }

        @Override protected ReformulationResult execute(TemplateRequest input) {
            validateText(input.template());
            input.values().forEach((key, value) -> {
                name(key);
                validateText(value);
            });
            String template = input.template();
            var result = new StringBuilder();
            int start = 0;
            for (int opening = template.indexOf("{{"); opening >= 0; opening = template.indexOf("{{", start)) {
                result.append(template, start, opening);
                int closing = template.indexOf("}}", opening + 2);
                if (closing < 0) throw new IllegalArgumentException("Unterminated placeholder at " + opening);
                String key = template.substring(opening + 2, closing);
                name(key);
                if (!input.values().containsKey(key)) throw new IllegalArgumentException("Unknown placeholder: " + key);
                result.append(input.values().get(key));
                start = closing + 2;
            }
            return new ReformulationResult(result.append(template, start, template.length()).toString());
        }

        private void name(String key) {
            nonblank(key);
            if (key.contains("{") || key.contains("}")) throw new IllegalArgumentException("Malformed placeholder: " + key);
        }
    }
}
