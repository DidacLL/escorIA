package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextClassify;
import escoria.toolkit.TextProcessing;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/** Classifies by the nearest nonempty example in TF-IDF space. */
public class NearestExampleClassifier extends Operation<TextClassify.Input, TextClassify.Result>
    implements TextClassify {

    public NearestExampleClassifier(Core core) {
        super(core);
    }

    @Override
    public TextClassify.Result execute(TextClassify.Input input, Consumer<TextClassify.Result> output) {
        var query = TextProcessing.termFrequencies(input.text());
        if (query.isEmpty() || input.examples() == null || input.examples().isEmpty()) {
            return new TextClassify.Result("", 0.0, true);
        }

        var examples = new ArrayList<Map<String, Integer>>(input.examples().size());
        var documentFrequency = new HashMap<String, Integer>();
        for (var example : input.examples()) {
            var terms = TextProcessing.termFrequencies(example.text());
            examples.add(terms);
            for (String term : terms.keySet()) {
                documentFrequency.merge(term, 1, Integer::sum);
            }
        }
        var weights = new HashMap<String, Double>();
        for (var entry : documentFrequency.entrySet()) {
            double inverseFrequency = 1.0 + Math.log((1.0 + examples.size()) / (1.0 + entry.getValue()));
            weights.put(entry.getKey(), inverseFrequency * inverseFrequency);
        }

        double queryNorm = normSquared(query, weights);
        String label = "";
        double best = 0.0;
        boolean tied = false;
        for (int i = 0; i < examples.size(); i++) {
            var terms = examples.get(i);
            double exampleNorm = normSquared(terms, weights);
            if (queryNorm == 0.0 || exampleNorm == 0.0) {
                continue;
            }

            double dot = 0.0;
            for (var term : query.entrySet()) {
                int count = terms.getOrDefault(term.getKey(), 0);
                if (count != 0) {
                    dot += (double) term.getValue() * count * weights.get(term.getKey());
                }
            }
            double score = Math.min(1.0, dot / Math.sqrt(queryNorm * exampleNorm));
            String candidate = input.examples().get(i).label();
            if (score > best + 1e-12) {
                label = candidate;
                best = score;
                tied = false;
            } else if (score > 0.0 && Math.abs(score - best) <= 1e-12 && !candidate.equals(label)) {
                tied = true;
            }
        }
        boolean abstained = best == 0.0 || tied;
        return new TextClassify.Result(abstained ? "" : label, best, abstained);
    }

    private static double normSquared(Map<String, Integer> terms, Map<String, Double> weights) {
        double norm = 0.0;
        for (var term : terms.entrySet()) {
            norm += (double) term.getValue() * term.getValue() * weights.getOrDefault(term.getKey(), 0.0);
        }
        return norm;
    }
}
