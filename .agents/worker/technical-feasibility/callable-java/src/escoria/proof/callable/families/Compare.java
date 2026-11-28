package escoria.proof.callable.families;

import escoria.proof.callable.api.OperationCall;

public interface Compare<T>
        extends OperationCall<ComparisonPair<T>, ComparisonScore> {}
