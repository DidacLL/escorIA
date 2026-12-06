package escoria.core.learning;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.learning.Classification;
import escoria.callable.learning.ClassifyNbRequest;

final class NaiveBayesFittedClassifier extends Operation<ClassifyNbRequest, Classification> {
    private final double minimumLogLead;
    private final String unavailableReason;

    NaiveBayesFittedClassifier(RuntimeBindings bindings, double minimumLogLead) {
        this(bindings, minimumLogLead, null);
    }

    NaiveBayesFittedClassifier(
            RuntimeBindings bindings, double minimumLogLead, String unavailableReason) {
        super(bindings);
        if (unavailableReason == null && (!Double.isFinite(minimumLogLead) || minimumLogLead < 0.0)) {
            throw new IllegalArgumentException("'minimumLogLead' must be finite and >= 0.0");
        }
        this.minimumLogLead = minimumLogLead;
        this.unavailableReason = unavailableReason;
    }

    @Override
    protected Classification execute(ClassifyNbRequest input) {
        if (unavailableReason != null) {
            throw new IllegalStateException(unavailableReason);
        }
        if (input == null) {
            throw new IllegalArgumentException("ClassifyNbRequest must not be null");
        }
        NaiveBayesSupport.PreparedModel prepared = NaiveBayesSupport.prepare(input.model());
        return NaiveBayesSupport.classify(input.text(), prepared, minimumLogLead);
    }
}
