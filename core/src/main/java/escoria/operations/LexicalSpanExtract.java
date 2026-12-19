package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextExtract;
import escoria.toolkit.TextProcessing;

import java.util.HashSet;
import java.util.List;
import java.util.function.Consumer;

/**
 * Deterministic sentence-span extractor using lexical overlap with the question.
 */
public class LexicalSpanExtract extends Operation<TextExtract.Input, TextExtract.Result>
    implements TextExtract {

    public LexicalSpanExtract(Core core) {
        super(core);
    }

    @Override
    public TextExtract.Result execute(TextExtract.Input input, Consumer<TextExtract.Result> output) {
        String context = input.context() == null ? "" : input.context();
        List<String> questionTokens = TextProcessing.tokenize(input.question());
        List<String> sentences = TextProcessing.sentences(context);
        if (sentences.isEmpty() || questionTokens.isEmpty()) {
            return new TextExtract.Result("", -1, -1, 0.0, false);
        }

        var querySet = new HashSet<>(questionTokens);
        String bestSentence = "";
        double bestScore = 0.0;
        for (String sentence : sentences) {
            var sentTokens = new HashSet<>(TextProcessing.tokenize(sentence));
            int hits = 0;
            for (String q : querySet) {
                if (sentTokens.contains(q)) {
                    hits++;
                }
            }
            double score = (double) hits / querySet.size();
            if (score > bestScore) {
                bestScore = score;
                bestSentence = sentence;
            }
        }
        if (bestScore <= 0.0) {
            return new TextExtract.Result("", -1, -1, 0.0, false);
        }
        int start = context.indexOf(bestSentence);
        int end = start >= 0 ? start + bestSentence.length() : -1;
        return new TextExtract.Result(bestSentence, start, end, bestScore, true);
    }
}
