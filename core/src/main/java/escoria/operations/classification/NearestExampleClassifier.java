package escoria.operations.classification;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextClassify;
import escoria.toolkit.TextProcessing;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Classifies text by similarity to its closest labeled example. */
public class NearestExampleClassifier extends Operation<TextClassify.Input, TextClassify.Result> implements TextClassify {

    private static final double TIE_TOLERANCE = 1e-12;

    public NearestExampleClassifier(Core core) {
        super(core);
    }

    @Override
    public TextClassify.Result execute(TextClassify.Input input, Consumer<TextClassify.Result> output) {
        return classify(input.text(), input.examples());
    }

    private static TextClassify.Result classify(String text, List<TextClassify.Example> labeledExamples) {
        var query = TextProcessing.termFrequencies(text);
        if (query.isEmpty() || labeledExamples == null || labeledExamples.isEmpty()) {
            return new TextClassify.Result("", 0.0, true);
        }

        var examples = new ArrayList<Map<String, Integer>>(labeledExamples.size());
        var documentFrequency = new HashMap<String, Integer>();
        for (var example : labeledExamples) {
            var terms = TextProcessing.termFrequencies(example.text());
            examples.add(terms);
            for (String term : terms.keySet()) {
                documentFrequency.merge(term, 1, Integer::sum);
            }
        }
        // Both sides of the cosine comparison are weighted by IDF, so each product uses IDF squared.
        var weights = new HashMap<String, Double>();
        for (var entry : documentFrequency.entrySet()) {
            double inverseFrequency = 1.0 + Math.log((1.0 + examples.size()) / (1.0 + entry.getValue()));
            weights.put(entry.getKey(), inverseFrequency * inverseFrequency);
        }

        double queryNorm = normSquared(query, weights);
        if (queryNorm == 0.0) {
            return new TextClassify.Result("", 0.0, true);
        }
        String label = "";
        double best = 0.0;
        boolean tied = false;
        for (int i = 0; i < examples.size(); i++) {
            var terms = examples.get(i);
            double exampleNorm = normSquared(terms, weights);
            if (exampleNorm == 0.0) {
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
            String candidate = labeledExamples.get(i).label();
            if (score > best + TIE_TOLERANCE) {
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
