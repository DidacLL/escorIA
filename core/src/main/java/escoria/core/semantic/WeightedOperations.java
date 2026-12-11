package escoria.core.semantic;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.semantic.ChoiceResult;
import escoria.callable.semantic.EvidenceVerdict;
import escoria.callable.semantic.NumericJudgmentRequest;
import escoria.callable.semantic.RankedResult;
import escoria.callable.semantic.Score;
import escoria.callable.semantic.ScoredId;
import escoria.callable.semantic.WeightedSelectionRequest;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;

/** Explicit numerical criteria, independent of textual relevance or inference. */
public final class WeightedOperations {
    private WeightedOperations() {}

    private static List<ScoredId> rank(WeightedSelectionRequest input) {
        var weights = input.weights();
        if (weights.isEmpty() || weights.values().stream().allMatch(w -> w == 0)) {
            throw new IllegalArgumentException("At least one nonzero weight is required");
        }
        var keys = weights.keySet().stream().sorted().toList();
        for (var key : keys) {
            if (key.isBlank() || !Double.isFinite(weights.get(key))) {
                throw new IllegalArgumentException("Invalid weight for attribute " + key);
            }
        }
        var ids = new HashSet<String>();
        var scored = new ArrayList<ScoredId>();
        for (var candidate : input.candidates()) {
            if (candidate.id().isBlank() || !ids.add(candidate.id())) {
                throw new IllegalArgumentException("Blank or repeated candidate ID: " + candidate.id());
            }
            double sum = 0;
            for (var key : keys) {
                var value = candidate.attributes().get(key);
                if (value == null || !Double.isFinite(value)) {
                    throw new IllegalArgumentException("Missing or nonfinite attribute " + key + " for " + candidate.id());
                }
                sum += weights.get(key) * value;
            }
            if (!Double.isFinite(sum)) throw new IllegalArgumentException("Nonfinite weighted score for " + candidate.id());
            scored.add(new ScoredId(candidate.id(), new Score("weighted-sum", sum == 0 ? 0 : sum)));
        }
        scored.sort(Comparator.comparingDouble((ScoredId item) -> item.score().value()).reversed());
        return scored;
    }

    public static final class Rank extends Operation<WeightedSelectionRequest, RankedResult> {
        public Rank(RuntimeBindings bindings) { super(bindings); }
        @Override protected RankedResult execute(WeightedSelectionRequest input) {
            return new RankedResult(rank(input));
        }
    }

    public static final class Choose extends Operation<WeightedSelectionRequest, ChoiceResult> {
        public Choose(RuntimeBindings bindings) { super(bindings); }
        @Override protected ChoiceResult execute(WeightedSelectionRequest input) {
            var ranked = rank(input);
            if (ranked.isEmpty() || (ranked.size() > 1 && ranked.get(0).score().value() == ranked.get(1).score().value())) {
                return new ChoiceResult(Optional.empty());
            }
            return new ChoiceResult(Optional.of(ranked.getFirst().id()));
        }
    }

    public static final class JudgeBounds extends Operation<NumericJudgmentRequest, EvidenceVerdict> {
        public JudgeBounds(RuntimeBindings bindings) { super(bindings); }
        @Override protected EvidenceVerdict execute(NumericJudgmentRequest input) {
            if (input.bounds().isEmpty()) throw new IllegalArgumentException("Expected at least one numerical bound");
            input.observations().forEach((key, value) -> {
                if (key.isBlank() || !Double.isFinite(value)) throw new IllegalArgumentException("Invalid observation: " + key);
            });
            boolean missing = false, violation = false;
            for (var entry : input.bounds().entrySet()) {
                var bound = entry.getValue();
                var min = bound.minimum();
                var max = bound.maximum();
                if (entry.getKey().isBlank() || (min.isEmpty() && max.isEmpty())
                        || min.filter(v -> !Double.isFinite(v)).isPresent()
                        || max.filter(v -> !Double.isFinite(v)).isPresent()
                        || (min.isPresent() && max.isPresent() && min.get() > max.get())) {
                    throw new IllegalArgumentException("Invalid numerical bounds for " + entry.getKey());
                }
                var value = input.observations().get(entry.getKey());
                if (value == null) missing = true;
                else if (min.filter(v -> value < v).isPresent() || max.filter(v -> value > v).isPresent()) violation = true;
            }
            if (violation) return EvidenceVerdict.CONTRADICTED;
            return missing ? EvidenceVerdict.UNDETERMINED : EvidenceVerdict.SUPPORTED;
        }
    }
}
