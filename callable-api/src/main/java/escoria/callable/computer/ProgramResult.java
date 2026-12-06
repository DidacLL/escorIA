package escoria.callable.computer;

import java.util.Objects;
import java.util.OptionalInt;

public record ProgramResult(
        long pid,
        ProgramCompletion completion,
        OptionalInt exitCode,
        boolean processAliveAtReturn,
        CapturedText stdout,
        CapturedText stderr) {
    public ProgramResult {
        Objects.requireNonNull(completion, "completion");
        Objects.requireNonNull(exitCode, "exitCode");
        Objects.requireNonNull(stdout, "stdout");
        Objects.requireNonNull(stderr, "stderr");
    }
}
