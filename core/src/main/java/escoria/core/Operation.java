package escoria.core;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public abstract class Operation<I, O> {
    protected final Core core;

    I input;
    final List<O> intermediateOutputs = new ArrayList<>();
    O output;

    protected Operation(Core core) {
        this.core = core;
    }

    public abstract O execute(I input, Consumer<O> output);

    public I getInput();
    public List<O> getIntermediateOutputs();
    public O getOutput();
}
