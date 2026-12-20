package escoria.operations;

import ai.onnxruntime.OrtException;
import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextRank;
import escoria.toolkit.ModelConfig;
import escoria.toolkit.OnnxSupport;
import escoria.toolkit.TextProcessing;
import escoria.toolkit.TextRanking;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.function.Consumer;

/**
 * Dense embedding ranking using a compatible owner-configured ONNX text encoder
 * ({@code embedding.onnx.model} + {@code embedding.onnx.tokenizer} in {@link ModelConfig}).
 *
 * <p>The loaded ONNX session and tokenizer are owned by this instance and released by
 * {@link #close()}. Ephemeral class-based Runs are closed automatically by Core when finished;
 * callers running repeated queries can reuse one instance via try-with-resources to avoid
 * cold-start overhead.
 */
public class OnnxEmbeddingRank extends Operation<TextRank.Input, TextRank.Result>
    implements TextRank, AutoCloseable {

    private OnnxSupport.LoadedModel model;

    public OnnxEmbeddingRank(Core core) {
        super(core);
    }

    public static boolean isConfigured() {
        return ModelConfig.hasFiles("embedding.onnx.model", "embedding.onnx.tokenizer");
    }

    private OnnxSupport.LoadedModel ensureModel() throws IOException, OrtException {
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
    public synchronized TextRank.Result execute(TextRank.Input input, Consumer<TextRank.Result> output) {
        if (input == null || input.candidates() == null || input.candidates().isEmpty()) {
            return new TextRank.Result(List.of());
        }
        String queryPrefix = ModelConfig.get("embedding.onnx.queryPrefix", "");
        String passagePrefix = ModelConfig.get("embedding.onnx.passagePrefix", "");

        try {
            var loaded = ensureModel();
            float[] query = OnnxSupport.embedding(loaded, queryPrefix + input.query());
            List<String> passages = input.candidates();
            var scores = new double[passages.size()];
            for (int i = 0; i < passages.size(); i++) {
                float[] passage = OnnxSupport.embedding(loaded, passagePrefix + passages.get(i));
                scores[i] = TextProcessing.cosine(query, passage);
            }
            return new TextRank.Result(TextRanking.rank(passages, scores, input.topK()));
        } catch (OrtException failure) {
            throw new IllegalStateException("ONNX embedding inference failed: " + failure.getMessage(), failure);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
