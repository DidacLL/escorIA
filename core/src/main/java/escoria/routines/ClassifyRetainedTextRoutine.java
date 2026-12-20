package escoria.routines;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.core.Routine;
import escoria.families.TextClassify;
import escoria.operations.classification.NaiveBayesClassifier;
import escoria.toolkit.ExampleStore;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Objects;
import java.util.function.Consumer;

/** Classifies text with the labeled examples the owner retained in a local store. */
public class ClassifyRetainedTextRoutine
    extends Routine<ClassifyRetainedTextRoutine.Input, TextClassify.Result> {

    private final Class<? extends Operation<TextClassify.Input, TextClassify.Result>> classifier;

    /** The store is the owner's named collection of labeled examples. */
    public record Input(String text, String storeName) {}

    public ClassifyRetainedTextRoutine(Core core) {
        this(core, NaiveBayesClassifier.class);
    }

    /** Supplies the classification Operation while reusing the retained-example step. */
    public ClassifyRetainedTextRoutine(
        Core core, Class<? extends Operation<TextClassify.Input, TextClassify.Result>> classifier
    ) {
        super(core);
        this.classifier = Objects.requireNonNull(classifier);
    }

    @Override
    public TextClassify.Result execute(Input input, Consumer<TextClassify.Result> output) {
        try {
            var examples = ExampleStore.load(input.storeName());
            var classification = new TextClassify.Input(input.text(), examples);
            return core.run(classifier, classification).await();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
