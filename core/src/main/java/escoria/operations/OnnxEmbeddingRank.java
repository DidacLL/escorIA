package escoria.operations;

import ai.djl.huggingface.tokenizers.Encoding;
import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextRank;
import escoria.toolkit.ModelConfig;
import escoria.toolkit.OnnxSupport;
import escoria.toolkit.TextProcessing;
import escoria.toolkit.VectorCache;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Dense embedding ranking using any owner-configured local ONNX text encoder
 * ({@code embedding.onnx.model} + {@code embedding.onnx.tokenizer} in {@link ModelConfig}).
 *
 * <p>The loaded ONNX session and tokenizer are owned by this instance and released by
 * {@link #close()}. Ephemeral class-based Runs are closed automatically by Core when finished;
 * callers running repeated queries can reuse one instance via try-with-resources to avoid
 * cold-start overhead.
 *
 * <p>When {@code cacheName} is set, passage vectors are persisted via {@link VectorCache} keyed
 * by both {@code cacheName} and the active model's file fingerprint.
 */
public class OnnxEmbeddingRank extends Operation<TextRank.Input, TextRank.Result>
    implements TextRank, AutoCloseable {

    private OnnxSupport.LoadedModel model;

    public OnnxEmbeddingRank(Core core) {
        super(core);
    }

    private synchronized OnnxSupport.LoadedModel ensureModel() throws IOException, OrtException {
        if (model == null) {
            int maxTokens = ModelConfig.getInt("embedding.onnx.maxTokens", 512);
            model = OnnxSupport.openConfigured("embedding.onnx.model", "embedding.onnx.tokenizer", maxTokens);
        }
        return model;
    }

    @Override
    public synchronized void close() {
        if (model != null) {
            model.close();
            model = null;
        }
    }

    @Override
    public TextRank.Result execute(TextRank.Input input, Consumer<TextRank.Result> output) {
        if (input == null || input.candidates() == null || input.candidates().isEmpty()) {
            return new TextRank.Result(List.of());
        }
        String queryPrefix = ModelConfig.get("embedding.onnx.queryPrefix", "");
        String passagePrefix = ModelConfig.get("embedding.onnx.passagePrefix", "");

        try {
            var loaded = ensureModel();
            float[] queryVec = encode(loaded.session(), loaded.tokenizer(), queryPrefix + input.query());

            boolean useCache = input.cacheName() != null && !input.cacheName().isBlank();
            Map<String, float[]> cache = useCache
                ? VectorCache.load(input.cacheName(), loaded.modelFingerprint())
                : new LinkedHashMap<>();
            boolean cacheDirty = false;

            var scored = new ArrayList<TextRank.Match>(input.candidates().size());
            for (int i = 0; i < input.candidates().size(); i++) {
                String candidate = input.candidates().get(i);
                float[] vec = cache.get(candidate);
                if (vec == null) {
                    vec = encode(loaded.session(), loaded.tokenizer(), passagePrefix + candidate);
                    if (useCache) {
                        cache.put(candidate, vec);
                        cacheDirty = true;
                    }
                }
                scored.add(new TextRank.Match(i, candidate, TextProcessing.cosine(queryVec, vec)));
            }
            if (cacheDirty) {
                VectorCache.save(input.cacheName(), loaded.modelFingerprint(), cache);
            }

            scored.sort(Comparator.comparingDouble(TextRank.Match::score).reversed()
                .thenComparingInt(TextRank.Match::index));
            int limit = input.topK() > 0 ? Math.min(input.topK(), scored.size()) : scored.size();
            return new TextRank.Result(List.copyOf(scored.subList(0, limit)));
        } catch (OrtException failure) {
            throw new IllegalStateException("ONNX embedding inference failed: " + failure.getMessage(), failure);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static float[] encode(OrtSession session, HuggingFaceTokenizer tokenizer, String text)
        throws OrtException {

        Encoding encoded = tokenizer.encode(text);
        Map<String, OnnxTensor> tensors = OnnxSupport.buildTextInputs(session, encoded);
        try {
            // Prefer token-level last_hidden_state (mean-pooled); fall back to pre-pooled output.
            String outputName = session.getOutputNames().contains("last_hidden_state")
                ? "last_hidden_state"
                : session.getOutputNames().iterator().next();
            try (var result = session.run(tensors, Set.of(outputName))) {
                Object value = result.get(0).getValue();
                if (value instanceof float[][][] hidden) {
                    return meanPoolAndNormalize(hidden[0], encoded.getAttentionMask());
                }
                if (value instanceof float[][] pooled) {
                    return normalize(pooled[0]);
                }
                throw new IllegalStateException("Unsupported ONNX embedding output type: " + value.getClass());
            }
        } finally {
            OnnxSupport.closeAll(tensors);
        }
    }

    private static float[] meanPoolAndNormalize(float[][] tokens, long[] mask) {
        int dim = tokens[0].length;
        double[] sum = new double[dim];
        double count = 0.0;
        for (int t = 0; t < tokens.length && t < mask.length; t++) {
            if (mask[t] == 0) {
                continue;
            }
            count += 1.0;
            for (int d = 0; d < dim; d++) {
                sum[d] += tokens[t][d];
            }
        }
        float[] vec = new float[dim];
        if (count > 0.0) {
            for (int d = 0; d < dim; d++) {
                vec[d] = (float) (sum[d] / count);
            }
        }
        return normalize(vec);
    }

    private static float[] normalize(float[] vec) {
        double norm = 0.0;
        for (float v : vec) {
            norm += (double) v * v;
        }
        norm = Math.sqrt(norm);
        if (norm > 0.0) {
            for (int i = 0; i < vec.length; i++) {
                vec[i] = (float) (vec[i] / norm);
            }
        }
        return vec;
    }
}
