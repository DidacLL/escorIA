package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextSummarize;
import escoria.toolkit.TextProcessing;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** Selects nonduplicate source sentences using coverage of recurring terms. */
public class ExtractiveSummarize extends Operation<TextSummarize.Input, TextSummarize.Result>
    implements TextSummarize {

    public ExtractiveSummarize(Core core) {
        super(core);
    }

    @Override
    public TextSummarize.Result execute(TextSummarize.Input input, Consumer<TextSummarize.Result> output) {
        var sentences = new ArrayList<String>();
        var termSets = new ArrayList<Set<String>>();
        var seen = new HashSet<String>();
        var sentenceFrequency = new HashMap<String, Integer>();
        for (String sentence : TextProcessing.sentences(input.text())) {
            if (!seen.add(TextProcessing.normalize(sentence))) {
                continue;
            }
            Set<String> terms = Set.copyOf(TextProcessing.tokenize(sentence));
            sentences.add(sentence);
            termSets.add(terms);
            for (String term : terms) {
                sentenceFrequency.merge(term, 1, Integer::sum);
            }
        }

        record Scored(int index, double score) {}
        var scored = new ArrayList<Scored>(sentences.size());
        for (int i = 0; i < sentences.size(); i++) {
            double score = termSets.get(i).stream().mapToInt(sentenceFrequency::get).average().orElse(0.0);
            scored.add(new Scored(i, score));
        }
        int limit = input.maxSentences() > 0 ? input.maxSentences() : 3;
        String summary = scored.stream()
            .sorted(Comparator.comparingDouble(Scored::score).reversed().thenComparingInt(Scored::index))
            .limit(limit)
            .map(Scored::index)
            .sorted()
            .map(sentences::get)
            .collect(Collectors.joining(" "));
        return new TextSummarize.Result(summary);
    }
}
