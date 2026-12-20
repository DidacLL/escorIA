package escoria.routines;

import ai.onnxruntime.OrtException;
import escoria.core.Core;
import escoria.core.Routine;
import escoria.families.TextSimilarity;
import escoria.operations.similarity.VectorSimilarity;
import escoria.operations.support.ModelConfig;
import escoria.operations.support.OnnxTextEncoder;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Objects;
import java.util.function.Consumer;

/** Symmetric semantic comparison using the configured local text encoder. */
public class EmbeddingTextSimilarityRoutine extends Routine<TextSimilarity.Input, TextSimilarity.Result>
        implements TextSimilarity {

    public EmbeddingTextSimilarityRoutine(Core core) {
        super(core);
    }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        Objects.requireNonNull(input, "input must not be null");
        String left = input.left() == null ? "" : input.left();
        String right = input.right() == null ? "" : input.right();
        if (left.equals(right)) return new Result(1.0);
        if (left.isBlank() || right.isBlank()) {
            return new Result(left.isBlank() && right.isBlank() ? 1.0 : 0.0);
        }

        float[] a;
        float[] b;
        // Both texts have the same role: neither is a retrieval query.
        try (var encoder = new OnnxTextEncoder(ModelConfig.load())) {
            a = encoder.encode(left, false);
            b = encoder.encode(right, false);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        } catch (OrtException failure) {
            throw new IllegalStateException("ONNX embedding inference failed.", failure);
        }
        VectorSimilarity.Result similarity = core.run(
                VectorSimilarity.class, new VectorSimilarity.Input(a, b)).await();
        // Negative cosine represents opposition, not positive similarity.
        return new Result(Math.max(0.0, similarity.score()));
    }
}
