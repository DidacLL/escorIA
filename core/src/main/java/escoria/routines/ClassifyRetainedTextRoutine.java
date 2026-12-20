package escoria.routines;

import escoria.core.Core;
import escoria.core.Routine;
import escoria.families.TextClassify;
import escoria.operations.NaiveBayesClassifier;
import escoria.toolkit.ExampleStore;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.function.Consumer;

/** Classifies text with the labeled examples the owner retained in a local store. */
public class ClassifyRetainedTextRoutine
    extends Routine<ClassifyRetainedTextRoutine.Input, TextClassify.Result> {

    public record Input(String text, String storeName) {}

    public ClassifyRetainedTextRoutine(Core core) {
        super(core);
    }

    @Override
    public TextClassify.Result execute(Input input, Consumer<TextClassify.Result> output) {
        try {
            var examples = ExampleStore.load(input.storeName());
            return core.run(NaiveBayesClassifier.class, new TextClassify.Input(input.text(), examples)).await();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
