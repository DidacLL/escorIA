package escoria.callable.computer;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public record ProgramRequest(
        Path executable,
        List<String> arguments,
        Optional<Path> workingDirectory,
        Optional<String> stdin,
        String charset,
        long timeoutMillis) {
    public ProgramRequest {
        Objects.requireNonNull(executable, "executable");
        arguments = List.copyOf(arguments);
        Objects.requireNonNull(workingDirectory, "workingDirectory");
        Objects.requireNonNull(stdin, "stdin");
        Objects.requireNonNull(charset, "charset");
    }
}
