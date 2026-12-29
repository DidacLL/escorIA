package escoria.routines.reference;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Routine;
import escoria.families.OptionResolve;
import escoria.families.TextScoreMatrix;
import escoria.operations.reference.OptionNames;
import escoria.operations.similarity.EditDistanceScoreMatrix;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Resolves a reference against option names and aliases using {@link EditDistanceScoreMatrix}
 * with parameterized similarity threshold and ambiguity margin.
 */
@Describe(title = "Fuzzy Option Resolve", advanced = true, value = "Picks the closest option by spelling similarity, reporting ambiguity when two options are too close.")
public class SimilarityOptionResolveRoutine extends Routine<OptionResolve.Input, OptionResolve.Result>
        implements OptionResolve {

    public static final double DEFAULT_MIN_SIMILARITY = 0.72;
    public static final double DEFAULT_AMBIGUITY_MARGIN = 0.05;

    private final double minSimilarity;
    private final double ambiguityMargin;

    public SimilarityOptionResolveRoutine(Core core) {
        this(core, DEFAULT_MIN_SIMILARITY, DEFAULT_AMBIGUITY_MARGIN);
    }

    public SimilarityOptionResolveRoutine(Core core, double minSimilarity, double ambiguityMargin) {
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
    protected Result execute(Input input, Consumer<Result> output) {
        Objects.requireNonNull(input, "input");
        if (OptionNames.normalize(input.reference()).isEmpty()
                || input.options() == null || input.options().isEmpty()) {
            return new Result(Status.UNRESOLVED, null, List.of());
        }

        // Flatten all option names and aliases into one batch so EditDistanceScoreMatrix normalizes
        // the reference once and scores every candidate in a single Operation Run.
        var candidateOptionIds = new ArrayList<String>();
        var candidateNames = new ArrayList<String>();
        for (var option : input.options()) {
            if (option == null) {
                continue;
            }
            for (String candidate : OptionNames.rawNames(option)) {
                candidateOptionIds.add(option.id());
                candidateNames.add(candidate);
            }
        }
        if (candidateNames.isEmpty()) {
            return new Result(Status.UNRESOLVED, null, List.of());
        }

        TextScoreMatrix.Result matrix = core.run(
            EditDistanceScoreMatrix.class,
            new TextScoreMatrix.Input(List.of(input.reference()), candidateNames)
        ).await();
        double[] row = matrix.scores()[0];

        var bestPerOption = new LinkedHashMap<String, Double>();
        for (int i = 0; i < candidateNames.size(); i++) {
            bestPerOption.merge(candidateOptionIds.get(i), row[i], Math::max);
        }
        return OptionNames.resolveByScore(bestPerOption, minSimilarity, ambiguityMargin);
    }
}
