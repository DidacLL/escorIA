package escoria.core.foundation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import escoria.core.FoundationAccess;
import escoria.core.PlanDSettings;
import escoria.core.Settings;
import escoria.core.text.QwenLocalGenerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QwenLocalGeneratorTest {
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final ObjectNode TEXT_SCHEMA = textSchema();

    @TempDir
    Path tempDir;

    @Test
    void reportsUnavailableWhenDisabledOrMissingFilesOrInvalidBounds() throws IOException {
        Settings defaults = FoundationAccess.newSettings(tempDir);
        PlanDSettings.register(defaults);
        try (QwenLocalGenerator disabled = new QwenLocalGenerator(defaults)) {
            assertTrue(disabled.unavailabilityReason().isPresent());
            assertThrows(IllegalStateException.class,
                    () -> disabled.completeJson("sys", "user", TEXT_SCHEMA));
        }

        Path dir = Files.createTempDirectory(tempDir, "invalid-bounds-");
        Path exe = dir.resolve("llama.exe");
        Path model = dir.resolve("qwen.gguf");
        Files.writeString(exe, "exe");
        Files.writeString(model, "gguf");
        Files.writeString(dir.resolve("generator-qwen.json"),
                qwenConfig(exe, model, 0, 512, 1024, 5, 5, 5).toString());
        Settings invalid = FoundationAccess.newSettings(dir);
        PlanDSettings.register(invalid);
        try (QwenLocalGenerator gen = new QwenLocalGenerator(invalid)) {
            assertTrue(gen.unavailabilityReason().isPresent());
        }
    }

    @Test
    void pollsHealthValidatesAuthHeadersPayloadAndReturnsStrictJson() throws Exception {
        AtomicInteger healthCount = new AtomicInteger();
        AtomicReference<JsonNode> capturedBody = new AtomicReference<>();
        AtomicReference<String> capturedAuth = new AtomicReference<>();
        AtomicBoolean closed = new AtomicBoolean();

        QwenLocalGenerator.Starter starter = (config, apiKey) -> startMockServer(config, apiKey, exchange -> {
            String path = exchange.getRequestURI().getPath();
            String auth = exchange.getRequestHeaders().getFirst("Authorization");
            if (!("Bearer " + apiKey).equals(auth)) {
                sendJson(exchange, 401, "{\"error\":\"unauthorized\"}");
                return;
            }
            if ("/health".equals(path)) {
                int n = healthCount.incrementAndGet();
                sendJson(exchange, n < 2 ? 503 : 200, "{\"status\":\"ok\"}");
                return;
            }
            if ("/apply-template".equals(path)) {
                sendJson(exchange, 200, "{\"prompt\":\"rendered\"}");
                return;
            }
            if ("/tokenize".equals(path)) {
                sendJson(exchange, 200, "{\"tokens\":[1,2,3]}");
                return;
            }
            if ("/v1/chat/completions".equals(path)) {
                capturedAuth.set(auth);
                capturedBody.set(MAPPER.readTree(exchange.getRequestBody()));
                sendJson(exchange, 200,
                        "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"text\\\":\\\"ok\\\"}\"}}]}");
                return;
            }
            sendJson(exchange, 404, "{}");
        }, closed);

        Settings settings = enabledQwenSettings(tempDir, 0, 4096, 512, 5, 5, 5);
        QwenLocalGenerator generator = new QwenLocalGenerator(settings, starter);
        assertTrue(generator.unavailabilityReason().isEmpty());

        try (generator) {
            JsonNode result = generator.completeJson("System rules", "Say ok", TEXT_SCHEMA);
            assertEquals("ok", result.path("text").asText());
            assertTrue(healthCount.get() >= 2);
            assertNotNull(capturedAuth.get());
            JsonNode sent = capturedBody.get();
            assertFalse(sent.path("chat_template_kwargs").path("enable_thinking").asBoolean(true));
            assertEquals(0, sent.path("temperature").asInt(-1));
            assertEquals(512, sent.path("max_tokens").asInt());
            assertEquals("json_schema", sent.path("response_format").path("type").asText());
        }
        assertTrue(closed.get());
        assertThrows(IllegalStateException.class, () -> generator.completeJson("s", "u", TEXT_SCHEMA));
    }

    @Test
    void enforcesBudgetChecksAndHandles404ApplyTemplateFallback() throws Exception {
        QwenLocalGenerator.Starter starter = (config, apiKey) -> startMockServer(config, apiKey, exchange -> {
            String path = exchange.getRequestURI().getPath();
            if ("/health".equals(path)) {
                sendJson(exchange, 200, "{\"status\":\"ok\"}");
            } else if ("/apply-template".equals(path)) {
                sendJson(exchange, 404, "{\"error\":\"not found\"}");
            } else if ("/tokenize".equals(path)) {
                // 3900 tokens + maxTokens(512) > contextSize(4096)
                var tokens = JSON.arrayNode();
                for (int i = 0; i < 3900; i++) tokens.add(i);
                sendJson(exchange, 200, JSON.objectNode().set("tokens", tokens).toString());
            } else {
                sendJson(exchange, 200, "{}");
            }
        }, new AtomicBoolean());

        Settings settings = enabledQwenSettings(tempDir, 0, 4096, 512, 5, 5, 5);
        try (QwenLocalGenerator generator = new QwenLocalGenerator(settings, starter)) {
            assertThrows(IllegalArgumentException.class,
                    () -> generator.completeJson("sys", "huge prompt", TEXT_SCHEMA, 512));
        }

        // Verify promptTokens + maxTokens does not overflow signed 32-bit int when contextSize == Integer.MAX_VALUE
        Path overflowDir = Files.createTempDirectory(tempDir, "overflow-");
        Settings maxCtxSettings = enabledQwenSettings(
                overflowDir, 0, Integer.MAX_VALUE, Integer.MAX_VALUE, 5, 5, 5);
        try (QwenLocalGenerator generator = new QwenLocalGenerator(maxCtxSettings, starter)) {
            assertThrows(IllegalArgumentException.class,
                    () -> generator.completeJson("sys", "prompt", TEXT_SCHEMA, Integer.MAX_VALUE));
        }
    }

    @Test
    void rejectsLengthTerminationBadJsonContextOverflowAndTearsDownOnTimeout() throws Exception {
        AtomicReference<String> mode = new AtomicReference<>("length");
        AtomicInteger startCount = new AtomicInteger();
        AtomicInteger closeCount = new AtomicInteger();
        CountDownLatch slowStarted = new CountDownLatch(1);
        CountDownLatch releaseSlow = new CountDownLatch(1);

        QwenLocalGenerator.Starter starter = (config, apiKey) -> {
            startCount.incrementAndGet();
            AtomicBoolean closedFlag = new AtomicBoolean();
            return startMockServer(config, apiKey, exchange -> {
                String path = exchange.getRequestURI().getPath();
                if ("/health".equals(path)) {
                    sendJson(exchange, 200, "{\"status\":\"ok\"}");
                } else if ("/apply-template".equals(path) || "/tokenize".equals(path)) {
                    sendJson(exchange, 404, "{}");
                } else if ("/v1/chat/completions".equals(path)) {
                    switch (mode.get()) {
                        case "length" -> sendJson(exchange, 200,
                                "{\"choices\":[{\"finish_reason\":\"length\",\"message\":{\"content\":\"{\\\"text\\\":\\\"hi\\\"}\"}}]}");
                        case "dup-json" -> sendJson(exchange, 200,
                                "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"text\\\":\\\"a\\\",\\\"text\\\":\\\"b\\\"}\"}}]}");
                        case "trailing-json" -> sendJson(exchange, 200,
                                "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"text\\\":\\\"a\\\"} trailing\"}}]}");
                        case "overflow-400" -> sendJson(exchange, 400,
                                "{\"error\":{\"type\":\"exceed_context_size_error\",\"message\":\"too big\"}}");
                        case "http-500" -> sendJson(exchange, 500, "{\"error\":\"boom\"}");
                        case "timeout" -> {
                            slowStarted.countDown();
                            try {
                                releaseSlow.await(5, TimeUnit.SECONDS);
                            } catch (InterruptedException ignored) {
                                Thread.currentThread().interrupt();
                            }
                            sendJson(exchange, 200,
                                    "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"text\\\":\\\"late\\\"}\"}}]}");
                        }
                        default -> sendJson(exchange, 200,
                                "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"text\\\":\\\"recovered\\\"}\"}}]}");
                    }
                }
            }, closedFlag, closeCount);
        };

        Settings settings = enabledQwenSettings(tempDir, 0, 4096, 512, 5, 1, 1);
        try (QwenLocalGenerator generator = new QwenLocalGenerator(settings, starter)) {
            assertThrows(IllegalStateException.class, () -> generator.completeJson("s", "u", TEXT_SCHEMA));
            mode.set("dup-json");
            assertThrows(IllegalStateException.class, () -> generator.completeJson("s", "u", TEXT_SCHEMA));
            mode.set("trailing-json");
            assertThrows(IllegalStateException.class, () -> generator.completeJson("s", "u", TEXT_SCHEMA));
            mode.set("overflow-400");
            assertThrows(IllegalArgumentException.class, () -> generator.completeJson("s", "u", TEXT_SCHEMA));
            mode.set("http-500");
            assertThrows(IllegalStateException.class, () -> generator.completeJson("s", "u", TEXT_SCHEMA));
            assertEquals(1, closeCount.get(), "HTTP 500 should tear down server");

            mode.set("timeout");
            assertThrows(IllegalStateException.class, () -> generator.completeJson("s", "u", TEXT_SCHEMA));
            assertTrue(closeCount.get() >= 2, "Timeout should tear down wedged server");
            releaseSlow.countDown();

            mode.set("ok");
            assertEquals("recovered", generator.completeJson("s", "u", TEXT_SCHEMA).path("text").asText());
            assertEquals(3, startCount.get());
        }
    }

    @Test
    void enforcesQueueTimeoutAcrossConcurrentRequests() throws Exception {
        CountDownLatch inFlight = new CountDownLatch(1);
        CountDownLatch unblock = new CountDownLatch(1);

        QwenLocalGenerator.Starter starter = (config, apiKey) -> startMockServer(config, apiKey, exchange -> {
            String path = exchange.getRequestURI().getPath();
            if ("/health".equals(path)) {
                sendJson(exchange, 200, "{\"status\":\"ok\"}");
            } else if ("/apply-template".equals(path) || "/tokenize".equals(path)) {
                sendJson(exchange, 404, "{}");
            } else if ("/v1/chat/completions".equals(path)) {
                inFlight.countDown();
                try {
                    unblock.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
                sendJson(exchange, 200,
                        "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{\\\"text\\\":\\\"first\\\"}\"}}]}");
            }
        }, new AtomicBoolean());

        Settings settings = enabledQwenSettings(tempDir, 0, 4096, 512, 5, 1, 5);
        try (QwenLocalGenerator generator = new QwenLocalGenerator(settings, starter);
             var executor = Executors.newSingleThreadExecutor()) {
            var firstFuture = executor.submit(() -> generator.completeJson("s", "u1", TEXT_SCHEMA));
            assertTrue(inFlight.await(5, TimeUnit.SECONDS));

            assertThrows(IllegalStateException.class, () -> generator.completeJson("s", "u2", TEXT_SCHEMA));
            unblock.countDown();
            assertEquals("first", firstFuture.get(5, TimeUnit.SECONDS).path("text").asText());
        }
    }

    @Test
    @EnabledIf("hasLocalQwenAssets")
    void runsRealLlamaServerCpuCompletionAndTerminatesChildProcess() throws Exception {
        Files.writeString(tempDir.resolve("generator-qwen.json"),
                qwenConfig(localLlamaExe(), localQwenModel(), 0, 4096, 128, 60, 60, 60).toString());
        Settings settings = FoundationAccess.newSettings(tempDir);
        PlanDSettings.register(settings);

        QwenLocalGenerator generator = new QwenLocalGenerator(settings);
        assertTrue(generator.unavailabilityReason().isEmpty());

        Long pid;
        try (generator) {
            JsonNode out = generator.completeJson(
                    "Reply concisely in JSON.",
                    "Echo the phrase: station ready.",
                    TEXT_SCHEMA,
                    64);
            assertTrue(out.path("text").isTextual());
            assertFalse(out.path("text").asText().isBlank());
            pid = generator.activePid().orElseThrow();
            assertTrue(ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false));
        }
        assertFalse(ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false));
    }

    static boolean hasLocalQwenAssets() {
        return Files.isRegularFile(localLlamaExe()) && Files.isRegularFile(localQwenModel());
    }

    private static Path localLlamaExe() {
        return Path.of("V:", "AI", "runtime", "llama.cpp", "llama-server.exe");
    }

    private static Path localQwenModel() {
        return Path.of("V:", "AI", "models", "Qwen3-0.6B-Q8_0.gguf");
    }

    private static Settings enabledQwenSettings(
            Path dir, int port, int contextSize, int maxTokens, int startupSec, int queueSec, int requestSec)
            throws IOException {
        Path exe = dir.resolve("llama-server.exe");
        Path model = dir.resolve("qwen.gguf");
        Files.writeString(exe, "stub-exe");
        Files.writeString(model, "stub-gguf");
        Files.writeString(dir.resolve("generator-qwen.json"),
                qwenConfig(exe, model, port, contextSize, maxTokens, startupSec, queueSec, requestSec).toString());
        Settings settings = FoundationAccess.newSettings(dir);
        PlanDSettings.register(settings);
        return settings;
    }

    private static ObjectNode qwenConfig(
            Path exe, Path model, int port, int contextSize, int maxTokens,
            int startupSec, int queueSec, int requestSec) {
        return JSON.objectNode()
                .put("enabled", true)
                .put("executablePath", exe.toString())
                .put("modelPath", model.toString())
                .put("port", port)
                .put("contextSize", contextSize)
                .put("threads", 2)
                .put("maxTokens", maxTokens)
                .put("startupTimeoutSeconds", startupSec)
                .put("queueTimeoutSeconds", queueSec)
                .put("requestTimeoutSeconds", requestSec);
    }

    private static ObjectNode textSchema() {
        ObjectNode props = JSON.objectNode();
        props.set("text", JSON.objectNode().put("type", "string"));
        ObjectNode schema = JSON.objectNode();
        schema.put("type", "object");
        schema.set("properties", props);
        schema.set("required", JSON.arrayNode().add("text"));
        schema.put("additionalProperties", false);
        return schema;
    }

    @FunctionalInterface
    private interface ExchangeHandler {
        void handle(HttpExchange exchange) throws IOException;
    }

    private static QwenLocalGenerator.StartedServer startMockServer(
            QwenLocalGenerator.Config config,
            String apiKey,
            ExchangeHandler handler,
            AtomicBoolean closedFlag) throws IOException {
        return startMockServer(config, apiKey, handler, closedFlag, new AtomicInteger());
    }

    private static QwenLocalGenerator.StartedServer startMockServer(
            QwenLocalGenerator.Config config,
            String apiKey,
            ExchangeHandler handler,
            AtomicBoolean closedFlag,
            AtomicInteger closeCount) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", config.port()), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", exchange -> {
            try {
                handler.handle(exchange);
            } catch (Exception e) {
                sendJson(exchange, 500, "{\"error\":\"" + e.getMessage() + "\"}");
            }
        });
        server.start();
        int actualPort = server.getAddress().getPort();
        return new QwenLocalGenerator.StartedServer() {
            private volatile boolean alive = true;

            @Override
            public int port() {
                return actualPort;
            }

            @Override
            public boolean isAlive() {
                return alive;
            }

            @Override
            public String recentOutput() {
                return "mock-server";
            }

            @Override
            public void close() {
                if (alive) {
                    alive = false;
                    closedFlag.set(true);
                    closeCount.incrementAndGet();
                    server.stop(0);
                }
            }
        };
    }

    private static void sendJson(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
