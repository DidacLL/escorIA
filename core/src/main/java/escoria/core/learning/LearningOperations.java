package escoria.core.learning;

import com.fasterxml.jackson.databind.JsonNode;
import escoria.callable.RuntimeBindings;
import escoria.callable.learning.AllocationRequest;
import escoria.callable.learning.AllocationResult;
import escoria.callable.learning.Classification;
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
import escoria.core.Operations;
import escoria.core.PlanDSettings;
import escoria.core.Settings;

import java.util.Objects;
import java.util.function.Consumer;

/** Registrar for Plan D learning and structural Operations. */
public final class LearningOperations {
    private LearningOperations() {}

    public static void register(
            Consumer<Operations.Entry<?, ?>> register,
            RuntimeBindings bindings,
            Settings settings) {
        Objects.requireNonNull(register, "register");
        Objects.requireNonNull(bindings, "bindings");
        Objects.requireNonNull(settings, "settings");

        NearestConfig nearestConfig = readNearestConfig(settings.effective(PlanDSettings.CLASSIFY_EXAMPLES_NEAREST));
        NbConfig nbConfig = readNbConfig(settings.effective(PlanDSettings.CLASSIFY_NB));

        register.accept(new Operations.Entry<>(
                "classify.examples.nearest",
                "Nearest lexical example classifier",
                "Classify text by maximum Jaccard similarity over shared lexical tokens to labeled examples.",
                ClassifyExamplesRequest.class,
                Classification.class,
                new NearestExamplesClassifier(
                        bindings,
                        nearestConfig.minimum(),
                        nearestConfig.margin(),
                        nearestConfig.unavailableReason()),
                nearestConfig.unavailableReason()));

        register.accept(new Operations.Entry<>(
                "classify.examples.nb",
                "Naive Bayes example classifier",
                "Fit multinomial naive Bayes counts in memory and classify text.",
                ClassifyExamplesRequest.class,
                Classification.class,
                new NaiveBayesExamplesClassifier(
                        bindings,
                        nbConfig.minimumLogLead(),
                        nbConfig.unavailableReason()),
                nbConfig.unavailableReason()));

        register.accept(new Operations.Entry<>(
                "classify.nb.fit",
                "Fit naive Bayes model",
                "Fit reproducible multinomial naive Bayes sufficient statistics from labeled examples.",
                FitNbRequest.class,
                NbModel.class,
                new NaiveBayesFitOperation(bindings)));

        register.accept(new Operations.Entry<>(
                "classify.nb.fitted",
                "Classify with fitted naive Bayes model",
                "Classify text using a previously fitted multinomial naive Bayes model.",
                ClassifyNbRequest.class,
                Classification.class,
                new NaiveBayesFittedClassifier(
                        bindings,
                        nbConfig.minimumLogLead(),
                        nbConfig.unavailableReason()),
                nbConfig.unavailableReason()));

        register.accept(new Operations.Entry<>(
                "estimate.mean",
                "Estimate arithmetic mean",
                "Compute the exact sample arithmetic mean rounded to DECIMAL128.",
                Observations.class,
                Estimate.class,
                new MeanEstimator(bindings)));

        register.accept(new Operations.Entry<>(
                "estimate.median",
                "Estimate sample median",
                "Compute the sample median over exact decimal observations.",
                Observations.class,
                Estimate.class,
                new MedianEstimator(bindings)));

        register.accept(new Operations.Entry<>(
                "estimate.mean.update",
                "Update mean state",
                "Accumulate new observations into a retained mean sufficient-statistics state.",
                UpdateMeanRequest.class,
                MeanState.class,
                new MeanStateUpdater(bindings)));

        register.accept(new Operations.Entry<>(
                "estimate.mean.prepared",
                "Estimate mean from prepared state",
                "Derive a mean estimate from a retained mean state.",
                MeanState.class,
                Estimate.class,
                new PreparedMeanEstimator(bindings)));

        register.accept(new Operations.Entry<>(
                "match.keys",
                "Match by exact keys",
                "Pair items across two collections when exact nonblank keys occur once on each side.",
                MatchKeysRequest.class,
                Correspondences.class,
                new KeyMatcher(bindings)));

        register.accept(new Operations.Entry<>(
                "match.weighted",
                "Maximum-weight bipartite matching",
                "Compute a maximum-total-weight one-to-one matching over supplied positive pair evidence.",
                WeightedMatchRequest.class,
                WeightedMatch.class,
                new WeightedMatcher(bindings)));

        register.accept(new Operations.Entry<>(
                "allocate.feasible.search",
                "Feasible allocation search",
                "Search for a complete feasible item-to-destination assignment within capacity and search budgets.",
                AllocationRequest.class,
                AllocationResult.class,
                new FeasibleAllocator(bindings)));
    }

    private record NearestConfig(double minimum, double margin, String unavailableReason) {}

    private record NbConfig(double minimumLogLead, String unavailableReason) {}

    private static NearestConfig readNearestConfig(JsonNode node) {
        if (node == null || node.isNull() || !node.isObject()) {
            return new NearestConfig(
                    Double.NaN,
                    Double.NaN,
                    "Settings group '" + PlanDSettings.CLASSIFY_EXAMPLES_NEAREST + "' is invalid or unavailable");
        }
        JsonNode minNode = node.get("minimum");
        JsonNode marginNode = node.get("margin");
        if (node.size() != 2
                || minNode == null || !minNode.isNumber()
                || marginNode == null || !marginNode.isNumber()) {
            return new NearestConfig(
                    Double.NaN,
                    Double.NaN,
                    "Settings group '" + PlanDSettings.CLASSIFY_EXAMPLES_NEAREST
                            + "' must provide numeric 'minimum' and 'margin'");
        }
        double minimum = minNode.doubleValue();
        double margin = marginNode.doubleValue();
        if (!Double.isFinite(minimum) || minimum < 0.0 || minimum > 1.0
                || !Double.isFinite(margin) || margin < 0.0 || margin > 1.0) {
            return new NearestConfig(
                    Double.NaN,
                    Double.NaN,
                    "Settings group '" + PlanDSettings.CLASSIFY_EXAMPLES_NEAREST
                            + "' requires finite 'minimum' and 'margin' in [0.0, 1.0]");
        }
        return new NearestConfig(minimum, margin, null);
    }

    private static NbConfig readNbConfig(JsonNode node) {
        if (node == null || node.isNull() || !node.isObject()) {
            return new NbConfig(
                    Double.NaN,
                    "Settings group '" + PlanDSettings.CLASSIFY_NB + "' is invalid or unavailable");
        }
        JsonNode leadNode = node.get("minimumLogLead");
        if (node.size() != 1 || leadNode == null || !leadNode.isNumber()) {
            return new NbConfig(
                    Double.NaN,
                    "Settings group '" + PlanDSettings.CLASSIFY_NB
                            + "' must provide numeric 'minimumLogLead'");
        }
        double minimumLogLead = leadNode.doubleValue();
        if (!Double.isFinite(minimumLogLead) || minimumLogLead < 0.0) {
            return new NbConfig(
                    Double.NaN,
                    "Settings group '" + PlanDSettings.CLASSIFY_NB
                            + "' requires finite 'minimumLogLead' >= 0.0");
        }
        return new NbConfig(minimumLogLead, null);
    }
}
