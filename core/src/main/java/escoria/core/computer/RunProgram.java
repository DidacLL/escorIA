package escoria.core.computer;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.computer.CapturedText;
import escoria.callable.computer.ProgramCompletion;
import escoria.callable.computer.ProgramRequest;
import escoria.callable.computer.ProgramResult;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.NANOSECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;

public final class RunProgram extends Operation<ProgramRequest, ProgramResult> {
    static final boolean WINDOWS = System.getProperty("os.name").startsWith("Windows");

    public RunProgram(RuntimeBindings bindings) {
        super(bindings);
    }

    @Override
    protected ProgramResult execute(ProgramRequest input) throws Exception {
        if (input.timeoutMillis() <= 0) throw new IllegalArgumentException("Expected a positive timeout");
        Charset charset = Charset.forName(input.charset());
        ByteBuffer bytes = charset.newEncoder().encode(CharBuffer.wrap(input.stdin().orElse("")));
        var builder = command(input.executable(), input.arguments(), input.workingDirectory());
        return run(builder, bytes, charset, input.timeoutMillis(), this::reportEffect);
    }

    static ProcessBuilder command(Path executable, List<String> arguments, Optional<Path> directory)
            throws IOException {
        if (!executable.isAbsolute() || !Files.readAttributes(executable, BasicFileAttributes.class).isRegularFile()) {
            throw new IllegalArgumentException("Expected an absolute path to a regular executable: " + executable);
        }
        String executableName = executable.getFileName().toString().toLowerCase(Locale.ROOT);
        if (WINDOWS && (executableName.endsWith(".cmd") || executableName.endsWith(".bat"))) {
            throw new IllegalArgumentException("Batch files require an explicitly selected command interpreter");
        }
        var command = new ArrayList<String>(arguments.size() + 1);
        command.add(executable.toString());
        boolean defaultWindowsQuoting = WINDOWS && !executableName.equals("cmd.exe")
                && !"false".equalsIgnoreCase(System.getProperty("jdk.lang.Process.allowAmbiguousCommands"));
        for (String argument : arguments) {
            if (argument.indexOf('\0') >= 0) throw new IllegalArgumentException("An argument contains a NUL character");
            command.add(defaultWindowsQuoting ? windowsArgument(argument) : argument);
        }
        var builder = new ProcessBuilder(command);
        if (directory.isPresent()) {
            Path path = directory.get();
            if (!path.isAbsolute() || !Files.readAttributes(path, BasicFileAttributes.class).isDirectory()) {
                throw new IllegalArgumentException("Expected an existing absolute working directory: " + path);
            }
            builder.directory(path.toFile());
        }
        return builder;
    }

    // The default Windows ProcessBuilder leaves already quoted arguments intact. Encode
    // literal quotes and trailing backslashes with the standard Windows argv rules.
    private static String windowsArgument(String argument) {
        if (argument.indexOf('"') < 0 && !argument.endsWith("\\")) return argument;
        var quoted = new StringBuilder().append('"');
        int backslashes = 0;
        for (int i = 0; i < argument.length(); i++) {
            char next = argument.charAt(i);
            if (next == '\\') {
                backslashes++;
            } else {
                quoted.append("\\".repeat(next == '"' ? backslashes * 2 + 1 : backslashes)).append(next);
                backslashes = 0;
            }
        }
        return quoted.append("\\".repeat(backslashes * 2)).append('"').toString();
    }

