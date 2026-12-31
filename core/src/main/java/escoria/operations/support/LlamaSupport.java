package escoria.operations.support;

import escoria.protocol.ApplicationPaths;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Internal swappable local {@code llama.cpp} execution support for Operations and Routines.
 *
 * <p>Reads {@code llama.binary} and {@code llama.model} (plus optional {@code llama.context},
 * {@code llama.threads}, {@code llama.gpuLayers}, and {@code llama.timeoutSeconds}) from
 * {@link ModelConfig}. Invokes the configured native executable directly per request with bounded
 * timeout, cooperative thread interruption, and full process-tree cleanup. Unset model parameters
 * are left to the native runtime; never manages or wraps
 * an HTTP {@code llama-server}.
 *
 * @hidden
 */
public final class LlamaSupport {

    public static final String BINARY_KEY = "llama.binary";
    public static final String MODEL_KEY = "llama.model";
    public static final String CONTEXT_KEY = "llama.context";
    public static final String THREADS_KEY = "llama.threads";
    public static final String GPU_LAYERS_KEY = "llama.gpuLayers";
    public static final String TIMEOUT_SECONDS_KEY = "llama.timeoutSeconds";

    private static final int DEFAULT_TIMEOUT_SECONDS = 120;
    private static final int MAX_ERROR_DETAIL_CHARS = 400;

    private LlamaSupport() {}

    /**
     * Generation request for a single direct {@code llama.cpp} CLI invocation.
     *
     * @param prompt non-blank prompt text
     * @param maxTokens positive maximum number of tokens to generate ({@code -n})
     * @param contextSize positive context window override ({@code -c}), or {@code 0} to defer to owner configuration and native defaults
     * @param temperature optional sampling temperature ({@code --temp}), non-negative when present
     * @param seed optional RNG seed ({@code -s})
     * @param timeout optional per-request timeout; when {@code null}, uses {@code llama.timeoutSeconds} (default 120s)
     */
    public record Request(
        String prompt,
        int maxTokens,
        int contextSize,
        Double temperature,
        Integer seed,
        Duration timeout
    ) {
        public Request {
            if (prompt == null || prompt.isBlank()) {
                throw new IllegalArgumentException("Prompt must not be blank.");
            }
            if (maxTokens <= 0) {
                throw new IllegalArgumentException("maxTokens must be positive.");
            }
            if (contextSize < 0) {
                throw new IllegalArgumentException("contextSize must be nonnegative.");
            }
            if (temperature != null && (!Double.isFinite(temperature) || temperature < 0.0)) {
                throw new IllegalArgumentException("temperature must be a finite nonnegative number.");
            }
            if (timeout != null && (timeout.isZero() || timeout.isNegative())) {
                throw new IllegalArgumentException("timeout must be positive.");
            }
        }

        /** Creates a request with default context size, temperature, seed, and timeout. */
        public static Request of(String prompt, int maxTokens) {
            return new Request(prompt, maxTokens, 0, null, null, null);
        }
    }

    /** Output produced by a direct {@code llama.cpp} invocation. */
    public record Response(String text, long durationMillis) {}

    /** Returns {@code true} when {@code llama.binary} and {@code llama.model} point to nonempty files. */
    public static boolean isConfigured() {
        return isConfigured(ApplicationPaths.ROOT);
    }

    /** Returns {@code true} when {@code llama.binary} and {@code llama.model} exist under {@code root}'s config. */
    public static boolean isConfigured(Path root) {
        Objects.requireNonNull(root, "root");
        try {
            return isConfigured(ModelConfig.loadFromRoot(root));
        } catch (UncheckedIOException unreadable) {
            return false;
        }
    }

    /** Returns {@code true} when {@code config} names nonempty regular files for binary and model. */
    public static boolean isConfigured(ModelConfig config) {
        Objects.requireNonNull(config, "config");
        return config.hasFiles(BINARY_KEY, MODEL_KEY);
    }

    /** Runs a single direct completion using the default application root's {@code escoria.properties}. */
    public static Response generate(Request request) throws IOException, InterruptedException {
        return generate(ModelConfig.load(), request);
    }

    /** Runs a single direct completion using {@code config}. */
    public static Response generate(ModelConfig config, Request request) throws IOException, InterruptedException {
        Objects.requireNonNull(config, "config");
        Objects.requireNonNull(request, "request");

        Path binary = config.requirePath(BINARY_KEY).toAbsolutePath().normalize();
        Path model = config.requirePath(MODEL_KEY).toAbsolutePath().normalize();
        if (!Files.isRegularFile(binary)) {
            throw new IOException("Configured llama.cpp binary does not exist: " + binary);
        }
        if (!Files.isRegularFile(model)) {
            throw new IOException("Configured llama.cpp model does not exist: " + model);
        }

        Path promptFile = Files.createTempFile("escoria-llama-prompt-", ".txt");
        try {
            Files.writeString(promptFile, request.prompt(), StandardCharsets.UTF_8);
            List<String> command = buildCommand(binary, model, config, request, promptFile);
            return executeCommand(command, binary.getParent(), resolveTimeout(config, request));
        } finally {
            Files.deleteIfExists(promptFile);
        }
    }

