package escoria.core.semantic;

import ai.djl.huggingface.tokenizers.Encoding;
import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.onnxruntime.NodeInfo;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import ai.onnxruntime.TensorInfo;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.semantic.ChoiceResult;
import escoria.callable.semantic.ChooseByCriterion;
import escoria.callable.semantic.CriterionChoiceRequest;
import escoria.core.Settings;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static escoria.core.semantic.SemanticOperations.NO_CHOICE;
import static escoria.core.semantic.SemanticOperations.validateAlternatives;

public final class LogitChoice extends Operation<CriterionChoiceRequest, ChoiceResult>
        implements ChooseByCriterion, AutoCloseable {
    private static final String SETTINGS_GROUP = "choose.criterion.logits";
    private static final String OUTPUT = "logits";
    private static final Set<String> TOKENS = Set.of("input_ids", "attention_mask", "token_type_ids");
    private static final Pattern PRIVATE_LABEL = Pattern.compile("[A-Za-z0-9]+");
    private static final String INITIAL_LABELS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";

    private final JsonNode options;
    private OrtSession session;
    private HuggingFaceTokenizer tokenizer;
    private Map<String, NodeInfo> inputs;
    private Map<String, long[]> cacheShapes;
    private int capacity;
    private int vocabulary;
    private boolean closed;

    public static LogitChoice register(RuntimeBindings bindings, Settings settings) {
        settings.register(SETTINGS_GROUP, SETTINGS_GROUP + ".json", JsonNodeFactory.instance.objectNode(), true, saved -> {
            var problems = new ArrayList<String>();
            var effective = OnnxText.settings(saved, problems);
            for (String key : List.of("promptPrefix", "promptSuffix")) {
                var value = saved.path(key);
                if (!value.isMissingNode() && !value.isTextual()) problems.add(key + " must be a string");
                effective.put(key, value.asText(""));
            }
            var special = saved.path("addSpecialTokens");
            if (!special.isMissingNode() && !special.isBoolean()) problems.add("addSpecialTokens must be a boolean");
            effective.put("addSpecialTokens", special.asBoolean(false));
            var lead = saved.path("minimumLead");
            if (!lead.isMissingNode() && (!lead.isNumber() || !Double.isFinite(lead.doubleValue())
                    || lead.doubleValue() < 0)) {
                problems.add("minimumLead must be a nonnegative finite number");
            } else {
                effective.put("minimumLead", lead.asDouble(0));
            }
            if (!problems.isEmpty()) effective.put("enabled", false);
            return new Settings.Assessment(effective, problems);
        });
        return new LogitChoice(bindings, settings.effective(SETTINGS_GROUP));
    }

    LogitChoice(RuntimeBindings bindings, JsonNode options) {
        super(bindings);
        this.options = options.deepCopy();
    }

    public String unavailableReason() {
        return OnnxText.unavailable(options);
    }

    private void open() throws IOException, OrtException {
        var unavailable = unavailableReason();
        if (unavailable != null) throw new IllegalStateException(unavailable);
        var config = OnnxText.modelConfig(options);
        var openedTokenizer = OnnxText.openTokenizer(
                OnnxText.path(options, "tokenizer"), OnnxText.path(options, "tokenizerLibrary"));
        OrtSession opened = null;
        try (var sessionOptions = OnnxText.options(options.path("threads").intValue(),
                options.path("provider").textValue())) {
            opened = OrtEnvironment.getEnvironment().createSession(OnnxText.path(options, "graph").toString(),
                    sessionOptions);
            var proposedInputs = opened.getInputInfo();
            if (!proposedInputs.containsKey("input_ids") || !proposedInputs.containsKey("attention_mask")) {
                throw new IllegalArgumentException("Expected input_ids and attention_mask");
            }
            var proposedCache = new HashMap<String, long[]>();
            for (var entry : proposedInputs.entrySet()) {
                String name = entry.getKey();
                if (TOKENS.contains(name) || name.equals("position_ids")) {
                    OnnxText.tokenInfo(entry.getValue());
                } else if (name.startsWith("past_key_values.")) {
                    proposedCache.put(name, emptyCacheShape(entry.getValue(), config));
                } else {
                    throw new IllegalArgumentException("Unsupported causal graph input: " + name);
                }
            }
            OnnxText.validateOutput(opened, OUTPUT, 3);
            int supported = OnnxText.capacity(options, config, proposedInputs);
            var output = (TensorInfo) opened.getOutputInfo().get(OUTPUT).getInfo();
            int declaredVocab = Math.toIntExact(output.getShape()[2]);
            int configuredVocab = OnnxText.positive(config.path("vocab_size"));
            if (declaredVocab > 0 && configuredVocab > 0 && declaredVocab != configuredVocab) {
                throw new IllegalArgumentException("Causal graph vocabulary differs from model configuration");
            }
            vocabulary = declaredVocab > 0 ? declaredVocab : configuredVocab;
            if (vocabulary <= 0) throw new IllegalArgumentException("Could not establish vocabulary size");
            inputs = proposedInputs;
            cacheShapes = proposedCache;
            capacity = supported;
            session = opened;
            tokenizer = openedTokenizer;
        } catch (IOException | OrtException | RuntimeException | Error failure) {
            if (opened != null) {
                try {
                    opened.close();
                } catch (OrtException closeFailure) {
                    failure.addSuppressed(closeFailure);
                }
            }
            openedTokenizer.close();
            throw failure;
        }
    }

    private static long[] emptyCacheShape(NodeInfo input, JsonNode config) {
        if (!(input.getInfo() instanceof TensorInfo tensor) || tensor.getShape().length != 4) {
            throw new IllegalArgumentException("Expected [batch, heads, past sequence, width] cache: " + input);
        }
        switch (tensor.type) {
            case FLOAT, FLOAT16, BFLOAT16 -> { }
            default -> throw new IllegalArgumentException("Unsupported cache type: " + input);
        }
        var shape = tensor.getShape();
        String sequenceDimension = tensor.getDimensionNames()[2];
        if (shape[0] > 1 || shape[0] == 0 || shape[2] > 0
                || (sequenceDimension != null && !sequenceDimension.isBlank()
                    && !sequenceDimension.contains("sequence"))) {
            throw new IllegalArgumentException("Cannot supply an empty causal cache for " + input);
        }
        int heads = OnnxText.positive(config.path("num_attention_heads"));
        int cacheHeads = OnnxText.positive(config.path("num_key_value_heads"));
        if (cacheHeads == 0) cacheHeads = heads;
        int width = OnnxText.positive(config.path("head_dim"));
        int hidden = OnnxText.positive(config.path("hidden_size"));
        if (width == 0 && heads > 0 && hidden % heads == 0) width = hidden / heads;
        if (shape[1] > 0 && cacheHeads > 0 && shape[1] != cacheHeads
                || shape[3] > 0 && width > 0 && shape[3] != width) {
            throw new IllegalArgumentException("Causal cache does not match model configuration: " + input);
        }
        shape[0] = 1;
        shape[1] = shape[1] < 0 ? cacheHeads : shape[1];
        shape[2] = 0;
        shape[3] = shape[3] < 0 ? width : shape[3];
        if (shape[1] <= 0 || shape[3] <= 0) {
            throw new IllegalArgumentException("Insufficient graph or config dimensions for " + input);
        }
        return shape;
    }

    @Override protected synchronized ChoiceResult execute(CriterionChoiceRequest input) throws Exception {
        validateAlternatives(input.criterion(), input.candidates());
        if (input.candidates().isEmpty()) return NO_CHOICE;
        if (closed) throw new IllegalStateException("Criterion scorer is closed");
        if (session == null) open();

        int targetLabels = Math.addExact(input.candidates().size(), 1);
        String boundary = render("Selected label:");
        List<String> labels = labels(boundary, targetLabels);
        String prompt = render(DecisionOperations.choiceContext(input, labels));
        var encoding = encode(prompt);
        OnnxText.checkLength(encoding, capacity);
        var labelIds = new long[targetLabels];
        var seen = new LinkedHashSet<Long>();
        for (int i = 0; i < labels.size(); i++) {
            long id = completionId(prompt, encoding.getIds(), labels.get(i));
            if (id < 0 || id >= vocabulary || !seen.add(id)) {
                throw new IllegalArgumentException("Model does not preserve distinct single-token labels at the completion boundary");
            }
            labelIds[i] = id;
        }
        return DecisionOperations.resolved(input, winner(encoding, labelIds));
    }

    private String render(String task) {
        return options.path("promptPrefix").asText("") + task + options.path("promptSuffix").asText("");
    }

    private Encoding encode(String prompt) {
        return tokenizer.encode(prompt, options.path("addSpecialTokens").asBoolean(false), false);
    }

    private long completionId(String prompt, long[] prefix, String label) {
        long[] full = encode(prompt + label).getIds();
        if (full.length != prefix.length + 1 || !Arrays.equals(full, 0, prefix.length, prefix, 0, prefix.length)) {
            return -1;
        }
        return full[prefix.length];
    }

    private List<String> labels(String boundary, int count) {
        long[] prefix = encode(boundary).getIds();
        var found = new LinkedHashMap<String, String>();
        var tokens = new LinkedHashSet<Long>();
        for (int i = 0; i < INITIAL_LABELS.length() && found.size() < count; i++) {
            addLabel(boundary, prefix, String.valueOf(INITIAL_LABELS.charAt(i)), found, tokens);
        }
        for (long id = 0; id < vocabulary && found.size() < count; id++) {
            String label = tokenizer.decode(new long[]{id}, true).strip();
            if (PRIVATE_LABEL.matcher(label).matches()) addLabel(boundary, prefix, label, found, tokens);
        }
        if (found.size() != count) throw new IllegalArgumentException("Insufficient distinct single-token completion labels");
        return List.copyOf(found.values());
    }

    private void addLabel(String boundary, long[] prefix, String printedLabel, Map<String, String> labels,
                          Set<Long> tokens) {
        if (labels.containsKey(printedLabel)) return;
        for (String label : List.of(" " + printedLabel, printedLabel)) {
            long token = completionId(boundary, prefix, label);
            if (token >= 0 && token < vocabulary && tokens.add(token)) {
                labels.put(printedLabel, label);
                return;
            }
        }
    }

    private int winner(Encoding encoding, long[] labelIds) throws OrtException {
        var tensors = new HashMap<String, OnnxTensor>();
        try {
            var ordinary = new HashMap<String, NodeInfo>();
            for (var input : inputs.entrySet()) {
                if (TOKENS.contains(input.getKey())) ordinary.put(input.getKey(), input.getValue());
            }
            OnnxText.putTokens(tensors, ordinary, encoding);
            if (inputs.containsKey("position_ids")) {
                long[] positions = new long[encoding.getIds().length];
                for (int i = 0; i < positions.length; i++) positions[i] = i;
                OnnxText.putSequence(tensors, inputs.get("position_ids"), positions);
            }
            for (var cache : cacheShapes.entrySet()) {
                var info = (TensorInfo) inputs.get(cache.getKey()).getInfo();
                tensors.put(cache.getKey(), OnnxTensor.createTensor(OrtEnvironment.getEnvironment(),
                        ByteBuffer.allocateDirect(0), cache.getValue(), info.type));
            }
            try (var result = session.run(tensors, Set.of(OUTPUT))) {
                var output = OnnxText.output(result, OUTPUT, 3);
                long[] shape = output.getInfo().getShape();
                if (shape[1] != encoding.getIds().length || shape[2] != vocabulary) {
                    throw new IllegalArgumentException("Unexpected causal logits dimensions");
                }
                var logits = output.getFloatBuffer();
                int offset = Math.toIntExact((shape[1] - 1) * vocabulary);
                int bestIndex = 0;
                double best = Double.NEGATIVE_INFINITY;
                double runnerUp = Double.NEGATIVE_INFINITY;
                for (int i = 0; i < labelIds.length; i++) {
                    double logit = logits.get(offset + (int) labelIds[i]);
                    if (!Double.isFinite(logit)) throw new IllegalArgumentException("Nonfinite completion label logit");
                    if (logit > best) {
                        runnerUp = best;
                        best = logit;
                        bestIndex = i;
                    } else {
                        runnerUp = Math.max(runnerUp, logit);
                    }
                }
                return best == runnerUp || best - runnerUp < options.path("minimumLead").asDouble() ? 0 : bestIndex;
            }
        } finally {
            OnnxText.closeTensors(tensors);
        }
    }

    @Override public synchronized void close() throws IOException {
        closed = true;
        try {
            if (session != null) session.close();
        } catch (OrtException failure) {
            throw new IOException("Cannot close criterion scorer", failure);
        } finally {
            if (tokenizer != null) tokenizer.close();
            session = null;
            tokenizer = null;
        }
    }
}
