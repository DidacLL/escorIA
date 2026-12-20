package escoria.operations.similarity;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.families.TextSimilarity;
import java.util.function.Consumer;

/** Normalized equality: one for equal texts, zero otherwise. */
@Describe(title = "Exact Normalized Similarity", value = "Checks whether two texts are identical after case, diacritic, and whitespace normalization.")
public class ExactNormalizedSimilarity extends Operation<TextSimilarity.Input, TextSimilarity.Result>
    implements TextSimilarity {

    public ExactNormalizedSimilarity(Core core) {
        super(core);
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        return new Result(SimilarityText.normalize(input.left())
            .equals(SimilarityText.normalize(input.right())) ? 1.0 : 0.0);
    }
}
