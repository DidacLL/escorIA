package escoria.operations.ranking;

import ai.onnxruntime.OrtException;
import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.Rank;
import escoria.operations.similarity.VectorSimilarity;
import escoria.operations.support.ModelConfig;
import escoria.operations.support.OnnxTextEncoder;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** Cold dense retrieval: encode the query once and each inline candidate once. */
public class VectorRank extends Operation<Rank.Input, Rank.Result> implements Rank {
    public VectorRank(Core core) {
        super(core);
    }

    public static boolean isConfigured() {
        return ModelConfig.load().hasFiles("embedding.onnx.model", "embedding.onnx.tokenizer");
    }

    @Override
    public Rank.Result execute(Rank.Input input, Consumer<Rank.Result> output) {
        Objects.requireNonNull(input, "input");
        var candidates = input.candidates();
        if (candidates.isEmpty()) return new Rank.Result(List.of());

        var scores = new double[candidates.size()];
        var similarity = new VectorSimilarity(core);
        try (var encoder = new OnnxTextEncoder(ModelConfig.load())) {
            float[] query = encoder.encode(input.query(), true);
            int index = 0;
            for (String candidate : candidates) {
                float[] passage = encoder.encode(candidate, false);
                scores[index++] = similarity.execute(
                    new VectorSimilarity.Input(query, passage), ignored -> {}).score();
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        } catch (OrtException failure) {
            throw new IllegalStateException("ONNX embedding inference failed.", failure);
        }
        return new Rank.Result(RankedPassages.order(candidates, scores, input.topK()).matches().stream()
            .map(match -> new Rank.Match(match.index(), match.text(), match.score())).toList());
    }
}
