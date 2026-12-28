package escoria.operations.classification;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.families.Classify;

import java.util.Objects;
import java.util.function.Consumer;

/** Fits a multinomial naive Bayes model inline and classifies the input text. */
@Describe(title = "Naive Bayes Classify", category = "Organize & Compare", value = "Learns categories from the given examples on the spot and assigns the best category to the text.")
public class InlineNaiveBayesClassify extends Operation<Classify.Input, Classify.Result> implements Classify {

    public InlineNaiveBayesClassify(Core core) {
        super(core);
    }

    @Override
    protected Classify.Result execute(Classify.Input input, Consumer<Classify.Result> output) {
        Objects.requireNonNull(input, "input");
        var examples = input.examples();
        if (examples == null || examples.isEmpty()) {
            return new Classify.Result("", 0.0, true);
        }
        NaiveBayesFit.Model model = NaiveBayesFit.fit(examples);
        var result = FittedNaiveBayesClassify.classify(model, input.text());
        return new Classify.Result(result.label(), result.score(), result.abstained());
    }
}
