package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextSummarize;
import escoria.toolkit.TextProcessing;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.function.Consumer;

/**
 * TF-IDF + position extractive summarizer that preserves original wording in document order.
 */
public class ExtractiveSummarize extends Operation<TextSummarize.Input, TextSummarize.Result>
    implements TextSummarize {

    public ExtractiveSummarize(Core core) {
        super(core);
    }

    @Override
    public TextSummarize.Result execute(TextSummarize.Input input, Consumer<TextSummarize.Result> output) {
        List<String> sentences = TextProcessing.sentences(input.text());
        if (sentences.isEmpty()) {
            return new TextSummarize.Result("");
        }
        int limit = input.maxSentences() > 0 ? Math.min(input.maxSentences(), sentences.size()) : Math.min(3, sentences.size());
        if (sentences.size() <= limit) {
            return new TextSummarize.Result(String.join(" ", sentences));
        }

        var termFreq = new HashMap<String, Integer>();
        var docFreq = new HashMap<String, Integer>();
        var sentTokens = new ArrayList<List<String>>(sentences.size());
        for (String sentence : sentences) {
            var tokens = TextProcessing.tokenize(sentence);
            sentTokens.add(tokens);
            var seen = new java.util.HashSet<String>();
            for (String token : tokens) {
                termFreq.merge(token, 1, Integer::sum);
                if (seen.add(token)) {
                    docFreq.merge(token, 1, Integer::sum);
                }
            }
        }

        record Scored(int index, double score) {}
        var scored = new ArrayList<Scored>(sentences.size());
        int n = sentences.size();
        for (int i = 0; i < n; i++) {
            var tokens = sentTokens.get(i);
            double sum = 0.0;
            for (String token : tokens) {
                double idf = Math.log(1.0 + (double) n / docFreq.getOrDefault(token, 1));
                sum += termFreq.getOrDefault(token, 1) * idf;
            }
            double avg = tokens.isEmpty() ? 0.0 : sum / tokens.size();
            double positionBoost = i == 0 ? 1.15 : 1.0;
            scored.add(new Scored(i, avg * positionBoost));
        }

        var selectedIndices = scored.stream()
            .sorted(Comparator.comparingDouble(Scored::score).reversed())
            .limit(limit)
            .map(Scored::index)
            .sorted()
            .toList();

        var summary = new StringBuilder();
        for (int idx : selectedIndices) {
            if (summary.length() > 0) {
                summary.append(' ');
            }
            summary.append(sentences.get(idx));
        }
        return new TextSummarize.Result(summary.toString());
    }
}
