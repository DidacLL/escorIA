package escoria.core.semantic;

import ai.djl.huggingface.tokenizers.Encoding;
import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.onnxruntime.NodeInfo;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.text.EvidenceRequest;
import escoria.callable.text.EvidenceResult;
import escoria.callable.text.ExtractEvidence;
import escoria.callable.text.TextPart;
import escoria.callable.text.TextSpan;
import escoria.core.Settings;
import escoria.core.text.TextOperations;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ExtractiveQa extends Operation<EvidenceRequest, EvidenceResult> implements ExtractEvidence {
    private static final String GROUP = "text.extract.qa";
    private static final String START = "start_logits";
    private static final String END = "end_logits";
    private static final Set<String> OUTPUTS = Set.of(START, END);
    private static final Comparator<Answer> SOURCE_ORDER = Comparator.comparingInt(Answer::source)
            .thenComparingInt(answer -> answer.span().start())
            .thenComparingInt(answer -> answer.span().end());
    private static final Comparator<Answer> RANK = Comparator.comparingDouble(Answer::margin).reversed()
            .thenComparing(SOURCE_ORDER);
    private final Settings settings;

    public ExtractiveQa(RuntimeBindings bindings, Settings settings) {
        super(bindings);
        this.settings = settings;
        var defaults = new ObjectMapper().createObjectNode().put("enabled", false);
        settings.register(GROUP, GROUP + ".json", defaults, true, ExtractiveQa::assess);
    }

    private static Settings.Assessment assess(JsonNode saved) {
        var problems = new ArrayList<String>();
        var effective = OnnxText.settings(saved, problems);
        var margin = saved.path("nullAnswerMargin");
        if (margin.isMissingNode()) {
            effective.put("nullAnswerMargin", 0.0);
        } else if (margin.isNumber() && Double.isFinite(margin.doubleValue()) && margin.doubleValue() >= 0) {
            effective.put("nullAnswerMargin", margin.doubleValue());
        } else {
            problems.add("nullAnswerMargin must be a nonnegative finite number");
        }
        var token = saved.path("nullTokenId");
        if (!token.isMissingNode()) {
            if (token.isIntegralNumber() && token.canConvertToLong() && token.longValue() >= 0) {
                effective.put("nullTokenId", token.longValue());
            } else {
                problems.add("nullTokenId must be a nonnegative integer");
                effective.putNull("nullTokenId");
            }
        }
        return new Settings.Assessment(effective, problems);
    }

    public String unavailableReason() {
        var config = settings.effective(GROUP);
        var common = OnnxText.unavailable(config);
        if (common != null) return common;
        if (!config.has("nullAnswerMargin")) return "Configure a nonnegative finite null-answer margin";
        if (config.path("nullTokenId").isNull()) return "Configure a nonnegative classification token ID";
        return null;
    }

    @Override
    protected EvidenceResult execute(EvidenceRequest input) throws Exception {
        TextOperations.validateSources(input.sources(), input.maxMatches());
        TextOperations.nonblank(input.criterion());
        if (input.sources().stream().allMatch(part -> part.text().isEmpty())) {
            return new EvidenceResult(List.of());
        }

        var config = settings.effective(GROUP);
        Path tokenizerPath = OnnxText.path(config, "tokenizer");
        Path tokenizerLibrary = OnnxText.path(config, "tokenizerLibrary");
        JsonNode model = OnnxText.modelConfig(config);
        var nullToken = NullToken.from(config, model, tokenizerPath);
        try (var options = OnnxText.options(config.path("threads").intValue(), config.path("provider").textValue());
             var session = OrtEnvironment.getEnvironment().createSession(OnnxText.path(config, "graph").toString(), options)) {
            var graphInputs = OnnxText.textInputs(session);
            OnnxText.validateOutput(session, START, 2);
            OnnxText.validateOutput(session, END, 2);
            int capacity = OnnxText.capacity(config, model, graphInputs);
            boolean fixedLength = OnnxText.tokenInfo(graphInputs.get("input_ids")).getShape()[1] > 0;
            if (fixedLength && OnnxText.tokenInfo(graphInputs.get("input_ids")).getShape()[1] != capacity) {
                throw new IllegalArgumentException("The selected maxTokens does not match the fixed graph input length");
            }

            int contextCapacity;
            try (var tokenizer = OnnxText.openTokenizer(tokenizerPath, tokenizerLibrary)) {
                Encoding questionOnly = tokenizer.encode(input.criterion(), "", true, false);
                nullToken.locate(questionOnly);
                contextCapacity = capacity - questionOnly.getIds().length;
            }
            if (contextCapacity <= 0) {
                throw new IllegalArgumentException("The criterion leaves no context tokens at the configured length");
            }
            var windows = HuggingFaceTokenizer.builder().optTokenizerPath(tokenizerPath)
                    .optTruncateSecondOnly().optMaxLength(capacity).optStride(contextCapacity / 4)
                    .optWithOverflowingTokens(true);
            if (fixedLength) windows.optPadToMaxLength();
            else windows.optPadding(false);

            try (var windowTokenizer = OnnxText.openTokenizer(windows, tokenizerLibrary)) {
                return answers(input, windowTokenizer, session, graphInputs, nullToken,
                        config.path("nullAnswerMargin").doubleValue(), capacity);
            }
        } catch (LinkageError failure) {
            throw new IOException("Cannot load the local extractive QA resources", failure);
        }
    }

    private static EvidenceResult answers(EvidenceRequest input, HuggingFaceTokenizer tokenizer, OrtSession session,
                                          Map<String, NodeInfo> graphInputs, NullToken nullToken,
                                          double minimumMargin, int capacity) throws Exception {
        var answers = new HashMap<TextSpan, Answer>();
        for (int source = 0; source < input.sources().size(); source++) {
            var part = input.sources().get(source);
            if (part.text().isEmpty()) continue;
            var offsets = utf16Offsets(part.text());
            var encoded = tokenizer.encode(input.criterion(), part.text(), true, true);
            addAnswer(answers, source, part, offsets, encoded, session, graphInputs, nullToken, minimumMargin, capacity);
            for (Encoding window : encoded.getOverflowing()) {
                addAnswer(answers, source, part, offsets, window, session, graphInputs, nullToken, minimumMargin, capacity);
            }
        }
        return new EvidenceResult(answers.values().stream().sorted(RANK).limit(input.maxMatches())
                .sorted(SOURCE_ORDER).map(Answer::span).toList());
    }

    private static void addAnswer(Map<TextSpan, Answer> answers, int source, TextPart part, int[] offsets,
                                  Encoding encoded, OrtSession session, Map<String, NodeInfo> graphInputs,
                                  NullToken nullToken, double minimumMargin, int capacity) throws Exception {
        OnnxText.checkLength(encoded, capacity);
        int nullPosition = nullToken.locate(encoded);
        var tensors = new HashMap<String, OnnxTensor>();
        try {
            OnnxText.putTokens(tensors, graphInputs, encoded);
            try (var output = session.run(tensors, OUTPUTS)) {
                var starts = OnnxText.output(output, START, 2).getFloatBuffer();
                var ends = OnnxText.output(output, END, 2).getFloatBuffer();
                int count = encoded.getIds().length;
                if (starts == null || ends == null || starts.remaining() != count || ends.remaining() != count) {
                    throw new IOException("Extractive QA did not return one start and end logit per input token");
                }
                for (int token = 0; token < count; token++) {
                    if (!Float.isFinite(starts.get(token)) || !Float.isFinite(ends.get(token))) {
                        throw new IOException("Extractive QA returned non-finite token logits");
                    }
                }
                double nullScore = (double) starts.get(nullPosition) + ends.get(nullPosition);
                var spans = encoded.getCharTokenSpans();
                var sequences = encoded.getSequenceIds();
                int start = -1;
                int end = -1;
                double best = minimumMargin;
                for (int first = 0; first < count; first++) {
                    if (sequences[first] != 1 || spans[first] == null) continue;
                    int firstOffset = originalOffset(spans[first].getStart(), offsets);
                    for (int last = first; last < count && sequences[last] == 1; last++) {
                        if (spans[last] == null) continue;
                        int lastOffset = originalOffset(spans[last].getEnd(), offsets);
                        double margin = (double) starts.get(first) + ends.get(last) - nullScore;
                        if (lastOffset <= firstOffset || margin < best || margin == best
                                && (start < 0 || firstOffset > start || firstOffset == start && lastOffset >= end)) {
                            continue;
                        }
                        start = firstOffset;
                        end = lastOffset;
                        best = margin;
                    }
                }
                if (start >= 0) {
                    TextSpan span = TextOperations.span(part, start, end);
                    answers.merge(span, new Answer(source, span, best),
                            (old, next) -> old.margin() >= next.margin() ? old : next);
                }
            }
        } finally {
            OnnxText.closeTensors(tensors);
        }
    }

    // DJL's JNI token spans count Unicode code points in the original sequence.
    // Java source spans count UTF-16 code units.
    private static int[] utf16Offsets(String text) {
        int[] offsets = new int[text.codePointCount(0, text.length()) + 1];
        for (int i = 1; i < offsets.length; i++) {
            int previous = offsets[i - 1];
            offsets[i] = previous + Character.charCount(text.codePointAt(previous));
        }
        return offsets;
    }

    private static int originalOffset(int position, int[] offsets) throws IOException {
        if (position < 0 || position >= offsets.length) {
            throw new IOException("Tokenizer returned an offset outside the original source: " + position);
        }
        return offsets[position];
    }

    private record Answer(int source, TextSpan span, double margin) {}

    private record NullToken(Long id, String token) {
        static NullToken from(JsonNode config, JsonNode model, Path tokenizer) throws IOException {
            var name = config.path("nullTokenId");
            if (name.isIntegralNumber()) return new NullToken(name.longValue(), null);
            name = model.path("cls_token_id");
            if (name.isIntegralNumber() && name.canConvertToLong() && name.longValue() >= 0) {
                return new NullToken(name.longValue(), null);
            }
            Path metadata = tokenizer.resolveSibling("tokenizer_config.json");
            if (Files.isRegularFile(metadata)) {
                try (var stream = Files.newInputStream(metadata)) {
                    var tokenizerConfig = new ObjectMapper().readTree(stream);
                    if (tokenizerConfig != null) {
                        var classification = tokenizerConfig.path("cls_token");
                        if (classification.isObject()) classification = classification.path("content");
                        if (classification.isTextual() && !classification.textValue().isBlank()) {
                            return new NullToken(null, classification.textValue());
                        }
                    }
                }
            }
            throw new IllegalArgumentException("Configure nullTokenId or supply the tokenizer's classification token");
        }

        int locate(Encoding encoding) throws IOException {
            var ids = encoding.getIds();
            var tokens = encoding.getTokens();
            var specials = encoding.getSpecialTokenMask();
            var attended = encoding.getAttentionMask();
            int found = -1;
            for (int i = 0; i < ids.length; i++) {
                if (attended[i] == 0 || specials[i] == 0 || !(id == null ? token.equals(tokens[i]) : ids[i] == id)) {
                    continue;
                }
                if (found >= 0) throw new IOException("Tokenizer emitted more than one designated classification token");
                found = i;
            }
            if (found < 0) throw new IOException("Tokenizer omitted the designated classification token");
            return found;
        }
    }
}
