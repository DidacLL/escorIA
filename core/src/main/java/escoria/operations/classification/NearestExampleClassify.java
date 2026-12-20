package escoria.operations.classification;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.Classify;
import escoria.families.TextSimilarity;
import escoria.operations.similarity.LexicalSimilarity;

import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Consumer;

/** Lazy nearest-example classifier aggregating lexical similarity per label by maximum score. */
public class NearestExampleClassify extends Operation<Classify.Input, Classify.Result> implements Classify {

    private static final double TIE_TOLERANCE = 1e-12;

    public NearestExampleClassify(Core core) {
        super(core);
    }

    @Override
    public Classify.Result execute(Classify.Input input, Consumer<Classify.Result> output) {
        Objects.requireNonNull(input, "input");
        var examples = input.examples();
        if (examples == null || examples.isEmpty()) {
            return new Classify.Result("", 0.0, true);
        }
        for (var example : examples) {
            if (example == null || example.text() == null
                    || example.label() == null || example.label().isBlank()) {
                throw new IllegalArgumentException("Each example requires text and a nonblank label.");
            }
        }
        if (input.text() == null || input.text().isBlank()) {
            return new Classify.Result("", 0.0, true);
        }

        var similarity = new LexicalSimilarity(core);
        var maxScoreByLabel = new TreeMap<String, Double>();
        for (var example : examples) {
            double score = similarity.execute(
                    new TextSimilarity.Input(input.text(), example.text()), ignored -> {}).score();
            maxScoreByLabel.merge(example.label(), score, Math::max);
        }

        String bestLabel = "";
        double bestScore = 0.0;
        for (var entry : maxScoreByLabel.entrySet()) {
            if (entry.getValue() > bestScore) {
                bestScore = entry.getValue();
                bestLabel = entry.getKey();
            }
        }
        if (bestScore <= 0.0) {
            return new Classify.Result("", 0.0, true);
        }

        int tiedCount = 0;
        for (double score : maxScoreByLabel.values()) {
            if (bestScore - score <= TIE_TOLERANCE) {
                tiedCount++;
                if (tiedCount > 1) {
                    return new Classify.Result("", 0.0, true);
                }
            }
        }
        return new Classify.Result(bestLabel, Math.max(0.0, Math.min(1.0, bestScore)), false);
    }
}
