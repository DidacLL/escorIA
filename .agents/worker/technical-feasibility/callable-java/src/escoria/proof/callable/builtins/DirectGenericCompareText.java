package escoria.proof.callable.builtins;

import escoria.proof.callable.api.Operation;
import escoria.proof.callable.api.RuntimeBindings;
import escoria.proof.callable.families.Compare;
import escoria.proof.callable.families.ComparisonPair;
import escoria.proof.callable.families.ComparisonScore;

/**
 * Implements Compare<String> directly WITHOUT implementing the concrete subinterface CompareText.
 * Used to demonstrate Java nominal subinterface typing during lookup.
 */
public final class DirectGenericCompareText
        extends Operation<ComparisonPair<String>, ComparisonScore>
        implements Compare<String> {
    public DirectGenericCompareText(RuntimeBindings bindings) {
        super(bindings);
    }

    @Override
    protected ComparisonScore execute(ComparisonPair<String> input) {
        boolean same = input.left().equalsIgnoreCase(input.right());
        return new ComparisonScore(same ? 1.0 : 0.0, "direct-generic-equals");
    }
}
