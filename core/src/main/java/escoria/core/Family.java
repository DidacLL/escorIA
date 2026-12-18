package escoria.core;

import java.util.function.Consumer;

public interface Family<I, O> {

    O execute(I input, Consumer<O> output);
}
