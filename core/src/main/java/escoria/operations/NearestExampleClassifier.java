package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextClassify;
import escoria.toolkit.TextProcessing;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * TF-IDF cosine nearest-example classifier using retained and/or inline labeled examples.
 */
public class NearestExampleClassifier extends Operation<TextClassify.Input, TextClassify.Result>
    implements TextClassify {

    private static final double ABSTAIN_THRESHOLD = 0.08;

    public NearestExampleClassifier(Core core) {
        super(core);
    }

    @Override
    public TextClassify.Result execute(TextClassify.Input input, Consumer<TextClassify.Result> output) {
        List<TextClassify.Example> examples = collectExamples(input);
        if (examples.isEmpty()) {
            return new TextClassify.Result("", 0.0, true);
        }

        var docFreq = new HashMap<String, Integer>();
        var exampleTfs = new ArrayList<Map<String, Integer>>(examples.size());
        for (var ex : examples) {
            var tf = TextProcessing.termFrequencies(ex.text());
            exampleTfs.add(tf);
            for (String term : tf.keySet()) {
                docFreq.merge(term, 1, Integer::sum);
            }
        }
        Map<String, Integer> queryTf = TextProcessing.termFrequencies(input.text());
        int n = examples.size() + 1;

        String bestLabel = "";
        double bestScore = 0.0;
        for (int i = 0; i < examples.size(); i++) {
            double sim = tfidfCosine(queryTf, exampleTfs.get(i), docFreq, n);
            if (sim > bestScore) {
                bestScore = sim;
                bestLabel = examples.get(i).label();
            }
        }
        boolean abstained = bestScore < ABSTAIN_THRESHOLD;
        return new TextClassify.Result(abstained ? "" : bestLabel, bestScore, abstained);
    }

    static List<TextClassify.Example> collectExamples(TextClassify.Input input) {
        var all = new ArrayList<TextClassify.Example>();
        try {
            all.addAll(TrainingExamples.loadExamples(input.storeName()));
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        if (input.inlineExamples() != null) {
            all.addAll(input.inlineExamples());
        }
        return all;
    }

    private static double tfidfCosine(
        Map<String, Integer> a, Map<String, Integer> b, Map<String, Integer> df, int n
    ) {
        double dot = 0.0, normA = 0.0, normB = 0.0;
        for (var e : a.entrySet()) {
            double idf = Math.log(1.0 + (double) n / (1 + df.getOrDefault(e.getKey(), 0)));
            double wa = e.getValue() * idf;
            normA += wa * wa;
            int bf = b.getOrDefault(e.getKey(), 0);
            if (bf > 0) {
                dot += wa * (bf * idf);
            }
        }
        for (var e : b.entrySet()) {
            double idf = Math.log(1.0 + (double) n / (1 + df.getOrDefault(e.getKey(), 0)));
            double wb = e.getValue() * idf;
            normB += wb * wb;
        }
        double denom = Math.sqrt(normA) * Math.sqrt(normB);
        return denom == 0.0 ? 0.0 : dot / denom;
    }
}
