package escoria.proof.callable.api;

public abstract class Routine<I, O> extends Operation<I, O> {
    protected Routine(RuntimeBindings bindings) {
        super(bindings);
    }
}
