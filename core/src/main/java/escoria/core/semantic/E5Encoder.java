package escoria.core.semantic;

import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.onnxruntime.NodeInfo;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import escoria.callable.semantic.DenseText;
import escoria.callable.semantic.EncodeTextRequest;
import escoria.core.Settings;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static escoria.callable.semantic.E5Role.QUERY;

public final class E5Encoder implements AutoCloseable {
    public static final String SETTINGS_GROUP = "encoder.e5";
    private static final String OUTPUT = "last_hidden_state";

    private final JsonNode options;
    private OrtSession session;
    private HuggingFaceTokenizer tokenizer;
    private Map<String, NodeInfo> inputs;
    private int capacity;
    private boolean closed;

    public static E5Encoder register(Settings settings) {
        settings.register(SETTINGS_GROUP, SETTINGS_GROUP + ".json", JsonNodeFactory.instance.objectNode(), true, saved -> {
            var problems = new ArrayList<String>();
            var effective = OnnxText.settings(saved, problems);
            if (!problems.isEmpty()) effective.put("enabled", false);
            return new Settings.Assessment(effective, problems);
        });
        return new E5Encoder(settings.effective(SETTINGS_GROUP));
    }

    E5Encoder(JsonNode effective) {
        this.options = effective.deepCopy();
    }

    public String unavailableReason() {
        return OnnxText.unavailable(options);
    }

    private void open() throws IOException, OrtException {
        var unavailable = unavailableReason();
        if (unavailable != null) throw new IllegalStateException(unavailable);
        var config = OnnxText.modelConfig(options);
        HuggingFaceTokenizer openedTokenizer = OnnxText.openTokenizer(
                OnnxText.path(options, "tokenizer"), OnnxText.path(options, "tokenizerLibrary"));
        OrtSession opened = null;
        try (var sessionOptions = OnnxText.options(options.path("threads").intValue(),
                options.path("provider").textValue())) {
            opened = OrtEnvironment.getEnvironment().createSession(OnnxText.path(options, "graph").toString(),
                    sessionOptions);
            var proposedInputs = OnnxText.textInputs(opened);
            OnnxText.validateOutput(opened, OUTPUT, 3);
            int supported = OnnxText.capacity(options, config, proposedInputs);
            inputs = proposedInputs;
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

    public synchronized DenseText encode(EncodeTextRequest input) throws IOException, OrtException {
        if (input.text().isBlank()) throw new IllegalArgumentException("Expected nonblank text for E5");
        if (closed) throw new IllegalStateException("E5 encoder is closed");
        if (session == null) open();
        String prefix = input.role() == QUERY ? "query: " : "passage: ";
        var encoded = tokenizer.encode(prefix + input.text(), true, false);
        OnnxText.checkLength(encoded, capacity);
        var tensors = new HashMap<String, OnnxTensor>();
        try {
            OnnxText.putTokens(tensors, inputs, encoded);
            try (var result = session.run(tensors, Set.of(OUTPUT))) {
                return new DenseText(input.role(), pool(OnnxText.output(result, OUTPUT, 3), encoded.getAttentionMask()));
            }
        } finally {
            OnnxText.closeTensors(tensors);
        }
    }

    private static float[] pool(OnnxTensor tokens, long[] mask) {
        long[] shape = tokens.getInfo().getShape();
        int hidden = Math.toIntExact(shape[2]);
        if (shape[1] != mask.length || hidden <= 0) {
            throw new IllegalArgumentException("Unexpected token or hidden dimension in E5 output");
        }
        var values = tokens.getFloatBuffer();
        var pooled = new double[hidden];
        int active = 0;
        for (int position = 0; position < mask.length; position++) {
            if (mask[position] == 0) continue;
            if (mask[position] != 1) throw new IllegalArgumentException("Expected a binary attention mask");
            for (int dimension = 0; dimension < hidden; dimension++) {
                pooled[dimension] += values.get(position * hidden + dimension);
            }
            active++;
        }
        if (active == 0) throw new IllegalArgumentException("E5 produced no active tokens");
        double square = 0;
        for (int dimension = 0; dimension < hidden; dimension++) {
            pooled[dimension] /= active;
            square += pooled[dimension] * pooled[dimension];
        }
        double norm = Math.sqrt(square);
        if (!Double.isFinite(norm) || norm <= 0) throw new IllegalArgumentException("Invalid E5 pooled output");
        var vector = new float[hidden];
        for (int dimension = 0; dimension < hidden; dimension++) {
            vector[dimension] = (float) (pooled[dimension] / norm);
        }
        return vector;
    }

    @Override public synchronized void close() throws IOException {
        closed = true;
        try {
            if (session != null) session.close();
        } catch (OrtException failure) {
            throw new IOException("Cannot close E5 session", failure);
        } finally {
            if (tokenizer != null) tokenizer.close();
            session = null;
            tokenizer = null;
        }
    }
}
