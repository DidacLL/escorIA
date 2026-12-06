package escoria.core.text;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import escoria.callable.CheckedWork;
import escoria.callable.Operation;
import escoria.callable.OperationLookup;
import escoria.callable.RuntimeBindings;
import escoria.core.FoundationAccess;
import escoria.core.PlanDSettings;
import escoria.core.Settings;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** Shared test fixtures and mock HTTP server helpers for escoria.core.text tests. */
final class TextTestSupport {
    static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    static final ObjectMapper MAPPER = new ObjectMapper();

    private TextTestSupport() {}

    static RuntimeBindings noopBindings() {
        return new RuntimeBindings() {
            @Override
            public OperationLookup operations() {
                return null;
            }

            @Override
            public <I, O> O observe(Operation<I, O> operation, I input, CheckedWork<O> body) throws Exception {
                return body.run();
            }

            @Override
            public void reportEffect(String description) {}
        };
    }

    static Settings defaultSettings(Path dir) {
        Settings settings = FoundationAccess.newSettings(dir);
        PlanDSettings.register(settings);
        return settings;
    }

    static Settings enabledQwenSettings(Path dir) throws IOException {
        return enabledQwenSettings(dir, 4096, 512, 5, 5, 5);
    }

    static Settings enabledQwenSettings(
            Path dir, int contextSize, int maxTokens, int startupSec, int queueSec, int requestSec)
            throws IOException {
        Path exe = dir.resolve("llama-server.exe");
        Path model = dir.resolve("qwen.gguf");
        Files.writeString(exe, "stub-exe");
        Files.writeString(model, "stub-gguf");
        Files.writeString(dir.resolve("generator-qwen.json"),
                qwenConfig(exe, model, 0, contextSize, maxTokens, startupSec, queueSec, requestSec).toString());
        Settings settings = FoundationAccess.newSettings(dir);
        PlanDSettings.register(settings);
        return settings;
    }

    static ObjectNode qwenConfig(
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

    static boolean hasLocalQwenAssets() {
        return Files.isRegularFile(localLlamaExe()) && Files.isRegularFile(localQwenModel());
    }

    static Path localLlamaExe() {
        return Path.of("V:", "AI", "runtime", "llama.cpp", "llama-server.exe");
    }

    static Path localQwenModel() {
        return Path.of("V:", "AI", "models", "Qwen3-0.6B-Q8_0.gguf");
    }

    @FunctionalInterface
    interface CompletionHandler {
        void handle(HttpExchange exchange, JsonNode requestBody) throws IOException;
    }

    static QwenLocalGenerator.Starter mockStarter(CompletionHandler completionHandler) {
        return (config, apiKey) -> startMockServer(config, apiKey, completionHandler);
    }

    static QwenLocalGenerator.StartedServer startMockServer(
            QwenLocalGenerator.Config config,
            String apiKey,
            CompletionHandler completionHandler) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", config.port()), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", exchange -> {
            try {
                String auth = exchange.getRequestHeaders().getFirst("Authorization");
                if (!("Bearer " + apiKey).equals(auth)) {
                    sendJson(exchange, 401, "{\"error\":\"unauthorized\"}");
                    return;
                }
                String path = exchange.getRequestURI().getPath();
                if ("/health".equals(path)) {
                    sendJson(exchange, 200, "{\"status\":\"ok\"}");
                } else if ("/apply-template".equals(path) || "/tokenize".equals(path)) {
                    sendJson(exchange, 404, "{}");
                } else if ("/v1/chat/completions".equals(path)) {
                    JsonNode body = MAPPER.readTree(exchange.getRequestBody());
                    completionHandler.handle(exchange, body);
                } else {
                    sendJson(exchange, 404, "{}");
                }
            } catch (Exception e) {
                sendJson(exchange, 500, "{\"error\":\"" + e.getMessage() + "\"}");
            }
        });
        server.start();
        int actualPort = server.getAddress().getPort();
        return new QwenLocalGenerator.StartedServer() {
            private final AtomicBoolean alive = new AtomicBoolean(true);

            @Override
            public int port() {
                return actualPort;
            }

            @Override
            public boolean isAlive() {
                return alive.get();
            }

            @Override
            public String recentOutput() {
                return "mock-server";
            }

            @Override
            public void close() {
                if (alive.compareAndSet(true, false)) {
                    server.stop(0);
                }
            }
        };
    }

    static void sendStopContent(HttpExchange exchange, String contentJson) throws IOException {
        ObjectNode message = JSON.objectNode().put("content", contentJson);
        ObjectNode choice = JSON.objectNode().put("finish_reason", "stop");
        choice.set("message", message);
        ObjectNode resp = JSON.objectNode();
        resp.set("choices", JSON.arrayNode().add(choice));
        sendJson(exchange, 200, resp.toString());
    }

    static void sendJson(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
