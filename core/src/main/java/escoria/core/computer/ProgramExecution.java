package escoria.core.computer;

import escoria.callable.computer.CapturedText;
import escoria.callable.computer.ProgramCompletion;
import escoria.callable.computer.ProgramRequest;
import escoria.callable.computer.ProgramResult;
import escoria.core.files.LocalFiles;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

public final class ProgramExecution {
    private static final long TERMINATION_GRACE_MILLIS = 1_000;

    private ProgramExecution() {}

    public static ProgramResult run(ProgramRequest request, Consumer<String> effect)
            throws IOException, InterruptedException {
        if (request.timeoutMillis() <= 0) throw new IllegalArgumentException("Expected a positive program timeout");
        Charset charset = Charset.forName(request.charset());
        byte[] stdin = new byte[0];
        if (request.stdin().isPresent()) {
            ByteBuffer encoded;
            try {
                encoded = charset.newEncoder().encode(CharBuffer.wrap(request.stdin().get()));
            } catch (CharacterCodingException failure) {
                throw new IllegalArgumentException("Standard input cannot be encoded as " + charset.name(), failure);
            }
            stdin = new byte[encoded.remaining()];
            encoded.get(stdin);
        }
        var builder = command(request.executable(), request.arguments(), request.workingDirectory());
        return run(builder, stdin, charset, request.timeoutMillis(), effect);
    }

    static ProcessBuilder command(Path executable, List<String> arguments, Optional<Path> directory)
            throws IOException {
        LocalFiles.requireAbsolute(executable);
        if (!Files.readAttributes(executable, BasicFileAttributes.class).isRegularFile()) {
            throw new IllegalArgumentException("Expected a regular executable file: " + executable);
        }
        if (System.getProperty("os.name").startsWith("Windows")) {
            String name = executable.getFileName().toString().toLowerCase(Locale.ROOT);
            if (name.endsWith(".cmd") || name.endsWith(".bat")) {
                throw new IllegalArgumentException("Batch scripts require an explicit command interpreter: " + executable);
            }
        }
        var command = new ArrayList<String>(arguments.size() + 1);
        command.add(executable.toString());
        command.addAll(arguments);
        var builder = new ProcessBuilder(command);
        if (directory.isPresent()) {
            Path workingDirectory = LocalFiles.requireAbsolute(directory.get());
            if (!Files.readAttributes(workingDirectory, BasicFileAttributes.class).isDirectory()) {
                throw new IllegalArgumentException("Expected a working directory: " + workingDirectory);
            }
            builder.directory(workingDirectory.toFile());
        }
        return builder;
    }

