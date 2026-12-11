package escoria.core;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.learning.AllocationRequest;
import escoria.callable.learning.AllocationResult;
import escoria.callable.learning.Classification;
import escoria.callable.learning.ClassifyExamples;
import escoria.callable.learning.ClassifyExamplesRequest;
import escoria.callable.learning.ClassifyNbRequest;
import escoria.callable.learning.Correspondences;
import escoria.callable.learning.Estimate;
import escoria.callable.learning.FitNbRequest;
import escoria.callable.learning.MatchKeysRequest;
import escoria.callable.learning.MeanState;
import escoria.callable.learning.NbModel;
import escoria.callable.learning.Observations;
import escoria.callable.learning.UpdateMeanRequest;
import escoria.callable.learning.WeightedMatch;
import escoria.callable.learning.WeightedMatchRequest;
import escoria.callable.semantic.ChoiceResult;
import escoria.callable.semantic.NumericChoiceRequest;
import escoria.core.learning.Allocation;
import escoria.core.learning.Classifiers;
import escoria.core.learning.Estimates;
import escoria.core.learning.Matches;

import java.util.List;
import java.util.function.Function;

final class LearningOperations {
    private static final String NEAREST = "classify.examples.nearest";
    private static final String NAIVE_BAYES = "classify.nb";
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    private LearningOperations() {}

    static void register(Operations operations, RuntimeBindings bindings, Settings settings) {
        settings.register(NEAREST, "classify-examples-nearest.json",
                JSON.objectNode().put("minimum", 0).put("margin", 0), false,
                saved -> thresholds(saved, 1, "minimum", "margin"));
        settings.register(NAIVE_BAYES, "classify-nb.json",
                JSON.objectNode().put("minimumLogLead", 0), false,
                saved -> thresholds(saved, Double.MAX_VALUE, "minimumLogLead"));

        operations.register(new Operations.Entry<>(NEAREST, "Classify by nearest example",
                "Select a label by its best lexical example subject to the configured minimum and margin.",
                ClassifyExamplesRequest.class, Classification.class, new ExampleClassifier(bindings, input -> {
                    var values = configuration(settings, NEAREST);
                    return Classifiers.nearest(input, values.get("minimum").doubleValue(),
                            values.get("margin").doubleValue());
                })));
        operations.register(new Operations.Entry<>("classify.examples.nb", "Classify examples with naive Bayes",
                "Fit lexical term counts from the supplied examples, then classify against the fitted counts.",
                ClassifyExamplesRequest.class, Classification.class, new ExampleClassifier(bindings,
                        input -> Classifiers.naiveBayes(input, minimumLogLead(settings)))));
        operations.register(bindings, "classify.nb.fit", "Fit naive Bayes counts",
                "Return reusable document and term counts from the supplied labeled examples.",
                FitNbRequest.class, NbModel.class, Classifiers::fit);
        operations.register(bindings, "classify.nb.fitted", "Classify with fitted counts",
                "Classify using supplied multinomial naive Bayes counts without rereading the examples.",
                ClassifyNbRequest.class, Classification.class,
                input -> Classifiers.predict(input, minimumLogLead(settings)));

        operations.register(bindings, "choose.quantity.extreme", "Choose by measured quantity",
                "Resolve the unique minimum or maximum among comparable supplied quantities.",
                NumericChoiceRequest.class, ChoiceResult.class, Estimates::extreme);
        operations.register(bindings, "estimate.mean", "Sample mean", "Compute the arithmetic mean of the sample.",
                Observations.class, Estimate.class, Estimates::mean);
        operations.register(bindings, "estimate.median", "Sample median", "Compute the median of the sample.",
                Observations.class, Estimate.class, Estimates::median);
        operations.register(bindings, "estimate.mean.update", "Update mean statistics",
                "Add a batch of observations to the supplied exact sum and sample count.",
                UpdateMeanRequest.class, MeanState.class, Estimates::update);
        operations.register(bindings, "estimate.mean.prepared", "Mean from prepared statistics",
                "Compute the mean from the supplied sum and count.",
                MeanState.class, Estimate.class, Estimates::prepared);

        operations.register(bindings, "match.keys", "Match by exact keys",
                "Pair items when the same key appears exactly once on each side.",
                MatchKeysRequest.class, Correspondences.class, Matches::keys);
        operations.register(bindings, "match.weighted", "Maximum-weight correspondence",
                "Select one-to-one pairs maximizing the total weight of the supplied evidence.",
                WeightedMatchRequest.class, WeightedMatch.class, Matches::weighted);
        operations.register(bindings, "allocate.feasible.search", "Find a feasible allocation",
                "Search for a complete eligible placement within destination capacities and the supplied budgets.",
                AllocationRequest.class, AllocationResult.class, Allocation::search);
    }

    private static double minimumLogLead(Settings settings) {
        return configuration(settings, NAIVE_BAYES).get("minimumLogLead").doubleValue();
    }

    private static JsonNode configuration(Settings settings, String group) {
        var description = settings.get(JSON.objectNode().put("group", group));
        var effective = description.path("effective");
        if (!effective.isObject()) {
            throw new IllegalArgumentException("Invalid " + group + " settings: " + description.path("problems"));
        }
        return effective;
    }

    private static Settings.Assessment thresholds(JsonNode saved, double maximum, String... names) {
        if (!saved.isObject()) {
            return new Settings.Assessment(JSON.nullNode(), List.of("Expected an object with classifier thresholds"));
        }
        var effective = JSON.objectNode();
        for (String name : names) {
            var value = saved.path(name);
            double number = value.asDouble(Double.NaN);
            if (!value.isNumber() || !Double.isFinite(number) || number < 0 || number > maximum) {
                String range = maximum == 1 ? " between zero and one" : " greater than or equal to zero";
                return new Settings.Assessment(JSON.nullNode(), List.of("Expected a finite " + name + range));
            }
            effective.set(name, value);
        }
        return new Settings.Assessment(effective, List.of());
    }

    private static final class ExampleClassifier extends Operation<ClassifyExamplesRequest, Classification>
            implements ClassifyExamples {
        private final Function<ClassifyExamplesRequest, Classification> classify;

        ExampleClassifier(RuntimeBindings bindings, Function<ClassifyExamplesRequest, Classification> classify) {
            super(bindings);
            this.classify = classify;
        }

        @Override
        protected Classification execute(ClassifyExamplesRequest input) {
            return classify.apply(input);
        }
    }
}
