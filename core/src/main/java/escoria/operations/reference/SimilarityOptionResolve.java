package escoria.operations.reference;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.OptionResolve;
import escoria.families.TextSimilarity;
import escoria.operations.similarity.EditDistanceSimilarity;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Resolves a reference against option names and aliases using {@link EditDistanceSimilarity}
 * with parameterized similarity threshold and ambiguity margin.
 */
public class SimilarityOptionResolve extends Operation<OptionResolve.Input, OptionResolve.Result>
        implements OptionResolve {

    public static final double DEFAULT_MIN_SIMILARITY = 0.72;
    public static final double DEFAULT_AMBIGUITY_MARGIN = 0.05;

    private final double minSimilarity;
    private final double ambiguityMargin;

    public SimilarityOptionResolve(Core core) {
        this(core, DEFAULT_MIN_SIMILARITY, DEFAULT_AMBIGUITY_MARGIN);
    }

    public SimilarityOptionResolve(Core core, double minSimilarity, double ambiguityMargin) {
        super(core);
        if (!Double.isFinite(minSimilarity) || minSimilarity < 0.0 || minSimilarity > 1.0) {
            throw new IllegalArgumentException("minSimilarity must be in [0.0, 1.0].");
        }
        if (!Double.isFinite(ambiguityMargin) || ambiguityMargin < 0.0 || ambiguityMargin > 1.0) {
            throw new IllegalArgumentException("ambiguityMargin must be in [0.0, 1.0].");
        }
        this.minSimilarity = minSimilarity;
        this.ambiguityMargin = ambiguityMargin;
    }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        Objects.requireNonNull(input, "input");
        if (OptionNames.normalize(input.reference()).isEmpty()
                || input.options() == null || input.options().isEmpty()) {
            return new Result(Status.UNRESOLVED, null, List.of());
        }
        var similarity = new EditDistanceSimilarity(core);
        var bestPerOption = new LinkedHashMap<String, Double>();
        for (var option : input.options()) {
            if (option == null) {
                continue;
            }
            for (String candidate : OptionNames.rawNames(option)) {
                double score = similarity.execute(
                    new TextSimilarity.Input(input.reference(), candidate), ignored -> {}).score();
                bestPerOption.merge(option.id(), score, Math::max);
            }
        }
        return OptionNames.resolveByScore(bestPerOption, minSimilarity, ambiguityMargin);
    }
}
