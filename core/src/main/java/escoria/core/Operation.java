package escoria.core;

import java.util.List;
import java.util.function.Consumer;

public abstract class Operation<I, O> {
    private I input;
    private List<O> intermediateOutputs;
    private O output;

    public abstract O execute(I input, Consumer<O> output);

    public I getInput();
    public List<O> getIntermediateOutputs();
    public O getOutput();
}
