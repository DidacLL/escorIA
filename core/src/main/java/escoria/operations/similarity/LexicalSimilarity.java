package escoria.operations.similarity;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.families.TextSimilarity;
import java.util.function.Consumer;
import escoria.toolkit.TextProcessing;
import java.util.HashSet;

/** Jaccard similarity over distinct normalized alphanumeric tokens. */
@Describe(title = "Lexical Similarity", advanced = true, value = "Scores how similar two texts are (0 to 1) based on the words they have in common.")
public class LexicalSimilarity extends Operation<TextSimilarity.Input, TextSimilarity.Result>
    implements TextSimilarity {

    public LexicalSimilarity(Core core) {
        super(core);
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        String left = SimilarityText.normalize(input.left());
        String right = SimilarityText.normalize(input.right());
        if (left.equals(right)) {
            return new Result(1.0);
        }
        var a = new HashSet<>(TextProcessing.tokenize(left));
        var b = new HashSet<>(TextProcessing.tokenize(right));
        if (a.isEmpty() || b.isEmpty()) {
            return new Result(0.0);
        }
        int intersection = 0;
        for (String token : a) {
            if (b.contains(token)) {
                intersection++;
            }
        }
        return new Result((double) intersection / ((long) a.size() + b.size() - intersection));
    }
}
