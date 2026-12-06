package escoria.core.text;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.core.PlanDSettings;
import escoria.core.Settings;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.ReentrantLock;

/** Lazy, single-slot optional llama-server CPU adapter for Qwen JSON-schema completions. */
public final class QwenLocalGenerator implements AutoCloseable {
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    private static final ObjectMapper STRICT_JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final int OUTPUT_RING_LIMIT = 64;

    private final Settings settings;
    private final Starter starter;
    private final HttpClient httpClient;
    private final ReentrantLock slotLock = new ReentrantLock(true);
    private final Object processLock = new Object();

    private volatile boolean closed;
    private StartedServer activeServer;
    private String activeApiKey;

    public QwenLocalGenerator(Settings settings) {
        this(settings, ProcessStarter.INSTANCE);
    }

    public QwenLocalGenerator(Settings settings, Starter starter) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.starter = Objects.requireNonNull(starter, "starter");
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .build();
    }

    public Optional<String> unavailabilityReason() {
        return resolveConfig().error();
    }

    public JsonNode completeJson(String systemPrompt, String userPrompt, JsonNode jsonSchema)
            throws InterruptedException {
        ResolvedConfig resolved = resolveConfig();
        if (resolved.error().isPresent()) {
            throw new IllegalStateException(resolved.error().get());
        }
        return completeJson(systemPrompt, userPrompt, jsonSchema, resolved.config().maxTokens());
    }

    public JsonNode completeJson(
            String systemPrompt, String userPrompt, JsonNode jsonSchema, int maxTokensOverrideOrDefault)
            throws InterruptedException {
        Objects.requireNonNull(systemPrompt, "systemPrompt");
        Objects.requireNonNull(userPrompt, "userPrompt");
        Objects.requireNonNull(jsonSchema, "jsonSchema");
        if (!jsonSchema.isObject()) {
            throw new IllegalArgumentException("jsonSchema must be a JSON object");
        }
        if (maxTokensOverrideOrDefault <= 0) {
            throw new IllegalArgumentException("maxTokens must be positive, got: " + maxTokensOverrideOrDefault);
        }
        if (closed) {
            throw new IllegalStateException("QwenLocalGenerator is closed");
        }

        ResolvedConfig resolved = resolveConfig();
        if (resolved.error().isPresent()) {
            throw new IllegalStateException(resolved.error().get());
        }
        Config config = resolved.config();
        if (maxTokensOverrideOrDefault > config.contextSize()) {
            throw new IllegalArgumentException("Requested maxTokens (" + maxTokensOverrideOrDefault
                    + ") exceeds contextSize (" + config.contextSize() + ")");
        }

        if (!slotLock.tryLock(config.queueTimeoutSeconds(), TimeUnit.SECONDS)) {
            throw new IllegalStateException("Timed out waiting for Qwen local generator slot after "
                    + config.queueTimeoutSeconds() + "s");
        }
        try {
            if (closed) {
                throw new IllegalStateException("QwenLocalGenerator is closed");
            }
            ServerHandle handle = ensureStarted(config);
            enforceTokenBudget(handle, config, systemPrompt, userPrompt, maxTokensOverrideOrDefault);
            return executeCompletion(handle, config, systemPrompt, userPrompt, jsonSchema, maxTokensOverrideOrDefault);
        } finally {
            slotLock.unlock();
        }
    }

    @Override
    public void close() {
        closed = true;
        teardownActiveServer();
    }

    public Optional<Long> activePid() {
        synchronized (processLock) {
            return activeServer == null ? Optional.empty() : activeServer.pid();
        }
    }

    private ServerHandle ensureStarted(Config config) throws InterruptedException {
        synchronized (processLock) {
            if (closed) {
                throw new IllegalStateException("QwenLocalGenerator is closed");
            }
            if (activeServer != null && activeServer.isAlive()) {
                return new ServerHandle(activeServer, activeApiKey);
            }
            if (activeServer != null) {
                closeQuietly(activeServer);
                activeServer = null;
                activeApiKey = null;
            }

            String apiKey = UUID.randomUUID().toString();
            StartedServer started;
            try {
                started = starter.start(config, apiKey);
            } catch (IOException e) {
                throw new IllegalStateException("Failed to start Qwen local server: " + e.getMessage(), e);
            }

            boolean ready = false;
            try {
                long deadlineNanos = System.nanoTime()
                        + TimeUnit.SECONDS.toNanos(config.startupTimeoutSeconds());
                while (!closed && started.isAlive() && System.nanoTime() < deadlineNanos) {
                    HttpRequest request = HttpRequest.newBuilder(
                                    URI.create("http://127.0.0.1:" + started.port() + "/health"))
                            .timeout(Duration.ofSeconds(2))
                            .header("Authorization", "Bearer " + apiKey)
                            .GET()
                            .build();
                    try {
                        HttpResponse<Void> response = httpClient.send(
                                request, HttpResponse.BodyHandlers.discarding());
                        if (response.statusCode() == 200) {
                            ready = true;
                            break;
                        }
                    } catch (IOException ignored) {
                        // Server still binding or starting up.
                    }
                    Thread.sleep(100);
                }
                if (!ready) {
                    String recent = started.recentOutput();
                    throw new IllegalStateException("Qwen local server failed readiness check within "
                            + config.startupTimeoutSeconds() + "s (alive=" + started.isAlive() + ")"
                            + (recent.isBlank() ? "" : ": " + recent));
                }
                activeServer = started;
                activeApiKey = apiKey;
                return new ServerHandle(started, apiKey);
            } catch (InterruptedException e) {
                closeQuietly(started);
                throw e;
            } catch (RuntimeException | Error e) {
                closeQuietly(started);
                throw e;
            }
        }
    }

    private void enforceTokenBudget(
            ServerHandle handle, Config config, String systemPrompt, String userPrompt, int maxTokens)
            throws InterruptedException {
        var messages = buildMessages(systemPrompt, userPrompt);
        String textToCount = systemPrompt + "\n" + userPrompt;

        var templateReq = JSON.objectNode();
        templateReq.set("messages", messages);
        HttpResponse<String> templateResp = sendPost(
                handle, "/apply-template", templateReq, config.requestTimeoutSeconds());
        if (templateResp.statusCode() == 200) {
            JsonNode templateJson = parseStrictJson(templateResp.body(), "/apply-template response");
            JsonNode promptNode = templateJson.path("prompt");
            if (promptNode.isTextual()) {
                textToCount = promptNode.textValue();
            }
        } else if (templateResp.statusCode() != 404) {
            teardownActiveServer();
            throw new IllegalStateException("Unexpected HTTP " + templateResp.statusCode()
                    + " from /apply-template: " + snippet(templateResp.body()));
        }

        var tokenizeReq = JSON.objectNode();
        tokenizeReq.put("content", textToCount);
        tokenizeReq.put("add_special", true);
        HttpResponse<String> tokenizeResp = sendPost(
                handle, "/tokenize", tokenizeReq, config.requestTimeoutSeconds());
        if (tokenizeResp.statusCode() == 200) {
            JsonNode tokenizeJson = parseStrictJson(tokenizeResp.body(), "/tokenize response");
            JsonNode tokensNode = tokenizeJson.get("tokens");
            if (tokensNode == null || !tokensNode.isArray()) {
                throw new IllegalStateException("Malformed /tokenize response: missing 'tokens' array");
            }
            int promptTokens = tokensNode.size();
            if ((long) promptTokens + maxTokens > config.contextSize()) {
                throw new IllegalArgumentException("Prompt (" + promptTokens + " tokens) + maxTokens ("
                        + maxTokens + ") exceeds contextSize (" + config.contextSize() + ")");
            }
        } else if (tokenizeResp.statusCode() != 404) {
            teardownActiveServer();
            throw new IllegalStateException("Unexpected HTTP " + tokenizeResp.statusCode()
                    + " from /tokenize: " + snippet(tokenizeResp.body()));
        }
    }

    private JsonNode executeCompletion(
            ServerHandle handle,
            Config config,
            String systemPrompt,
            String userPrompt,
            JsonNode jsonSchema,
            int maxTokens)
            throws InterruptedException {
        ObjectNode body = JSON.objectNode();
        body.set("messages", buildMessages(systemPrompt, userPrompt));
        body.set("chat_template_kwargs", JSON.objectNode().put("enable_thinking", false));
        body.put("temperature", 0);
        body.put("max_tokens", maxTokens);

        ObjectNode schemaSpec = JSON.objectNode();
        schemaSpec.put("name", "answer");
        schemaSpec.set("schema", jsonSchema.deepCopy());
        ObjectNode responseFormat = JSON.objectNode();
        responseFormat.put("type", "json_schema");
        responseFormat.set("json_schema", schemaSpec);
        body.set("response_format", responseFormat);

        HttpResponse<String> response = sendPost(
                handle, "/v1/chat/completions", body, config.requestTimeoutSeconds());

        int status = response.statusCode();
        if (status == 400 && isContextSizeExceeded(response.body())) {
            throw new IllegalArgumentException("Prompt exceeds Qwen context size ("
                    + config.contextSize() + "): " + snippet(response.body()));
        }
        if (status != 200) {
            if (status >= 500) {
                teardownActiveServer();
            }
            throw new IllegalStateException("Qwen completion HTTP " + status + ": " + snippet(response.body()));
        }

        JsonNode root = parseStrictJson(response.body(), "/v1/chat/completions response");
        JsonNode choices = root.get("choices");
        if (choices == null || !choices.isArray() || choices.isEmpty()) {
            throw new IllegalStateException("Qwen completion response missing non-empty 'choices'");
        }
        JsonNode choice = choices.get(0);
        String finishReason = choice.path("finish_reason").asText(null);
        if (!"stop".equals(finishReason)) {
            throw new IllegalStateException("Qwen completion did not stop cleanly; finish_reason=" + finishReason);
        }
        JsonNode contentNode = choice.path("message").path("content");
        if (!contentNode.isTextual()) {
            throw new IllegalStateException("Qwen completion missing textual message.content");
        }
        return parseStrictJson(contentNode.textValue(), "Qwen message.content");
    }

    private HttpResponse<String> sendPost(
            ServerHandle handle, String path, ObjectNode payload, int requestTimeoutSeconds)
            throws InterruptedException {
        String encoded;
        try {
            encoded = STRICT_JSON.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize JSON request for " + path, e);
        }

        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + handle.server().port() + path))
                .timeout(Duration.ofSeconds(requestTimeoutSeconds))
                .header("Authorization", "Bearer " + handle.apiKey())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(encoded, StandardCharsets.UTF_8))
                .build();

        CompletableFuture<HttpResponse<String>> pending =
                httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        try {
            return pending.get(requestTimeoutSeconds, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            pending.cancel(true);
            teardownActiveServer();
            throw e;
        } catch (TimeoutException e) {
            pending.cancel(true);
            teardownActiveServer();
            throw new IllegalStateException("Qwen local server request to " + path
                    + " timed out after " + requestTimeoutSeconds + "s", e);
        } catch (ExecutionException e) {
            teardownActiveServer();
            Throwable cause = e.getCause();
            throw new IllegalStateException("Qwen local server request to " + path + " failed: "
                    + (cause == null ? e.getMessage() : cause.getMessage()), cause == null ? e : cause);
        }
    }

    private void teardownActiveServer() {
        synchronized (processLock) {
            if (activeServer != null) {
                closeQuietly(activeServer);
                activeServer = null;
                activeApiKey = null;
            }
        }
    }

    private static void closeQuietly(StartedServer server) {
        try {
            server.close();
        } catch (Exception ignored) {
            // Best-effort process cleanup.
        }
    }

    private static JsonNode buildMessages(String systemPrompt, String userPrompt) {
        var messages = JSON.arrayNode();
        messages.addObject().put("role", "system").put("content", systemPrompt);
        messages.addObject().put("role", "user").put("content", userPrompt);
        return messages;
    }

    private static JsonNode parseStrictJson(String raw, String context) {
        try {
            JsonNode tree = STRICT_JSON.readTree(raw);
            if (tree == null || tree.isMissingNode()) {
                throw new IllegalStateException("Empty JSON in " + context);
            }
            return tree;
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Invalid JSON in " + context + ": " + e.getMessage(), e);
        }
    }

    private static boolean isContextSizeExceeded(String body) {
        if (body == null || body.isBlank()) {
            return false;
        }
        if (body.contains("exceed_context_size_error")) {
            return true;
        }
        try {
            JsonNode parsed = STRICT_JSON.readTree(body);
            String type = parsed.path("error").path("type").asText("");
            return "exceed_context_size_error".equals(type);
        } catch (JsonProcessingException ignored) {
            return false;
        }
    }

    private static String snippet(String text) {
        if (text == null) {
            return "";
        }
        return text.length() <= 350 ? text : text.substring(0, 350) + "...";
    }

    private ResolvedConfig resolveConfig() {
        JsonNode effective = settings.effective(PlanDSettings.GENERATOR_QWEN);
        if (effective == null || effective.isNull() || !effective.isObject()) {
            return ResolvedConfig.errorOf("Settings for '" + PlanDSettings.GENERATOR_QWEN + "' are invalid");
        }
        if (!effective.path("enabled").asBoolean(false)) {
            return ResolvedConfig.errorOf("Qwen local generator is disabled in settings");
        }
        Path executablePath = validateRegularFile(effective.path("executablePath"), "executablePath");
        if (executablePath == null) {
            return ResolvedConfig.errorOf("Qwen generator executablePath is missing or does not exist");
        }
        Path modelPath = validateRegularFile(effective.path("modelPath"), "modelPath");
        if (modelPath == null) {
            return ResolvedConfig.errorOf("Qwen generator modelPath is missing or does not exist");
        }
        int port = effective.path("port").asInt(-1);
        int contextSize = effective.path("contextSize").asInt(0);
        int threads = effective.path("threads").asInt(0);
        int maxTokens = effective.path("maxTokens").asInt(0);
        int startupTimeoutSeconds = effective.path("startupTimeoutSeconds").asInt(0);
        int queueTimeoutSeconds = effective.path("queueTimeoutSeconds").asInt(0);
        int requestTimeoutSeconds = effective.path("requestTimeoutSeconds").asInt(0);
        if (port < 0 || port > 65535
                || contextSize < 1 || threads < 1 || maxTokens < 1 || maxTokens > contextSize
                || startupTimeoutSeconds < 1 || queueTimeoutSeconds < 1 || requestTimeoutSeconds < 1) {
            return ResolvedConfig.errorOf("Qwen generator numeric settings are out of range");
        }
        return ResolvedConfig.ok(new Config(
                executablePath, modelPath, port, contextSize, threads, maxTokens,
                startupTimeoutSeconds, queueTimeoutSeconds, requestTimeoutSeconds));
    }

    private static Path validateRegularFile(JsonNode node, String field) {
        if (node == null || !node.isTextual() || node.textValue().isBlank()) {
            return null;
        }
        try {
            Path path = Path.of(node.textValue()).toAbsolutePath().normalize();
            return Files.isRegularFile(path) ? path : null;
        } catch (InvalidPathException e) {
            return null;
        }
    }

    public record Config(
            Path executablePath,
            Path modelPath,
            int port,
            int contextSize,
            int threads,
            int maxTokens,
            int startupTimeoutSeconds,
            int queueTimeoutSeconds,
            int requestTimeoutSeconds) {}

    public interface Starter {
        StartedServer start(Config config, String apiKey) throws IOException;
    }

    public interface StartedServer extends AutoCloseable {
        int port();

        boolean isAlive();

        String recentOutput();

        default Optional<Long> pid() {
            return Optional.empty();
        }

        @Override
        void close();
    }

    private record ServerHandle(StartedServer server, String apiKey) {}

    private record ResolvedConfig(Config config, Optional<String> error) {
        static ResolvedConfig ok(Config config) {
            return new ResolvedConfig(config, Optional.empty());
        }

        static ResolvedConfig errorOf(String message) {
            return new ResolvedConfig(null, Optional.of(message));
        }
    }

    private static final class ProcessStarter implements Starter {
        private static final ProcessStarter INSTANCE = new ProcessStarter();

        @Override
        public StartedServer start(Config config, String apiKey) throws IOException {
            int port = config.port() == 0 ? findFreeLoopbackPort() : config.port();
            List<String> command = List.of(
                    config.executablePath().toString(),
                    "-m", config.modelPath().toString(),
                    "--host", "127.0.0.1",
                    "--port", String.valueOf(port),
                    "--api-key", apiKey,
                    "-ngl", "0",
                    "--ctx-size", String.valueOf(config.contextSize()),
                    "--parallel", "1",
                    "--threads", String.valueOf(config.threads()),
                    "--no-context-shift");
            Process process = new ProcessBuilder(command)
                    .redirectErrorStream(true)
                    .start();
            return new ManagedProcess(process, port);
        }

        private static int findFreeLoopbackPort() throws IOException {
            try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
                return socket.getLocalPort();
            }
        }
    }

    private static final class ManagedProcess implements StartedServer {
        private final Process process;
        private final int port;
        private final Deque<String> ring = new ArrayDeque<>(OUTPUT_RING_LIMIT);
        private final Thread drainer;

        ManagedProcess(Process process, int port) {
            this.process = process;
            this.port = port;
            this.drainer = Thread.ofVirtual().name("qwen-server-drainer-" + process.pid()).start(() -> {
                try (var reader = new BufferedReader(
                        new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        synchronized (ring) {
                            if (ring.size() == OUTPUT_RING_LIMIT) {
                                ring.removeFirst();
                            }
                            ring.addLast(line);
                        }
                    }
                } catch (IOException ignored) {
                    // Process output closed.
                }
            });
        }

        @Override
        public int port() {
            return port;
        }

        @Override
        public boolean isAlive() {
            return process.isAlive();
        }

        @Override
        public Optional<Long> pid() {
            return Optional.of(process.pid());
        }

        @Override
        public String recentOutput() {
            List<String> lines;
            synchronized (ring) {
                lines = new ArrayList<>(ring);
            }
            return String.join(System.lineSeparator(), lines);
        }

        @Override
        public void close() {
            try {
                process.destroy();
                if (!process.waitFor(4, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                    process.waitFor(5, TimeUnit.SECONDS);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                process.destroyForcibly();
            } finally {
                drainer.interrupt();
            }
        }
    }
}
