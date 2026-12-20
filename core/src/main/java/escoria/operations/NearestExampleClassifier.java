package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextClassify;
import escoria.toolkit.TextClassification;

import java.util.function.Consumer;

/** Classifies text by similarity to its closest labeled example. */
public class NearestExampleClassifier extends Operation<TextClassify.Input, TextClassify.Result> implements TextClassify {

    public NearestExampleClassifier(Core core) {
        super(core);
    }

    @Override
    public TextClassify.Result execute(TextClassify.Input input, Consumer<TextClassify.Result> output) {
        return TextClassification.nearestExample(input.text(), input.examples());
    }
}
