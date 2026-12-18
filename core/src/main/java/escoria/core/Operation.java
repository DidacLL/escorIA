package escoria.core;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public abstract class Operation<I, O> {

    protected final Core core;

    volatile I input;
    volatile O output;

    final List<O> intermediateOutputs = new ArrayList<>();

    protected Operation(Core core) {
        this.core = core;
    }

    public abstract O execute(I input, Consumer<O> output);

    public I getInput() {
        return input;
    }

    public O getOutput() {
        return output;
    }

    public synchronized List<O> getIntermediateOutputs() {
        return new ArrayList<>(intermediateOutputs);
    }
}