    static List<String> buildCommand(Path binary, Path model, ModelConfig config, Request request, Path promptFile) {
        boolean legacyCli = binary.getFileName().toString().toLowerCase(Locale.ROOT).startsWith("llama-cli");
        var command = new ArrayList<String>();
        command.add(binary.toString());
        if (!legacyCli) {
            command.add("completion");
        }
        command.addAll(List.of(
            "-m", model.toString(),
            "-f", promptFile.toString(),
            "-n", Integer.toString(request.maxTokens()),
            "-no-cnv",
            "--no-display-prompt"
        ));
        if (request.contextSize() > 0) {
            command.addAll(List.of("-c", Integer.toString(request.contextSize())));
        } else {
            config.get(CONTEXT_KEY).ifPresent(value -> command.addAll(List.of("-c", value)));
        }
        config.get(THREADS_KEY).ifPresent(value -> command.addAll(List.of("-t", value)));
        if (request.temperature() != null) {
            command.add("--temp");
            command.add(Double.toString(request.temperature()));
        }
        if (request.seed() != null) {
            command.add("-s");
            command.add(Integer.toString(request.seed()));
        }
        config.get(GPU_LAYERS_KEY).ifPresent(layers -> {
            command.add("-ngl");
            command.add(layers);
        });
        return List.copyOf(command);
    }

    static Response executeCommand(List<String> command, Path workingDir, Duration timeout)
        throws IOException, InterruptedException {
        Objects.requireNonNull(command, "command");
        Objects.requireNonNull(timeout, "timeout");
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException("llama.cpp generation interrupted before start.");
        }

        var builder = new ProcessBuilder(command);
        if (workingDir != null && Files.isDirectory(workingDir)) {
            builder.directory(workingDir.toFile());
            prependToPath(builder.environment(), workingDir);
        }

        long startedNanos = System.nanoTime();
        Process process = builder.start();
        try {
            process.getOutputStream().close();
        } catch (IOException failure) {
            destroyProcessTree(process);
            throw failure;
        }
        var stdoutBytes = new ByteArrayOutputStream();
        var stderrBytes = new ByteArrayOutputStream();
        var readFailure = new AtomicReference<IOException>();
        Thread outReader = startDrainThread("llama-stdout", process.getInputStream(), stdoutBytes, readFailure);
        Thread errReader = startDrainThread("llama-stderr", process.getErrorStream(), stderrBytes, readFailure);

        boolean finished = false;
        try {
            if (!process.waitFor(timeout.toNanos(), TimeUnit.NANOSECONDS)) {
                throw new IOException("llama.cpp timed out after " + timeout.toMillis() + " ms.");
            }
            finished = true;
            outReader.join(2_000L);
            errReader.join(2_000L);
            if (outReader.isAlive() || errReader.isAlive()) {
                throw new IOException("llama.cpp output streams did not finish.");
            }
            if (readFailure.get() != null) {
                throw new IOException("Cannot read llama.cpp output.", readFailure.get());
            }
            int exitCode = process.exitValue();
            if (exitCode != 0) {
                String detail = stderrBytes.toString(StandardCharsets.UTF_8).strip();
                if (detail.length() > MAX_ERROR_DETAIL_CHARS) {
                    detail = detail.substring(detail.length() - MAX_ERROR_DETAIL_CHARS);
                }
                throw new IOException("llama.cpp exited with code " + exitCode
                    + (detail.isBlank() ? "" : ": " + detail));
            }
            long durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos);
            String output = stdoutBytes.toString(StandardCharsets.UTF_8);
            return new Response(output, durationMs);
        } finally {
            if (!finished) {
                destroyProcessTree(process);
            }
            joinQuietly(outReader);
            joinQuietly(errReader);
        }
    }

    private static Duration resolveTimeout(ModelConfig config, Request request) {
        if (request.timeout() != null) {
            return request.timeout();
        }
        int seconds = config.getInt(TIMEOUT_SECONDS_KEY, DEFAULT_TIMEOUT_SECONDS);
        if (seconds <= 0) {
            throw new IllegalArgumentException(TIMEOUT_SECONDS_KEY + " must be positive.");
        }
        return Duration.ofSeconds(seconds);
    }

    private static Thread startDrainThread(String name, InputStream stream, ByteArrayOutputStream sink,
                                           AtomicReference<IOException> failure) {
        return Thread.ofPlatform().daemon().name(name).start(() -> {
            byte[] buffer = new byte[4096];
            try (InputStream in = stream) {
                int read;
                while ((read = in.read(buffer)) != -1) {
                    sink.write(buffer, 0, read);
                }
            } catch (IOException readError) {
                failure.compareAndSet(null, readError);
            }
        });
    }

    private static void joinQuietly(Thread thread) {
        try {
            thread.join(2_000L);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static void destroyProcessTree(Process process) {
        try {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
        } catch (RuntimeException ignored) {
            // Best-effort descendant cleanup.
        }
        process.destroyForcibly();
        try {
            process.waitFor(2, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static void prependToPath(Map<String, String> env, Path directory) {
        String key = "PATH";
        for (String existingKey : env.keySet()) {
            if ("PATH".equalsIgnoreCase(existingKey)) {
                key = existingKey;
                break;
            }
        }
        String current = env.getOrDefault(key, "");
        String prefix = directory.toAbsolutePath().normalize().toString();
        env.put(key, current.isBlank() ? prefix : prefix + File.pathSeparator + current);
    }
}
