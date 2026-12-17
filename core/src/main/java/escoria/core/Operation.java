package escoria.core;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public abstract class Operation<I, O> {

    protected final Core core;

    private boolean inUse;
    private volatile I input;
    private volatile O output;

    private final List<O> intermediateOutputs = new ArrayList<>();

    protected Operation(Core core) {
        this.core = core;
    }

    public abstract O execute(I input, Consumer<O> output);

    synchronized void prepare(I input) {
        if (inUse) {
            throw new IllegalStateException("Operation already in use");
        }

        inUse = true;
        this.input = input;
        output = null;
        intermediateOutputs.clear();
    }

    synchronized int addIntermediateOutput(O value) {
        intermediateOutputs.add(value);
        return intermediateOutputs.size() - 1;
    }

    void setOutput(O output) {
        this.output = output;
    }

    synchronized void release() {
        inUse = false;
    }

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
