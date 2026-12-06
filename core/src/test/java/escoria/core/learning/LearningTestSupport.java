package escoria.core.learning;

import escoria.callable.CheckedWork;
import escoria.callable.Operation;
import escoria.callable.OperationLookup;
import escoria.callable.RuntimeBindings;

final class LearningTestSupport {
    private LearningTestSupport() {}

    static final RuntimeBindings DIRECT_BINDINGS = new RuntimeBindings() {
        @Override
        public OperationLookup operations() {
            return null;
        }

        @Override
        public <I, O> O observe(Operation<I, O> operation, I input, CheckedWork<O> body) throws Exception {
            return body.run();
        }

        @Override
        public void reportEffect(String description) {}
    };
}
