package escoria.routines.classification;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Routine;
import escoria.families.Classify;
import escoria.families.TextScoreMatrix;
import escoria.operations.similarity.LexicalScoreMatrix;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Consumer;

/** Lazy nearest-example classifier Routine aggregating lexical similarity per label by maximum score. */
@Describe(title = "Nearest Example Classify", value = "Classifies text by scoring lexical similarity against inline labeled examples and picking the nearest class.")
public class NearestExampleClassifyRoutine extends Routine<Classify.Input, Classify.Result> implements Classify {

    private static final double TIE_TOLERANCE = 1e-12;

    public NearestExampleClassifyRoutine(Core core) {
        super(core);
    }

    @Override
    protected Classify.Result execute(Classify.Input input, Consumer<Classify.Result> output) {
        Objects.requireNonNull(input, "input");
        var examples = input.examples();
        if (examples == null || examples.isEmpty()) {
            return new Classify.Result("", 0.0, true);
        }
        var exampleTexts = new ArrayList<String>(examples.size());
        for (var example : examples) {
            if (example == null || example.text() == null
                    || example.label() == null || example.label().isBlank()) {
                throw new IllegalArgumentException("Each example requires text and a nonblank label.");
            }
            exampleTexts.add(example.text());
        }
        if (input.text() == null || input.text().isBlank()) {
            return new Classify.Result("", 0.0, true);
        }

        // Score the input text against all examples in one batch, then retain the highest score per label.
        TextScoreMatrix.Result matrix = core.run(
            LexicalScoreMatrix.class,
            new TextScoreMatrix.Input(List.of(input.text()), exampleTexts)
        ).await();
        double[] row = matrix.scores()[0];

        var maxScoreByLabel = new TreeMap<String, Double>();
        for (int i = 0; i < examples.size(); i++) {
            maxScoreByLabel.merge(examples.get(i).label(), row[i], Math::max);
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
