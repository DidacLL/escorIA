package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextClassify;
import escoria.toolkit.TextClassification;

import java.util.function.Consumer;

/** Classifies text using the word frequencies of each label. */
public class NaiveBayesClassifier extends Operation<TextClassify.Input, TextClassify.Result> implements TextClassify {

    public NaiveBayesClassifier(Core core) {
        super(core);
    }

    @Override
    public TextClassify.Result execute(TextClassify.Input input, Consumer<TextClassify.Result> output) {
        return TextClassification.naiveBayes(input.text(), input.examples());
    }
}
