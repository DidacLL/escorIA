package escoria.core;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

public abstract class ResumableOperation<I, O> extends Operation<I, O> {

    protected ResumableOperation(Core core) {
        super(core);
    }

    @Override
    public final O execute(I input, Consumer<O> output) {
        return execute(input, output, 0, null, (position, values) -> {});
    }

    public abstract O execute(
        I input, Consumer<O> output,
        int position, Object[] values,
        BiConsumer<Integer, Object[]> recordCheckpoint
    );
}
