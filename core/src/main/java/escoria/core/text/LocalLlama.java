package escoria.core.text;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ProxySelector;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

public final class LocalLlama implements AutoCloseable {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String LOOPBACK = "127.0.0.1";
    private static final Duration STARTUP = Duration.ofSeconds(60);
    private static final Duration REQUEST = Duration.ofSeconds(60);

    private final Path executable;
    private final Path model;
    private final int threads;
    private final int contextTokens;
    private HttpClient http;
    private final ReentrantLock use = new ReentrantLock();
    private Process child;
    private URI address;
    private String key;
    private boolean closed;

    public LocalLlama(Path executable, Path model, int threads, int contextTokens) {
        this.executable = executable;
        this.model = model;
        this.threads = threads;
        this.contextTokens = contextTokens;
    }

    public int contextTokens() {
        return contextTokens;
    }

    /** Serialize the calls forming one computation against the one local inference slot. */
    public <T> T run(Work<T> task) throws IOException, InterruptedException {
        if (!use.tryLock(STARTUP.toSeconds(), TimeUnit.SECONDS)) {
            throw new IOException("Timed out waiting for the local llama.cpp slot");
        }
        try {
            if (closed) throw new IOException("Local llama.cpp resource is closed");
            if (child == null || !child.isAlive()) start();
            return task.apply(this);
        } finally {
            use.unlock();
        }
    }

    JsonNode post(String route, ObjectNode body) throws IOException, InterruptedException {
        var response = send(route, body, REQUEST);
        if (response.statusCode() != 200) {
            var error = JSON.readTree(response.body());
            throw new IOException("Local llama.cpp " + route + " returned HTTP " + response.statusCode()
                    + ": " + (error == null ? "" : error.path("error").path("message").asText()));
        }
        var result = JSON.readTree(response.body());
        if (result == null || !result.isObject()) throw new IOException("Invalid local llama.cpp " + route + " response");
        return result;
    }

    private HttpResponse<byte[]> send(String route, ObjectNode body, Duration timeout)
            throws IOException, InterruptedException {
        if (!child.isAlive()) throw new IOException("Local llama.cpp exited with status " + child.exitValue());
        var request = HttpRequest.newBuilder(address.resolve(route)).header("Authorization", "Bearer " + key)
                .timeout(timeout);
        if (body != null) {
            request.header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(JSON.writeValueAsBytes(body)));
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private void start() throws IOException, InterruptedException {
        if (executable == null || model == null) throw new IOException("No local llama.cpp resource configured");
        int port;
        try (var socket = new ServerSocket(0, 1, InetAddress.getByName(LOOPBACK))) {
            port = socket.getLocalPort();
        }
        if (http == null) http = HttpClient.newBuilder().proxy(ProxySelector.of(null))
                .connectTimeout(Duration.ofSeconds(2)).build();
        address = URI.create("http://" + LOOPBACK + ":" + port + "/");
        key = UUID.randomUUID().toString();
        child = new ProcessBuilder(executable.toString(), "--model", model.toString(), "--offline",
                "--host", LOOPBACK, "--port", Integer.toString(port), "--api-key", key, "--no-webui",
                "--parallel", "1", "--ctx-size", Integer.toString(contextTokens), "--no-context-shift",
                "--threads", Integer.toString(threads), "--threads-batch", Integer.toString(threads),
                "--n-gpu-layers", "0", "--reasoning-format", "deepseek")
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD)
                .start();
        try {
            child.getOutputStream().close();
            awaitStartup();
        } catch (IOException | InterruptedException | RuntimeException failure) {
            child.destroyForcibly();
            throw failure;
        }
    }

    private void awaitStartup() throws IOException, InterruptedException {
        long deadline = System.nanoTime() + STARTUP.toNanos();
        while (System.nanoTime() < deadline) {
            if (!child.isAlive()) throw new IOException("Local llama.cpp failed to start (exit " + child.exitValue() + ")");
            try {
                var response = send("health", null, Duration.ofSeconds(2));
                if (response.statusCode() == 200) {
                    var status = JSON.readTree(response.body());
                    if (status != null && status.path("status").asText().equals("ok")) {
                        var probe = JSON.createObjectNode().put("content", "ready");
                        if (post("tokenize", probe).path("tokens").isArray() && child.isAlive()) return;
                        throw new IOException("Local llama.cpp tokenization endpoint did not become ready");
                    }
                }
            } catch (java.net.ConnectException | java.net.http.HttpTimeoutException starting) {
                // A just-started process may still be loading weights.
            }
            Thread.sleep(100);
        }
        throw new IOException("Timed out loading the local llama.cpp weights");
    }

    @Override
    public void close() {
        // Core shutdown interrupts its invocation workers first.
        use.lock();
        try {
            closed = true;
            if (child != null && child.isAlive()) {
                child.destroy();
                try {
                    if (!child.waitFor(2, TimeUnit.SECONDS)) child.destroyForcibly();
                } catch (InterruptedException interrupted) {
                    child.destroyForcibly();
                    Thread.currentThread().interrupt();
                }
            }
            if (http != null) http.close();
        } finally {
            use.unlock();
        }
    }

    @FunctionalInterface
    public interface Work<T> {
        T apply(LocalLlama llama) throws IOException, InterruptedException;
    }
}
