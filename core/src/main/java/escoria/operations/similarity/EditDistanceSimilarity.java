package escoria.operations.similarity;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.families.TextSimilarity;
import java.util.function.Consumer;
import escoria.toolkit.TextProcessing;

/** Levenshtein similarity over normalized UTF-16 code units. */
@Describe(title = "Edit-Distance Similarity", advanced = true, value = "Scores how similar two texts are (0 to 1) based on how few character edits turn one into the other.")
public class EditDistanceSimilarity extends Operation<TextSimilarity.Input, TextSimilarity.Result>
    implements TextSimilarity {

    public EditDistanceSimilarity(Core core) {
        super(core);
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        String left = SimilarityText.normalize(input.left());
        String right = SimilarityText.normalize(input.right());
        if (left.equals(right)) {
            return new Result(1.0);
        }
        int length = Math.max(left.length(), right.length());
        // The existing two-row algorithm allocates according to the second argument.
        int distance = left.length() >= right.length()
            ? TextProcessing.levenshtein(left, right)
            : TextProcessing.levenshtein(right, left);
        return new Result(1.0 - (double) distance / length);
    }
}
