package escoria.core.learning;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.learning.FitNbRequest;
import escoria.callable.learning.NbModel;

final class NaiveBayesFitOperation extends Operation<FitNbRequest, NbModel> {
    NaiveBayesFitOperation(RuntimeBindings bindings) {
        super(bindings);
    }

    @Override
    protected NbModel execute(FitNbRequest input) {
        if (input == null) {
            throw new IllegalArgumentException("FitNbRequest must not be null");
        }
        return NaiveBayesSupport.fit(input.examples());
    }
}
