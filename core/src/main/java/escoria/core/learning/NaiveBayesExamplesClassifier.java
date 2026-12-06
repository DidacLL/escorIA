package escoria.core.learning;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.learning.Classification;
import escoria.callable.learning.ClassifyExamples;
import escoria.callable.learning.ClassifyExamplesRequest;
import escoria.callable.learning.NbModel;

final class NaiveBayesExamplesClassifier
        extends Operation<ClassifyExamplesRequest, Classification>
        implements ClassifyExamples {
    private final double minimumLogLead;
    private final String unavailableReason;

    NaiveBayesExamplesClassifier(RuntimeBindings bindings, double minimumLogLead) {
        this(bindings, minimumLogLead, null);
    }

    NaiveBayesExamplesClassifier(
            RuntimeBindings bindings, double minimumLogLead, String unavailableReason) {
        super(bindings);
        if (unavailableReason == null && (!Double.isFinite(minimumLogLead) || minimumLogLead < 0.0)) {
            throw new IllegalArgumentException("'minimumLogLead' must be finite and >= 0.0");
        }
        this.minimumLogLead = minimumLogLead;
        this.unavailableReason = unavailableReason;
    }

    @Override
    protected Classification execute(ClassifyExamplesRequest input) {
        if (unavailableReason != null) {
            throw new IllegalStateException(unavailableReason);
        }
        if (input == null) {
            throw new IllegalArgumentException("ClassifyExamplesRequest must not be null");
        }
        NbModel model = NaiveBayesSupport.fit(input.examples());
        NaiveBayesSupport.PreparedModel prepared = NaiveBayesSupport.prepare(model);
        return NaiveBayesSupport.classify(input.text(), prepared, minimumLogLead);
    }
}
