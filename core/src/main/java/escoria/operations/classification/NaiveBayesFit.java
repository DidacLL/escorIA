package escoria.operations.classification;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.protocol.InputHint;
import escoria.core.Operation;
import escoria.toolkit.ComputationalStateStore;
import escoria.toolkit.TextProcessing;

import java.io.IOException;
import java.io.Serializable;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

/** Fits a multinomial naive Bayes model for subsequent classification. */
@Describe(title = "Fit Naive Bayes", advanced = true, value = "Learns to categorize text from labeled examples and saves the model for fast reuse.")
public class NaiveBayesFit extends Operation<NaiveBayesFit.Input, NaiveBayesFit.FittedModel> {
    public record LabeledText(String text, String label) {}
    @Describe("Model name and labeled text examples used to train Multinomial Naive Bayes.")
    public record Input(
        @Describe(value = "Unique name for the stored classifier model.", inputHint = InputHint.SHORT_TEXT) String modelName,
        @Describe("Labeled training examples (text and class label).") List<LabeledText> examples
    ) {}
    public record FittedModel(String name, int exampleCount, List<String> labels) {}

    public record ClassStatistics(double prior, int exampleCount, long tokenCount,
                                  Map<String, Long> termCounts) implements Serializable {}
    public record Model(int exampleCount, int vocabularySize,
                        Map<String, ClassStatistics> classes) implements Serializable {}

    public static final String KIND = "naive-bayes";
    public static final ComputationalStateStore.Metadata METADATA =
            new ComputationalStateStore.Metadata("multinomial-naive-bayes-v1", null, null);

    public NaiveBayesFit(Core core) { super(core); }

    /** Computes the sufficient statistics used by the existing classifier. */
    public static Model fit(List<LabeledText> examples) {
        if (examples == null || examples.isEmpty()) {
            throw new IllegalArgumentException("Labeled examples are required.");
        }
        var examplesPerLabel = new TreeMap<String, Integer>();
        var tokensPerLabel = new HashMap<String, Long>();
        var termCountsPerLabel = new HashMap<String, Map<String, Long>>();
        var vocabulary = new HashSet<String>();

        // Accumulate per-class document counts, token totals, term frequencies, and global vocabulary.
        for (var example : examples) {
            if (example == null || example.text() == null
                    || example.label() == null || example.label().isBlank()) {
                throw new IllegalArgumentException("Each example requires text and a nonblank label.");
            }
            String label = example.label();
            examplesPerLabel.merge(label, 1, Integer::sum);
            var termCounts = termCountsPerLabel.computeIfAbsent(label, k -> new HashMap<>());
            for (String token : TextProcessing.tokenize(example.text())) {
                vocabulary.add(token);
                termCounts.merge(token, 1L, Long::sum);
                tokensPerLabel.merge(label, 1L, Long::sum);
            }
        }

        var classes = new TreeMap<String, ClassStatistics>();
        for (var entry : examplesPerLabel.entrySet()) {
            String label = entry.getKey();
            classes.put(label, new ClassStatistics((double) entry.getValue() / examples.size(),
                    entry.getValue(), tokensPerLabel.getOrDefault(label, 0L),
                    termCountsPerLabel.get(label)));
        }
        return new Model(examples.size(), vocabulary.size(), classes);
    }

    @Override
    protected FittedModel execute(Input input, Consumer<FittedModel> output) {
        if (input == null) throw new IllegalArgumentException("Model input is required.");
        Model model = fit(input.examples());
        try {
            ComputationalStateStore.forApplicationRoot(core.getRoot()).save(KIND, input.modelName(), METADATA, model);
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot retain classifier " + input.modelName(), failure);
        }
        return new FittedModel(input.modelName(), model.exampleCount(),
                new ArrayList<>(model.classes().keySet()));
    }
}
