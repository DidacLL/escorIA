package escoria.operations.summarization;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextSummarize;
import escoria.toolkit.TextProcessing;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** Selects source sentences that add the most previously uncovered terms. */
public class CoverageSummarize extends Operation<TextSummarize.Input, TextSummarize.Result> implements TextSummarize {

    public CoverageSummarize(Core core) {
        super(core);
    }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        var sentences = SummarySentences.distinct(input.text());
        var termsBySentence = new ArrayList<Set<String>>(sentences.size());
        var frequency = new HashMap<String, Integer>();
        for (String sentence : sentences) {
            var terms = new LinkedHashSet<>(TextProcessing.tokenize(sentence));
            termsBySentence.add(terms);
            for (String term : terms) {
                frequency.merge(term, 1, Integer::sum);
            }
        }

        int limit = SummarySentences.limit(input.maxSentences(), sentences.size());
        var chosen = new ArrayList<Integer>(limit);
        var covered = new HashSet<String>();
        var taken = new boolean[sentences.size()];
        for (int step = 0; step < limit; step++) {
            int bestIndex = -1;
            double bestGain = -1.0;
            for (int index = 0; index < sentences.size(); index++) {
                if (taken[index]) {
                    continue;
                }
                double gain = gain(termsBySentence.get(index), covered, frequency);
                if (gain > bestGain) {
                    bestIndex = index;
                    bestGain = gain;
                }
            }
            if (bestGain == 0.0 && !chosen.isEmpty()) {
                break;
            }
            taken[bestIndex] = true;
            chosen.add(bestIndex);
            covered.addAll(termsBySentence.get(bestIndex));
        }

        chosen.sort(Integer::compareTo);
        return new Result(chosen.stream().map(sentences::get).collect(Collectors.joining(" ")));
    }

    private static double gain(Set<String> terms, Set<String> covered, Map<String, Integer> frequency) {
        double gain = 0.0;
        for (String term : terms) {
            if (!covered.contains(term)) {
                // Repeated terms matter, with diminishing returns for very common words.
                gain += 1.0 + Math.log(frequency.get(term));
            }
        }
        return gain;
    }
}
