package escoria.operations.ranking;

import ai.onnxruntime.OrtException;
import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextRank;
import escoria.operations.support.ModelConfig;
import escoria.operations.support.OnnxSupport;
import escoria.toolkit.TextProcessing;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Dense embedding ranking using a compatible owner-configured ONNX text encoder
 * ({@code embedding.onnx.model} and {@code embedding.onnx.tokenizer} in {@code models.properties}).
 * Use {@code embedding.onnx.output} and {@code embedding.onnx.pooling} to match the export's
 * named output and pooling convention (mean or pooled).
 *
 * <p>The loaded ONNX session and tokenizer are owned by this instance and released by
 * {@link #close()}. Ephemeral class-based Runs are closed automatically by Core when finished;
 * callers running repeated queries can reuse one instance via try-with-resources to avoid
 * cold-start overhead.
 */
public class OnnxEmbeddingRank extends Operation<TextRank.Input, TextRank.Result>
    implements TextRank, AutoCloseable {

    private static final String SETTINGS = "embedding.onnx";
    private OnnxSupport.LoadedModel model;
    private String queryPrefix;
    private String passagePrefix;
    private String vectorOutput;
    private boolean meanPool;

    public OnnxEmbeddingRank(Core core) {
        super(core);
    }

    /** Indicates whether the owner supplied both the model and tokenizer files. */
    public static boolean isConfigured() {
        return ModelConfig.load().hasFiles(SETTINGS + ".model", SETTINGS + ".tokenizer");
    }

    private void openModel() throws IOException, OrtException {
        var config = ModelConfig.load();
        queryPrefix = config.prefix(SETTINGS + ".queryPrefix");
        passagePrefix = config.prefix(SETTINGS + ".passagePrefix");
        vectorOutput = config.get(SETTINGS + ".output", "last_hidden_state");
        meanPool = switch (config.get(SETTINGS + ".pooling", "mean")) {
            case "mean" -> true;
            case "pooled" -> false;
            default -> throw new IllegalArgumentException(SETTINGS + ".pooling must be mean or pooled.");
        };
        model = OnnxSupport.open(config, SETTINGS);
    }

    @Override
    public synchronized void close() {
        if (model != null) {
            model.close();
            model = null;
        }
    }

    @Override
    public synchronized TextRank.Result execute(TextRank.Input input, Consumer<TextRank.Result> output) {
        if (input == null || input.candidates() == null || input.candidates().isEmpty()) {
            return new TextRank.Result(List.of());
        }
        try {
            if (model == null) {
                openModel();
            }
            float[] query = embed(queryPrefix + input.query());
            List<String> passages = input.candidates();
            var scores = new double[passages.size()];
            int i = 0;
            for (String text : passages) {
                float[] passage = embed(passagePrefix + text);
                scores[i++] = TextProcessing.cosine(query, passage);
            }
            return RankedPassages.order(passages, scores, input.topK());
        } catch (OrtException failure) {
            throw new IllegalStateException("ONNX embedding inference failed: " + failure.getMessage(), failure);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private float[] embed(String text) throws OrtException {
        var encoded = model.tokenizer().encode(text);
        try (var result = OnnxSupport.run(model, encoded, Set.of(vectorOutput))) {
            var value = result.get(0).getValue();
            if (meanPool && value instanceof float[][][] states && states.length == 1 && states[0].length > 0) {
                return meanPoolAndNormalize(states[0], encoded.getAttentionMask());
            }
            if (!meanPool && value instanceof float[][] pooled && pooled.length == 1) {
                return normalize(pooled[0]);
            }
            throw new IllegalArgumentException("ONNX embedding output " + vectorOutput
                + " does not match the configured pooling method.");
        }
    }

    private static float[] meanPoolAndNormalize(float[][] tokens, long[] mask) {
        // Padding carries no passage content, so only average attended token states.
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
