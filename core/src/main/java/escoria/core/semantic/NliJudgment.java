package escoria.core.semantic;

import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.onnxruntime.NodeInfo;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.semantic.EvidenceClaim;
import escoria.callable.semantic.EvidenceVerdict;
import escoria.callable.semantic.JudgeEvidence;
import escoria.core.Settings;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static escoria.callable.semantic.EvidenceVerdict.CONTRADICTED;
import static escoria.callable.semantic.EvidenceVerdict.SUPPORTED;
import static escoria.callable.semantic.EvidenceVerdict.UNDETERMINED;

public final class NliJudgment extends Operation<EvidenceClaim, EvidenceVerdict>
        implements JudgeEvidence, AutoCloseable {
    private static final String SETTINGS_GROUP = "judge.evidence.nli";
    private static final String OUTPUT = "logits";
    private static final List<String> LABELS = List.of("entailment", "contradiction", "neutral");

    private final JsonNode options;
    private OrtSession session;
    private HuggingFaceTokenizer tokenizer;
    private Map<String, NodeInfo> inputs;
    private EvidenceVerdict[] labels;
    private int capacity;
    private boolean closed;

    public static NliJudgment register(RuntimeBindings bindings, Settings settings) {
        settings.register(SETTINGS_GROUP, SETTINGS_GROUP + ".json", JsonNodeFactory.instance.objectNode(), true, saved -> {
            var problems = new ArrayList<String>();
            var effective = OnnxText.settings(saved, problems);
            var lead = saved.path("minimumLead");
            if (!lead.isMissingNode() && (!lead.isNumber() || !Double.isFinite(lead.doubleValue())
                    || lead.doubleValue() < 0)) {
                problems.add("minimumLead must be a nonnegative finite number");
            } else {
                effective.put("minimumLead", lead.asDouble(0));
            }
            if (saved.has("labelIndices")) {
                try {
                    indices(saved.path("labelIndices"));
                    effective.set("labelIndices", saved.path("labelIndices"));
                } catch (IllegalArgumentException failure) {
                    problems.add(failure.getMessage());
                }
            }
            if (!problems.isEmpty()) effective.put("enabled", false);
            return new Settings.Assessment(effective, problems);
        });
        return new NliJudgment(bindings, settings.effective(SETTINGS_GROUP));
    }

    NliJudgment(RuntimeBindings bindings, JsonNode options) {
        super(bindings);
        this.options = options.deepCopy();
    }

    public String unavailableReason() {
        String unavailable = OnnxText.unavailable(options);
        if (unavailable != null) return unavailable;
        return !options.has("modelConfig") && !options.has("labelIndices")
                ? "Provide the model config or explicit labelIndices" : null;
    }

    private static int[] indices(JsonNode source) {
        var indices = new int[LABELS.size()];
        var seen = new HashSet<Integer>();
        for (int i = 0; i < LABELS.size(); i++) {
            var index = source.path(LABELS.get(i));
            if (!index.isIntegralNumber() || !index.canConvertToInt()
                    || index.intValue() < 0 || index.intValue() >= LABELS.size() || !seen.add(index.intValue())) {
                throw new IllegalArgumentException("Expected distinct entailment, contradiction and neutral indices in [0, 2]");
            }
            indices[i] = index.intValue();
        }
        return indices;
    }

    private EvidenceVerdict[] labelOrder(JsonNode model) {
        JsonNode mapping = options.path("labelIndices");
        if (mapping.isMissingNode()) {
            var normalized = JsonNodeFactory.instance.objectNode();
            var idToLabel = model.path("id2label");
            if (idToLabel.isObject()) {
                for (var entry : idToLabel.properties()) {
                    if (entry.getValue().isTextual()) {
                        String label = entry.getValue().textValue().toLowerCase(Locale.ROOT);
                        normalized.put(label, Integer.parseInt(entry.getKey()));
                    }
                }
            } else {
                model.path("label2id").properties().forEach(entry ->
                        normalized.set(entry.getKey().toLowerCase(Locale.ROOT), entry.getValue()));
            }
            mapping = normalized;
        }
        int[] order = indices(mapping);
        var result = new EvidenceVerdict[order.length];
        result[order[0]] = SUPPORTED;
        result[order[1]] = CONTRADICTED;
        result[order[2]] = UNDETERMINED;
        return result;
    }

    private void open() throws IOException, OrtException {
        String unavailable = unavailableReason();
        if (unavailable != null) throw new IllegalStateException(unavailable);
        var config = OnnxText.modelConfig(options);
        var mapped = labelOrder(config);
        var openedTokenizer = OnnxText.openTokenizer(
                OnnxText.path(options, "tokenizer"), OnnxText.path(options, "tokenizerLibrary"));
        OrtSession opened = null;
        try (var sessionOptions = OnnxText.options(options.path("threads").intValue(),
                options.path("provider").textValue())) {
            opened = OrtEnvironment.getEnvironment().createSession(OnnxText.path(options, "graph").toString(),
                    sessionOptions);
            var proposedInputs = OnnxText.textInputs(opened);
            OnnxText.validateOutput(opened, OUTPUT, 2);
            int supported = OnnxText.capacity(options, config, proposedInputs);
            inputs = proposedInputs;
            labels = mapped;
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

    @Override protected synchronized EvidenceVerdict execute(EvidenceClaim input) throws IOException, OrtException {
        if (input.claim().isBlank()) throw new IllegalArgumentException("Expected a nonblank claim");
        if (input.evidence().isBlank()) return UNDETERMINED;
        if (closed) throw new IllegalStateException("Entailment computation is closed");
        if (session == null) open();
        var encoding = tokenizer.encode(input.evidence(), input.claim(), true, false);
        OnnxText.checkLength(encoding, capacity);
        var tensors = new HashMap<String, OnnxTensor>();
        try {
            OnnxText.putTokens(tensors, inputs, encoding);
            try (var result = session.run(tensors, Set.of(OUTPUT))) {
                var logits = OnnxText.output(result, OUTPUT, 2).getFloatBuffer();
                if (logits.remaining() != labels.length) {
                    throw new IllegalArgumentException("Expected exactly three entailment logits");
                }
                int winner = -1;
                double best = Double.NEGATIVE_INFINITY;
                double runnerUp = Double.NEGATIVE_INFINITY;
                for (int i = 0; logits.hasRemaining(); i++) {
                    double logit = logits.get();
                    if (!Double.isFinite(logit)) throw new IllegalArgumentException("Nonfinite entailment logit");
                    if (logit > best) {
                        runnerUp = best;
                        best = logit;
                        winner = i;
                    } else {
                        runnerUp = Math.max(runnerUp, logit);
                    }
                }
                return best == runnerUp || best - runnerUp < options.path("minimumLead").doubleValue()
                        ? UNDETERMINED : labels[winner];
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
            throw new IOException("Cannot close entailment session", failure);
        } finally {
            if (tokenizer != null) tokenizer.close();
            session = null;
            tokenizer = null;
        }
    }
}
