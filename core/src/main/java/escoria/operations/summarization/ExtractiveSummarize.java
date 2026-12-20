package escoria.operations.summarization;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextSummarize;
import escoria.toolkit.TextProcessing;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** Assembles a summary from distinct sentences in the supplied text. */
public class ExtractiveSummarize extends Operation<TextSummarize.Input, TextSummarize.Result> implements TextSummarize {

    public ExtractiveSummarize(Core core) {
        super(core);
    }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        return new Result(summarize(input.text(), input.maxSentences()));
    }

    /** Selects distinct source sentences by recurring terms. The default is three sentences. */
    private static String summarize(String text, int maxSentences) {
        var distinctSentences = SummarySentences.distinct(text);
        var termSets = new ArrayList<Set<String>>();
        var sentenceFrequency = new HashMap<String, Integer>();
        for (String sentence : distinctSentences) {
            Set<String> terms = Set.copyOf(TextProcessing.tokenize(sentence));
            termSets.add(terms);
            for (String term : terms) {
                sentenceFrequency.merge(term, 1, Integer::sum);
            }
        }

        record Scored(int index, double score) {}
        var scored = new ArrayList<Scored>(distinctSentences.size());
        for (int i = 0; i < distinctSentences.size(); i++) {
            double score = termSets.get(i).stream().mapToInt(sentenceFrequency::get).average().orElse(0.0);
            scored.add(new Scored(i, score));
        }
        // Choose by coverage, then present the passages in their source order.
        int limit = SummarySentences.limit(maxSentences, distinctSentences.size());
        return scored.stream()
            .sorted(Comparator.comparingDouble(Scored::score).reversed().thenComparingInt(Scored::index))
            .limit(limit)
            .map(Scored::index)
            .sorted()
            .map(distinctSentences::get)
            .collect(Collectors.joining(" "));
    }
}
