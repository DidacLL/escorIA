package escoria.core.semantic;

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
import escoria.core.Operations;
import escoria.core.PlanDSettings;
import escoria.core.Settings;
import escoria.core.text.QwenLocalGenerator;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

/** Shared test helpers for M2 semantic selection unit, mock, integration, and real-asset suites. */
final class SemanticTestSupport {
    static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    static final ObjectMapper MAPPER = new ObjectMapper();

    private SemanticTestSupport() {}

    static final class TestRuntimeBindings implements RuntimeBindings {
        private final AtomicReference<Operations> operationsRef = new AtomicReference<>();

        void attach(Operations operations) {
            operationsRef.set(operations);
        }

        @Override
        public OperationLookup operations() {
            Operations ops = operationsRef.get();
            if (ops == null) {
                throw new IllegalStateException("Operations not attached");
            }
            return ops;
        }

        @Override
        public <I, O> O observe(Operation<I, O> operation, I input, CheckedWork<O> body) throws Exception {
            return body.run();
        }

        @Override
        public void reportEffect(String description) {
            // No-op in lightweight unit harness.
        }
    }

    static Operations newDefaultOperations(Path dir) throws IOException {
        Settings settings = FoundationAccess.newSettings(dir);
        PlanDSettings.register(settings);
        return newOperations(dir, settings, QwenLocalGenerator::new);
    }

    static Operations newOperations(
            Path dir,
            Settings settings,
            java.util.function.Function<Settings, QwenLocalGenerator> qwenFactory) {
        var bindings = new TestRuntimeBindings();
        var e5 = new E5Encoder(settings, dir.resolve("native"));
        var qwen = qwenFactory.apply(settings);
        var operations = FoundationAccess.newOperations(bindings, settings, e5, qwen);
        bindings.attach(operations);
        return operations;
    }

    static void writeLexicalChoicePolicy(Path dir, Double minimum, Double lead) throws IOException {
        ObjectNode node = JSON.objectNode();
        if (minimum == null) node.putNull("minimum");
        else node.put("minimum", minimum);
        if (lead == null) node.putNull("lead");
        else node.put("lead", lead);
        Files.writeString(dir.resolve("choose-ranked-lexical.json"), node.toString());
    }

    static void writeE5ChoicePolicy(Path dir, Double minimum, Double lead) throws IOException {
        ObjectNode node = JSON.objectNode();
        if (minimum == null) node.putNull("minimum");
        else node.put("minimum", minimum);
        if (lead == null) node.putNull("lead");
        else node.put("lead", lead);
        Files.writeString(dir.resolve("choose-ranked-e5.json"), node.toString());
    }

    static Settings enabledQwenSettings(Path dir, int maxTokens, int requestTimeoutSeconds) throws IOException {
        Path exe = dir.resolve("llama-server.exe");
        Path model = dir.resolve("qwen.gguf");
        Files.writeString(exe, "stub-exe");
        Files.writeString(model, "stub-gguf");
        Files.writeString(dir.resolve("generator-qwen.json"), qwenConfig(
                exe, model, 0, 4096, maxTokens, 5, 5, requestTimeoutSeconds).toString());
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

    static float[] basisVector(int... activeIndices) {
        float[] vec = new float[384];
        float weight = (float) (1.0 / Math.sqrt(activeIndices.length));
        for (int idx : activeIndices) {
            vec[idx] = weight;
        }
        return vec;
    }

    static float[] weightedVector(int idxA, double weightA, int idxB, double weightB) {
        double norm = Math.hypot(weightA, weightB);
        float[] vec = new float[384];
        vec[idxA] = (float) (weightA / norm);
        vec[idxB] = (float) (weightB / norm);
        return vec;
    }

    static ObjectNode invokeParams(String operationId, JsonNode input) {
        ObjectNode arguments = JSON.objectNode();
        arguments.set("input", input);
        ObjectNode params = JSON.objectNode();
        params.put("operationId", operationId);
        params.set("arguments", arguments);
        return params;
    }

    static ObjectNode invokeFamilyParams(String familyName, String implementationId, JsonNode input) {
        ObjectNode arguments = JSON.objectNode();
        arguments.set("input", input);
        ObjectNode params = JSON.objectNode();
        params.put("family", familyName);
        if (implementationId != null) {
            params.put("implementationId", implementationId);
        }
        params.set("arguments", arguments);
        return params;
    }

    static String latestExecutionId(FoundationAccess.CoreRuntimeHandle runtime) throws IOException {
        ObjectNode executions = runtime.request("execution.list", JSON.objectNode());
        return executions.path("executions").get(0).path("executionId").asText();
    }

    @FunctionalInterface
    interface ExchangeHandler {
        void handle(HttpExchange exchange) throws IOException;
    }

    static QwenLocalGenerator.StartedServer startMockServer(
            QwenLocalGenerator.Config config, ExchangeHandler handler) throws IOException {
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
                return "mock-qwen-server";
            }

            @Override
            public void close() {
                if (alive) {
                    alive = false;
                    server.stop(0);
                }
            }
        };
    }

    static void sendJson(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    static boolean hasLocalE5Assets() {
        Path assets = localE5AssetsDir();
        return assets != null
                && Files.isRegularFile(assets.resolve("e5.onnx"))
                && Files.isRegularFile(assets.resolve("tokenizer.json"));
    }

    static Path localE5AssetsDir() {
        String localAppData = System.getenv("LOCALAPPDATA");
        if (localAppData == null || localAppData.isBlank()) {
            return null;
        }
        return Path.of(localAppData, "Temp", "escoria-38-6892d539ef3b49be9415cb865c293622-assets");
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
}