    static ProgramResult run(ProcessBuilder builder, byte[] input, Charset charset, long timeoutMillis,
                             Consumer<String> effect) throws IOException, InterruptedException {
        long startedAt = System.nanoTime();
        long budget = TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        Process child = builder.start();
        var out = new Capture(child.getInputStream());
        var err = new Capture(child.getErrorStream());
        var failed = new CompletableFuture<Void>();
        var tasks = new ArrayList<Thread>(3);
        try {
            effect.accept("Started process " + child.pid() + " from " + builder.command().getFirst());
            var stdout = startIo(tasks, failed, "stdout", out::read);
            var stderr = startIo(tasks, failed, "stderr", err::read);
            var stdin = startIo(tasks, failed, "stdin", () -> {
                try (var stream = child.getOutputStream()) {
                    stream.write(input);
                } catch (IOException failure) {
                    if (child.isAlive()) throw failure;
                }
            });
            boolean exited = await(CompletableFuture.anyOf(child.onExit(), failed), startedAt, budget);
            ProgramCompletion completion;
            if (exited || !child.isAlive()) {
                completion = ProgramCompletion.EXITED;
                await(CompletableFuture.anyOf(CompletableFuture.allOf(stdout, stderr, stdin), failed),
                        startedAt, budget);
            } else {
                completion = ProgramCompletion.TIMED_OUT;
                terminate(child, effect);
            }
            boolean alive = child.isAlive();
            var exitCode = alive ? OptionalInt.empty() : OptionalInt.of(child.exitValue());
            if (exitCode.isPresent()) {
                effect.accept("Observed process " + child.pid() + " exit with code " + exitCode.getAsInt());
            }
            return new ProgramResult(child.pid(), completion, exitCode, alive,
                    out.snapshot(charset), err.snapshot(charset));
        } catch (IOException | InterruptedException | RuntimeException failure) {
            try {
                terminate(child, effect);
            } catch (InterruptedException interrupted) {
                if (failure != interrupted) failure.addSuppressed(interrupted);
                Thread.currentThread().interrupt();
                if (child.isAlive()) child.destroyForcibly();
            } catch (RuntimeException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        } finally {
            tasks.forEach(Thread::interrupt);
            // A descendant can hold a pipe open. Close each pipe off the caller's deadline.
            closeAsync("stdout", child.getInputStream());
            closeAsync("stderr", child.getErrorStream());
            closeAsync("stdin", child.getOutputStream());
        }
    }

    private static boolean await(CompletableFuture<?> completion, long startedAt, long budget)
            throws IOException, InterruptedException {
        try {
            completion.get(Math.max(0, budget - (System.nanoTime() - startedAt)), TimeUnit.NANOSECONDS);
            return true;
        } catch (TimeoutException deadline) {
            return false;
        } catch (ExecutionException failed) {
            Throwable cause = failed.getCause();
            if (cause instanceof IOException io) throw io;
            if (cause instanceof RuntimeException runtime) throw runtime;
            if (cause instanceof Error error) throw error;
            throw new IOException("Program I/O failed", cause);
        }
    }

    private static void terminate(Process child, Consumer<String> effect) throws InterruptedException {
        if (!child.isAlive()) return;
        effect.accept("Requested termination of process " + child.pid());
        child.destroy();
        if (child.waitFor(TERMINATION_GRACE_MILLIS, TimeUnit.MILLISECONDS)) return;
        effect.accept("Requested forcible termination of process " + child.pid());
        child.destroyForcibly();
        child.waitFor(TERMINATION_GRACE_MILLIS, TimeUnit.MILLISECONDS);
    }

    private static CompletableFuture<Void> startIo(List<Thread> tasks, CompletableFuture<Void> failed,
                                                    String pipe, IoTask task) {
        var finished = new CompletableFuture<Void>();
        tasks.add(Thread.ofPlatform().daemon().name("escoria-program-" + pipe).start(() -> {
            try {
                task.run();
                finished.complete(null);
            } catch (IOException | RuntimeException | Error failure) {
                failed.completeExceptionally(failure);
                finished.completeExceptionally(failure);
            }
        }));
        return finished;
    }

    private static void closeAsync(String pipe, Closeable stream) {
        Thread.ofPlatform().daemon().name("escoria-close-" + pipe).start(() -> {
            try {
                stream.close();
            } catch (IOException ignored) {
                // Capture and process results have already been collected.
            }
        });
    }

    @FunctionalInterface
    private interface IoTask {
        void run() throws IOException;
    }

    private static final class Capture {
        private final InputStream stream;
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private boolean eof;

        Capture(InputStream stream) {
            this.stream = stream;
        }

        void read() throws IOException {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = stream.read(buffer)) != -1) {
                synchronized (this) {
                    bytes.write(buffer, 0, count);
                }
            }
            synchronized (this) {
                eof = true;
            }
        }

        CapturedText snapshot(Charset charset) throws CharacterCodingException {
            byte[] captured;
            boolean complete;
            synchronized (this) {
                captured = bytes.toByteArray();
                complete = eof;
            }
            try {
                String text = charset.newDecoder().decode(ByteBuffer.wrap(captured)).toString();
                return new CapturedText(text, complete, false);
            } catch (CharacterCodingException invalidOutput) {
                String text = charset.newDecoder().onMalformedInput(CodingErrorAction.REPLACE)
                        .onUnmappableCharacter(CodingErrorAction.REPLACE)
                        .decode(ByteBuffer.wrap(captured)).toString();
                return new CapturedText(text, complete, true);
            }
        }
    }
}