    static ProgramResult run(ProcessBuilder builder, ByteBuffer input, Charset charset, long timeoutMillis,
                             Consumer<String> report) throws Exception {
        long deadline = System.nanoTime() + MILLISECONDS.toNanos(timeoutMillis);
        Process process = builder.start();
        var out = new Capture();
        var err = new Capture();
        // Windows process pipes may block in native I/O. Cancel tasks and close pipes without
        // joining them if a descendant holds a pipe open after the selected process exits.
        var workers = Executors.newCachedThreadPool(Thread.ofPlatform().daemon().name("program-io-", 0).factory());
        var completions = new ExecutorCompletionService<Void>(workers);
        ProgramCompletion completion;
        int finished = 0;
        try {
            report.accept("Started process " + process.pid());
            completions.submit(() -> {
                out.read(process.getInputStream());
                return null;
            });
            completions.submit(() -> {
                err.read(process.getErrorStream());
                return null;
            });
            completions.submit(() -> {
                writeInput(process, input);
                return null;
            });
            completions.submit(() -> {
                process.waitFor();
                return null;
            });
            while (finished < 4) {
                var ready = completions.poll(Math.max(0, deadline - System.nanoTime()), NANOSECONDS);
                if (ready == null) break;
                ready.get();
                finished++;
            }
            completion = process.isAlive() ? ProgramCompletion.TIMED_OUT : ProgramCompletion.EXITED;
            if (completion == ProgramCompletion.TIMED_OUT) stop(process, report);
        } catch (Exception failure) {
            Throwable cause = failure instanceof ExecutionException ? failure.getCause() : failure;
            try {
                stop(process, report);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                cause.addSuppressed(interrupted);
            } catch (RuntimeException cleanupFailure) {
                cause.addSuppressed(cleanupFailure);
            }
            if (cause instanceof Exception exception) throw exception;
            if (cause instanceof Error error) throw error;
            throw new AssertionError(cause);
        } finally {
            workers.shutdownNow();
            if (finished < 4) {
                out.freeze();
                err.freeze();
                closePipe(process.getOutputStream());
                closePipe(process.getInputStream());
                closePipe(process.getErrorStream());
            }
        }

        boolean alive = process.isAlive();
        OptionalInt exit = alive ? OptionalInt.empty() : OptionalInt.of(process.exitValue());
        exit.ifPresent(code -> report.accept("Observed process " + process.pid() + " exit with code " + code));
        return new ProgramResult(process.pid(), completion, exit, alive, out.decode(charset), err.decode(charset));
    }

    private static void writeInput(Process process, ByteBuffer bytes) throws IOException {
        try (var stdin = process.getOutputStream()) {
            byte[] chunk = new byte[8192];
            while (bytes.hasRemaining()) {
                int count = Math.min(bytes.remaining(), chunk.length);
                bytes.get(chunk, 0, count);
                stdin.write(chunk, 0, count);
            }
        } catch (IOException failure) {
            if (process.isAlive()) throw failure;
            // Exit can close stdin before the submitted input has been consumed.
        }
    }

    private static void stop(Process process, Consumer<String> report) throws InterruptedException {
        if (!process.isAlive()) return;
        report.accept("Requested termination of process " + process.pid());
        process.destroy();
        if (!process.waitFor(1, SECONDS)) {
            report.accept("Requested forcible termination of process " + process.pid());
            process.destroyForcibly();
            process.waitFor(1, SECONDS);
        }
    }

    private static void closePipe(Closeable pipe) {
        Thread.ofPlatform().daemon().name("program-pipe-close").start(() -> {
            try {
                pipe.close();
            } catch (IOException ignored) {
                // Pipe closure is best effort after completion, cancellation or failure.
            }
        });
    }

    private static final class Capture {
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private boolean eof;
        private boolean frozen;

        void read(InputStream pipe) throws IOException {
            try (pipe) {
                byte[] chunk = new byte[8192];
                int count;
                while ((count = pipe.read(chunk)) != -1) {
                    synchronized (this) {
                        if (frozen) return;
                        bytes.write(chunk, 0, count);
                    }
                }
                synchronized (this) {
                    if (!frozen) eof = true;
                }
            }
        }

        synchronized void freeze() {
            frozen = true;
        }

        CapturedText decode(Charset charset) {
            byte[] captured;
            boolean complete;
            synchronized (this) {
                captured = bytes.toByteArray();
                complete = eof;
            }
            try {
                return new CapturedText(charset.newDecoder().decode(ByteBuffer.wrap(captured)).toString(),
                        complete, false);
            } catch (CharacterCodingException replacement) {
                return new CapturedText(new String(captured, charset), complete, true);
            }
        }
    }
}
