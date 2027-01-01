package escoria.routines.reference;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Routine;
import escoria.families.OptionResolve;
import escoria.operations.encoding.OnnxTextEncode;
import escoria.operations.ranking.OnnxVectorPrepare;
import escoria.operations.reference.ExactAliasResolve;
import escoria.operations.reference.OptionNames;
import escoria.operations.similarity.VectorScoreMatrix;
import escoria.operations.support.OnnxTextEncoder;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Cascading option resolution: exact normalized alias match, then edit-distance similarity,
 * and finally ONNX embedding cosine similarity when configured. Short-circuits on both
 * {@code SELECTED} and {@code AMBIGUOUS}; only {@code UNRESOLVED} cascades.
 */
@Describe(title = "Cascade Option Resolve", category = "Organize & Compare", value = "Tries exact name match first, then spelling similarity, and finally meaning similarity if needed.")
public class CascadeOptionResolveRoutine extends Routine<OptionResolve.Input, OptionResolve.Result>
        implements OptionResolve, AutoCloseable {

    private final OnnxTextEncode encoder;
    private final boolean createdInternally;

    public CascadeOptionResolveRoutine(Core core) {
        super(core);
        this.encoder = new OnnxTextEncode(core);
        this.createdInternally = true;
    }

    public CascadeOptionResolveRoutine(Core core, OnnxTextEncode encoder) {
        super(core);
        this.encoder = Objects.requireNonNull(encoder, "encoder");
        this.createdInternally = false;
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        Objects.requireNonNull(input, "input");

        // Stage 1: exact normalized alias match (cheapest, deterministic).
        Result exact = core.run(ExactAliasResolve.class, input).await();
        if (exact.status() != Status.UNRESOLVED) {
            return exact;
        }

        // Stage 2: fuzzy edit-distance match against option names and aliases.
        Result similarity = core.run(SimilarityOptionResolveRoutine.class, input).await();
        if (similarity.status() != Status.UNRESOLVED) {
            return similarity;
        }

        // Stage 3: semantic embedding fallback only when the configured ONNX encoder is runnable on
        // current system resources. Deduplicate candidate strings so each distinct option name/alias is encoded once.
        if (!OnnxTextEncoder.isAdaptiveCandidate(core, 1)
                || OptionNames.normalize(input.reference()).isEmpty()
                || input.options() == null || input.options().isEmpty()) {
            return new Result(Status.UNRESOLVED, null, List.of());
        }

        var uniqueCandidates = new LinkedHashMap<String, Integer>();
        var candidateList = new ArrayList<String>();
        var optionCandidateIndices = new LinkedHashMap<String, List<Integer>>();
        for (var option : input.options()) {
            if (option == null) {
                continue;
            }
            var indices = optionCandidateIndices.computeIfAbsent(option.id(), ignored -> new ArrayList<>());
            for (String candidate : OptionNames.rawNames(option)) {
                int idx = uniqueCandidates.computeIfAbsent(candidate, key -> {
                    candidateList.add(key);
                    return candidateList.size() - 1;
                });
                indices.add(idx);
            }
        }
        if (candidateList.isEmpty()) {
            return new Result(Status.UNRESOLVED, null, List.of());
        }

        var batch = new ArrayList<String>(1 + candidateList.size());
        batch.add(input.reference());
        batch.addAll(candidateList);

        OnnxTextEncode.Result encoded = core.run(
            encoder, new OnnxTextEncode.Input(batch, OnnxVectorPrepare.Role.PASSAGE)
        ).await();

        float[][] ref = new float[][] { encoded.vectors()[0] };
        float[][] candidates = new float[candidateList.size()][];
        System.arraycopy(encoded.vectors(), 1, candidates, 0, candidateList.size());

        VectorScoreMatrix.Result matrix = core.run(
            VectorScoreMatrix.class,
            new VectorScoreMatrix.Input(ref, candidates)
        ).await();
        double[] scores = matrix.scores()[0];

        var bestPerOption = new LinkedHashMap<String, Double>();
        for (var entry : optionCandidateIndices.entrySet()) {
            double best = Double.NEGATIVE_INFINITY;
            for (int idx : entry.getValue()) {
                best = Math.max(best, scores[idx]);
            }
            if (best > Double.NEGATIVE_INFINITY) {
                bestPerOption.put(entry.getKey(), best);
            }
        }

        return OptionNames.resolveByScore(
            bestPerOption,
            SimilarityOptionResolveRoutine.DEFAULT_MIN_SIMILARITY,
            SimilarityOptionResolveRoutine.DEFAULT_AMBIGUITY_MARGIN
        );
    }

    @Override
    public void close() {
        if (createdInternally) {
            encoder.close();
        }
    }
}
