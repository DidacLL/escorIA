package escoria.routines;

import ai.onnxruntime.OrtException;
import escoria.core.Core;
import escoria.core.Routine;
import escoria.families.OptionResolve;
import escoria.operations.reference.ExactAliasResolve;
import escoria.operations.reference.OptionNames;
import escoria.operations.reference.SimilarityOptionResolve;
import escoria.operations.similarity.VectorSimilarity;
import escoria.operations.support.ModelConfig;
import escoria.operations.support.OnnxTextEncoder;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Cascading option resolution: exact normalized alias match, then edit-distance similarity,
 * and finally ONNX embedding cosine similarity when configured. Short-circuits on both
 * {@code SELECTED} and {@code AMBIGUOUS}; only {@code UNRESOLVED} cascades.
 */
public class CascadeOptionResolveRoutine extends Routine<OptionResolve.Input, OptionResolve.Result>
        implements OptionResolve {

    public CascadeOptionResolveRoutine(Core core) {
        super(core);
    }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        Objects.requireNonNull(input, "input");

        Result exact = core.run(ExactAliasResolve.class, input).await();
        if (exact.status() != Status.UNRESOLVED) {
            return exact;
        }

        Result similarity = core.run(SimilarityOptionResolve.class, input).await();
        if (similarity.status() != Status.UNRESOLVED) {
            return similarity;
        }

        if (!OnnxTextEncoder.isConfigured()
                || OptionNames.normalize(input.reference()).isEmpty()
                || input.options() == null || input.options().isEmpty()) {
            return new Result(Status.UNRESOLVED, null, List.of());
        }

        var vectorSimilarity = new VectorSimilarity(core);
        var bestPerOption = new LinkedHashMap<String, Double>();
        var encodedNames = new HashMap<String, float[]>();
        try (var encoder = new OnnxTextEncoder(ModelConfig.load())) {
            float[] refVector = encoder.encode(input.reference(), false);
            for (var option : input.options()) {
                if (option == null) {
                    continue;
                }
                for (String candidate : OptionNames.rawNames(option)) {
                    float[] candidateVector = encodedNames.get(candidate);
                    if (candidateVector == null) {
                        candidateVector = encoder.encode(candidate, false);
                        encodedNames.put(candidate, candidateVector);
                    }
                    double score = vectorSimilarity.execute(
                        new VectorSimilarity.Input(refVector, candidateVector), ignored -> {}).score();
                    bestPerOption.merge(option.id(), score, Math::max);
                }
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        } catch (OrtException failure) {
            throw new IllegalStateException("ONNX embedding inference failed.", failure);
        }

        return OptionNames.resolveByScore(
            bestPerOption,
            SimilarityOptionResolve.DEFAULT_MIN_SIMILARITY,
            SimilarityOptionResolve.DEFAULT_AMBIGUITY_MARGIN
        );
    }
}
