package escoria.core;

import java.util.function.Consumer;

public abstract class Operation<I, O> {

    protected final Core core;

    protected Operation(Core core) {
        this.core = core;
    }

    public abstract O execute(I input, Consumer<O> output);
}
