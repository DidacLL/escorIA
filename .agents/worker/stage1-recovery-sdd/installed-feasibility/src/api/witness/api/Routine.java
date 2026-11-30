package witness.api;

import java.nio.file.Path;

public abstract class Routine {
    public record Input(Path path, String suffix) {}

    @FunctionalInterface
    public interface ReadBytes {
        byte[] call(Path input) throws Exception;
    }

    protected final ReadBytes read;

    protected Routine(ReadBytes read) {
        this.read = read;
    }

    public final String call(Input input) throws Exception {
        return execute(input);
    }

    protected abstract String execute(Input input) throws Exception;
}
