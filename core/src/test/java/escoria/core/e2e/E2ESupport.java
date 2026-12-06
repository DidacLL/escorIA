package escoria.core.e2e;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;
import com.fasterxml.jackson.datatype.jdk8.Jdk8Module;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import escoria.callable.learning.AllocationDestination;
import escoria.callable.learning.AllocationItem;
import escoria.callable.learning.AllocationRequest;
import escoria.callable.learning.AllocationResult;
import escoria.callable.learning.AllocationStatus;
import escoria.callable.learning.Placement;
import escoria.callable.semantic.DenseText;
import escoria.callable.semantic.E5Role;
import escoria.core.CoreServer;
import escoria.core.FoundationAccess;
import escoria.core.PlanDSettings;
import escoria.protocol.LocalProtocol;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Shared opaque-box E2E harness for Plan D tests.
 * Uses only public APIs (callable-api, LocalProtocol, CoreServer, FoundationAccess, PlanDSettings).
 */
public final class E2ESupport {
    public static final JsonNodeFactory JSON_FACTORY = JsonNodeFactory.instance;
    public static final ObjectMapper JSON = buildMapper();
    public static final Duration DEFAULT_REQUEST_TIMEOUT = Duration.ofSeconds(60);
    public static final Duration DEFAULT_EXECUTION_TIMEOUT = Duration.ofSeconds(180);

    public static final String FAMILY_RANK_TEXT = "escoria.callable.semantic.RankText";
    public static final String FAMILY_RETRIEVE_TEXT = "escoria.callable.semantic.RetrieveText";
    public static final String FAMILY_CHOOSE_TEXT = "escoria.callable.semantic.ChooseText";
    public static final String FAMILY_EXTRACT_EVIDENCE = "escoria.callable.text.ExtractEvidence";
    public static final String FAMILY_SUMMARIZE_TEXT = "escoria.callable.text.SummarizeText";
    public static final String FAMILY_REFORMULATE_TEXT = "escoria.callable.text.ReformulateText";
    public static final String FAMILY_CLASSIFY_EXAMPLES = "escoria.callable.learning.ClassifyExamples";

    public static final List<String> PLAN_D_FAMILIES = List.of(
            FAMILY_RANK_TEXT,
            FAMILY_RETRIEVE_TEXT,
            FAMILY_CHOOSE_TEXT,
            FAMILY_EXTRACT_EVIDENCE,
            FAMILY_SUMMARIZE_TEXT,
            FAMILY_REFORMULATE_TEXT,
            FAMILY_CLASSIFY_EXAMPLES
    );

    public static final List<String> ALL_36_OPERATIONS = List.of(
            "compare.exact", "compare.edit", "compare.tokens", "compare.e5",
            "represent.lexical", "represent.e5",
            "retrieve.lexical", "retrieve.e5",
            "rank.lexical", "rank.e5",
            "retrieve.prepared.lexical", "retrieve.prepared.e5",
            "choose.alias", "choose.ranked.lexical", "choose.ranked.e5", "choose.criterion.qwen",
            "judge.text-condition", "judge.support.qwen",
            "text.extract.regex", "text.extract.literal", "text.extract.qwen",
            "text.summarize.extractive", "text.summarize.qwen",
            "text.reformulate.lines", "text.reformulate.qwen",
            "classify.examples.nearest", "classify.examples.nb",
            "classify.nb.fit", "classify.nb.fitted",
            "estimate.mean", "estimate.median",
            "estimate.mean.update", "estimate.mean.prepared",
            "match.keys", "match.weighted", "allocate.feasible.search"
    );

    public static final List<String> ALL_36_OPERATION_IDS = ALL_36_OPERATIONS;

    /**
     * The 25 zero-config default-available CPU Operations (including {@code retrieve.prepared.e5}).
     * Together with 1 settings-gated CPU Operation ({@code choose.ranked.lexical}) and 10 optional
     * E5/Qwen Operations ({@code compare.e5}, {@code represent.e5}, {@code retrieve.e5},
     * {@code rank.e5}, {@code choose.ranked.e5}, {@code choose.criterion.qwen},
     * {@code judge.support.qwen}, {@code text.extract.qwen}, {@code text.summarize.qwen},
     * {@code text.reformulate.qwen}), these form the 36 total Plan D Operations.
     */
    public static final List<String> DEFAULT_AVAILABLE_25_OPERATIONS = List.of(
            "compare.exact", "compare.edit", "compare.tokens",
            "represent.lexical",
            "retrieve.lexical", "rank.lexical",
            "retrieve.prepared.lexical", "retrieve.prepared.e5",
            "choose.alias", "judge.text-condition",
            "text.extract.regex", "text.extract.literal",
            "text.summarize.extractive", "text.reformulate.lines",
            "classify.examples.nearest", "classify.examples.nb",
            "classify.nb.fit", "classify.nb.fitted",
            "estimate.mean", "estimate.median",
            "estimate.mean.update", "estimate.mean.prepared",
            "match.keys", "match.weighted", "allocate.feasible.search"
    );

    private E2ESupport() {}

    private static ObjectMapper buildMapper() {
        var wireModule = new SimpleModule()
                .addSerializer(BigDecimal.class, new StdSerializer<BigDecimal>(BigDecimal.class) {
                    @Override
                    public void serialize(BigDecimal value, JsonGenerator gen, SerializerProvider provider)
                            throws IOException {
                        gen.writeString(value.toPlainString());
                    }
                })
                .addSerializer(Path.class, new StdSerializer<Path>(Path.class) {
                    @Override
                    public void serialize(Path value, JsonGenerator gen, SerializerProvider provider)
                            throws IOException {
                        gen.writeString(value.toString());
                    }
                });
        var jsonFactory = JsonFactory.builder()
                .streamReadConstraints(StreamReadConstraints.builder().maxStringLength(Integer.MAX_VALUE).build())
                .build();
        return JsonMapper.builder(jsonFactory)
                .addModule(new Jdk8Module())
                .addModule(new JavaTimeModule())
                .addModule(wireModule)
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .build();
    }

    public static ObjectMapper mapper() {
        return JSON;
    }

    public static ObjectNode obj() {
        return JSON_FACTORY.objectNode();
    }

    public static ArrayNode arr() {
        return JSON_FACTORY.arrayNode();
    }

    public static JsonNode toJson(Object value) {
        return JSON.valueToTree(value);
    }

    public static <T> T fromJson(JsonNode node, Class<T> type) {
        try {
            return JSON.treeToValue(node, type);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to deserialize " + type.getName() + " from " + node, e);
        }
    }

    public static void writeJson(Path file, JsonNode node) throws IOException {
        if (file.getParent() != null) {
            Files.createDirectories(file.getParent());
        }
        Files.writeString(file, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(node), StandardCharsets.UTF_8);
    }

    public static JsonNode readJson(Path file) throws IOException {
        return JSON.readTree(Files.readString(file, StandardCharsets.UTF_8));
    }

    // ---- Local Asset Guards (@EnabledIf) ----

    public static Path localE5AssetsDir() {
        String prop = System.getProperty("escoria.e5.dir");
        if (prop != null && !prop.isBlank()) {
            return Path.of(prop.strip());
        }
        String localAppData = System.getenv("LOCALAPPDATA");
        if (localAppData == null || localAppData.isBlank()) {
            return null;
        }
        return Path.of(localAppData, "Temp", "escoria-38-6892d539ef3b49be9415cb865c293622-assets");
    }

    public static Path localE5Dir() {
        return localE5AssetsDir();
    }

    public static boolean hasLocalE5Assets() {
        Path dir = localE5AssetsDir();
        if (dir == null || !Files.isDirectory(dir)) {
            return false;
        }
        if (!Files.isRegularFile(dir.resolve("tokenizer.json"))) {
            return false;
        }
        return Files.isRegularFile(dir.resolve("model_quantized.onnx"))
                || Files.isRegularFile(dir.resolve("onnx").resolve("model_quantized.onnx"))
                || Files.isRegularFile(dir.resolve("e5.onnx"));
    }

    public static Path localQwenExe() {
        String prop = System.getProperty("escoria.qwen.exe");
        if (prop != null && !prop.isBlank()) {
            return Path.of(prop.strip());
        }
        return Path.of("V:", "AI", "runtime", "llama.cpp", "llama-server.exe");
    }

    public static Path localQwenModel() {
        String prop = System.getProperty("escoria.qwen.model");
        if (prop != null && !prop.isBlank()) {
            return Path.of(prop.strip());
        }
        return Path.of("V:", "AI", "models", "Qwen3-0.6B-Q8_0.gguf");
    }

    public static boolean hasLocalQwenAssets() {
        return Files.isRegularFile(localQwenExe()) && Files.isRegularFile(localQwenModel());
    }

    public static boolean hasLocalE5AndQwenAssets() {
        return hasLocalE5Assets() && hasLocalQwenAssets();
    }

    // ---- PlanDSettings & Family Preferences File Seeding ----

    public static ObjectNode rankedChoiceConfig(Double minimum, Double lead) {
        ObjectNode node = obj();
        if (minimum == null) node.putNull("minimum"); else node.put("minimum", minimum);
        if (lead == null) node.putNull("lead"); else node.put("lead", lead);
        return node;
    }

    public static void seedRankedLexical(Path appData, Double minimum, Double lead) throws IOException {
        writeJson(appData.resolve("choose-ranked-lexical.json"), rankedChoiceConfig(minimum, lead));
    }

    public static void seedRankedE5(Path appData, Double minimum, Double lead) throws IOException {
        writeJson(appData.resolve("choose-ranked-e5.json"), rankedChoiceConfig(minimum, lead));
    }

    public static void seedNearest(Path appData, double minimum, double margin) throws IOException {
        writeJson(appData.resolve("classify-examples-nearest.json"),
                obj().put("minimum", minimum).put("margin", margin));
    }

    public static void seedNb(Path appData, double minimumLogLead) throws IOException {
        writeJson(appData.resolve("classify-nb.json"), obj().put("minimumLogLead", minimumLogLead));
    }

    public static ObjectNode e5Config(boolean enabled, Path modelDir, int threads) {
        ObjectNode node = obj().put("enabled", enabled);
        if (modelDir == null) node.putNull("modelDirectory"); else node.put("modelDirectory", modelDir.toString());
        node.put("threads", threads);
        return node;
    }

    public static void seedE5Enabled(Path appData, Path modelDir, int threads) throws IOException {
        writeJson(appData.resolve("encoder-e5.json"), e5Config(true, modelDir, threads));
    }

    public static void seedLocalE5Enabled(Path appData) throws IOException {
        Path dir = localE5AssetsDir();
        assertNotNull(dir, "Local E5 assets directory must exist");
        seedE5Enabled(appData, dir, 2);
    }

    public static ObjectNode qwenConfig(boolean enabled, Path exe, Path model, int contextSize, int maxTokens) {
        ObjectNode node = obj().put("enabled", enabled);
        if (exe == null) node.putNull("executablePath"); else node.put("executablePath", exe.toString());
        if (model == null) node.putNull("modelPath"); else node.put("modelPath", model.toString());
        node.put("port", 0)
                .put("contextSize", contextSize)
                .put("threads", 4)
                .put("maxTokens", maxTokens)
                .put("startupTimeoutSeconds", 60)
                .put("queueTimeoutSeconds", 120)
                .put("requestTimeoutSeconds", 120);
        return node;
    }

    public static void seedLocalQwenEnabled(Path appData, int contextSize, int maxTokens) throws IOException {
        writeJson(appData.resolve("generator-qwen.json"),
                qwenConfig(true, localQwenExe(), localQwenModel(), contextSize, maxTokens));
    }

    public static void seedLocalQwenEnabled(Path appData) throws IOException {
        seedLocalQwenEnabled(appData, 4096, 512);
    }

    /**
     * Enables generator.qwen using empty regular placeholder files so Qwen short-circuit paths
     * can be verified offline without spawning llama-server.
     */
    public static void seedPlaceholderQwenEnabled(Path appData) throws IOException {
        Path placeholders = appData.resolve("placeholders");
        Files.createDirectories(placeholders);
        Path exe = placeholders.resolve("llama-server.exe");
        Path model = placeholders.resolve("qwen.gguf");
        Files.writeString(exe, "placeholder-exe", StandardCharsets.UTF_8);
        Files.writeString(model, "placeholder-gguf", StandardCharsets.UTF_8);
        writeJson(appData.resolve("generator-qwen.json"), qwenConfig(true, exe, model, 4096, 512));
    }

    public static void seedStopwords(Path appData, Map<String, Path> filesByLanguage) throws IOException {
        ObjectNode map = obj();
        filesByLanguage.forEach((tag, path) -> map.put(tag, path.toString()));
        writeJson(appData.resolve("summarize-stopwords.json"), obj().set("filesByLanguage", map));
    }

    public static Path writeStopwordsFile(Path dir, String filename, List<String> words) throws IOException {
        Files.createDirectories(dir);
        Path file = dir.resolve(filename);
        Files.write(file, words, StandardCharsets.UTF_8);
        return file;
    }

    public static void enableQwenWithPlaceholders(CoreHarness harness, Path tempDir) throws IOException {
        Files.createDirectories(tempDir);
        Path exe = tempDir.resolve("fake-llama-server.exe");
        Path model = tempDir.resolve("fake-qwen.gguf");
        if (!Files.exists(exe)) {
            Files.write(exe, new byte[0]);
        }
        if (!Files.exists(model)) {
            Files.write(model, new byte[0]);
        }
        harness.saveAndRestart(PlanDSettings.GENERATOR_QWEN, qwenConfig(true, exe, model, 4096, 512));
    }

    public static void enableRealE5(CoreHarness harness) throws IOException {
        Path dir = localE5AssetsDir();
        assertNotNull(dir, "Local E5 assets directory must exist");
        harness.saveAndRestart(PlanDSettings.ENCODER_E5, e5Config(true, dir, 2));
    }

    public static void enableRealQwen(CoreHarness harness) throws IOException {
        harness.saveAndRestart(PlanDSettings.GENERATOR_QWEN,
                qwenConfig(true, localQwenExe(), localQwenModel(), 4096, 512));
    }

    public static void seedFamilyPreferences(Path appData, Map<String, String> preferences) throws IOException {
        ObjectNode root = obj();
        preferences.forEach(root::put);
        writeJson(appData.resolve("family-preferences.json"), root);
    }

    // ---- Synthetic DenseText & Witness Helpers ----

    public static DenseText syntheticDenseText(E5Role role, double... leadingComponents) {
        double sumSq = 0.0;
        for (double v : leadingComponents) {
            sumSq += v * v;
        }
        assertTrue(sumSq > 0.0, "Synthetic DenseText needs non-zero components");
        double norm = Math.sqrt(sumSq);
        float[] vec = new float[384];
        for (int i = 0; i < leadingComponents.length && i < 384; i++) {
            vec[i] = (float) (leadingComponents[i] / norm);
        }
        return new DenseText(role, vec);
    }

    public static DenseText unitVector(E5Role role, int activeIndex) {
        assertTrue(activeIndex >= 0 && activeIndex < 384,
                "activeIndex must be in [0, 384), got " + activeIndex);
        float[] vec = new float[384];
        vec[activeIndex] = 1.0f;
        return new DenseText(role, vec);
    }

    public static DenseText unitVector(E5Role role, double... components) {
        return syntheticDenseText(role, components);
    }

    public static double dot(float[] a, float[] b) {
        assertEquals(a.length, b.length, "Vector lengths must match");
        double sum = 0.0;
        for (int i = 0; i < a.length; i++) {
            sum += (double) a[i] * b[i];
        }
        return sum;
    }

    public static void assertUnitDenseVector(DenseText dense) {
        float[] values = dense.values();
        assertEquals(384, values.length);
        double sq = 0.0;
        for (float v : values) {
            assertTrue(Float.isFinite(v), "Expected finite vector component");
            sq += (double) v * v;
        }
        double norm = Math.sqrt(sq);
        assertTrue(Math.abs(norm - 1.0) <= 1e-4, "Expected unit L2 norm within 1e-4, got " + norm);
    }

    public static void assertFeasibleAllocationWitness(AllocationRequest request, AllocationResult result) {
        assertEquals(AllocationStatus.FEASIBLE, result.status(), "Expected FEASIBLE status");
        List<AllocationItem> items = request.items();
        List<Placement> placements = result.placements();
        assertEquals(items.size(), placements.size(), "Every item must be placed once");

        Map<String, BigInteger> capacities = new HashMap<>();
        for (AllocationDestination dest : request.destinations()) {
            capacities.put(dest.id(), BigInteger.valueOf(dest.capacity()));
        }
        Map<String, BigInteger> used = new HashMap<>();
        for (int i = 0; i < items.size(); i++) {
            AllocationItem item = items.get(i);
            Placement placement = placements.get(i);
            assertEquals(item.id(), placement.itemId(), "Placements must preserve original item order");
            assertTrue(item.eligibleDestinations().contains(placement.destinationId()),
                    "Destination " + placement.destinationId() + " is not eligible for item " + item.id());
            used.merge(placement.destinationId(), BigInteger.valueOf(item.demand()), BigInteger::add);
        }
        for (var entry : used.entrySet()) {
            BigInteger cap = capacities.get(entry.getKey());
            assertNotNull(cap, "Unknown destination in placement: " + entry.getKey());
            assertTrue(entry.getValue().compareTo(cap) <= 0,
                    "Destination " + entry.getKey() + " overloaded: used=" + entry.getValue() + ", cap=" + cap);
        }
    }

    // ---- Direct Java FoundationAccess Helper ----

    public static FoundationAccess.CoreRuntimeHandle newDirectRuntime(Path appData) throws IOException {
        return FoundationAccess.newRuntime(appData, event -> {});
    }

    // ---- JSON Builders for Common Records ----

    public static ObjectNode candidate(String id, String text, String... aliases) {
        ArrayNode aliasArr = arr();
        for (String alias : aliases) {
            aliasArr.add(alias);
        }
        ObjectNode node = obj().put("id", id).put("text", text);
        node.set("aliases", aliasArr);
        return node;
    }

    public static ObjectNode textPart(String sourceId, String text) {
        return obj().put("sourceId", sourceId).put("text", text);
    }

    public static ObjectNode labeledText(String label, String text) {
        return obj().put("label", label).put("text", text);
    }

    // ---- Execution Inspection Helpers ----

    public record ExecutionOutcome(String executionId, ObjectNode inspectJson, JsonNode result) {
        public ObjectNode rootCall() {
            return E2ESupport.rootCall(inspectJson);
        }

        public List<ObjectNode> calls() {
            List<ObjectNode> list = new ArrayList<>();
            inspectJson.path("calls").forEach(node -> {
                if (node instanceof ObjectNode objNode) {
                    list.add(objNode);
                }
            });
            return List.copyOf(list);
        }

        public List<ObjectNode> childCallsOf(String parentCallId) {
            return E2ESupport.childCalls(inspectJson, parentCallId);
        }
    }

    public record FailureOutcome(boolean preExecutionRefusal, String errorMessage, ObjectNode inspectJson) {}

    public static ObjectNode rootCall(ObjectNode inspection) {
        for (JsonNode node : inspection.path("calls")) {
            if (node.path("parentCallId").isNull()) {
                return (ObjectNode) node;
            }
        }
        return fail("No root call found in inspection: " + inspection);
    }

    public static List<ObjectNode> childCalls(ObjectNode inspection, String parentCallId) {
        List<ObjectNode> children = new ArrayList<>();
        for (JsonNode node : inspection.path("calls")) {
            if (parentCallId.equals(node.path("parentCallId").asText(null))) {
                children.add((ObjectNode) node);
            }
        }
        return children;
    }

    // ---- Loopback IPC Client & CoreHarness ----

    public static final class IpcClient implements AutoCloseable {
        private final Socket socket;
        private final LocalProtocol protocol;
        private final AtomicInteger nextId = new AtomicInteger(1);
        private final ConcurrentHashMap<String, CompletableFuture<ObjectNode>> pending = new ConcurrentHashMap<>();
        private final BlockingQueue<ObjectNode> events = new LinkedBlockingQueue<>();
        private final Thread readerThread;
        private volatile boolean closed;

        public IpcClient(int port) throws IOException {
            this.socket = new Socket(InetAddress.getLoopbackAddress(), port);
            this.socket.setSoTimeout(0);
            this.protocol = new LocalProtocol(socket);
            this.readerThread = Thread.ofVirtual().name("e2e-ipc-reader").start(this::readLoop);
        }

        private void readLoop() {
            try {
                ObjectNode msg;
                while ((msg = protocol.read()) != null) {
                    String kind = msg.path("kind").asText();
                    if ("response".equals(kind)) {
                        String id = msg.path("id").asText();
                        CompletableFuture<ObjectNode> future = pending.remove(id);
                        if (future != null) {
                            future.complete(msg);
                        }
                    } else if ("event".equals(kind)) {
                        events.offer(msg);
                    }
                }
            } catch (IOException ignored) {
                // Socket closed or server stopped
            } finally {
                IOException eof = new IOException("IPC connection closed");
                pending.forEach((id, future) -> future.completeExceptionally(eof));
                pending.clear();
            }
        }

        public ObjectNode sendRaw(String method, ObjectNode params, Duration timeout) throws IOException {
            String id = "req-" + nextId.getAndIncrement();
            CompletableFuture<ObjectNode> future = new CompletableFuture<>();
            pending.put(id, future);
            ObjectNode req = LocalProtocol.request(id, method, params == null ? obj() : params);
            try {
                synchronized (protocol) {
                    protocol.write(req);
                }
            } catch (IOException e) {
                pending.remove(id);
                throw e;
            }
            try {
                return future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted waiting for response to " + method, e);
            } catch (TimeoutException e) {
                pending.remove(id);
                throw new IOException("Timed out waiting for response to " + method, e);
            } catch (ExecutionException e) {
                throw new IOException("Failed waiting for response to " + method, e.getCause());
            }
        }

        public ObjectNode request(String method, ObjectNode params) throws IOException {
            return request(method, params, DEFAULT_REQUEST_TIMEOUT);
        }

        public ObjectNode request(String method, ObjectNode params, Duration timeout) throws IOException {
            ObjectNode response = sendRaw(method, params, timeout);
            assertTrue(response.path("ok").asBoolean(false),
                    "Expected ok=true for " + method + ", got: " + response);
            JsonNode result = response.get("result");
            if (result instanceof ObjectNode objNode) {
                return objNode;
            }
            return obj().set("value", result);
        }

        public String expectError(String method, ObjectNode params) throws IOException {
            ObjectNode response = sendRaw(method, params, DEFAULT_REQUEST_TIMEOUT);
            assertFalse(response.path("ok").asBoolean(true),
                    "Expected ok=false error for " + method + ", got: " + response);
            return response.path("error").path("message").asText("");
        }

        public ObjectNode pollEvent(Duration timeout) throws InterruptedException {
            return events.poll(timeout.toMillis(), TimeUnit.MILLISECONDS);
        }

        public void drainEvents() {
            events.clear();
        }

        @Override
        public void close() throws IOException {
            if (closed) {
                return;
            }
            closed = true;
            try {
                socket.close();
            } finally {
                try {
                    readerThread.join(2000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    public static final class CoreHarness implements AutoCloseable {
        private final Path appData;
        private CoreServer server;
        private Thread serverThread;
        private IpcClient client;

        private CoreHarness(Path appData) throws IOException {
            this.appData = appData.toAbsolutePath().normalize();
            startServer();
        }

        public static CoreHarness start(Path appData) throws IOException {
            return new CoreHarness(appData);
        }

        private void startServer() throws IOException {
            this.server = new CoreServer(appData);
            this.serverThread = Thread.ofVirtual().name("e2e-core-server").start(() -> {
                try {
                    server.serve();
                } catch (IOException ignored) {
                    // Closed during teardown/restart
                }
            });
            this.client = new IpcClient(server.port());
        }

        public Path appData() {
            return appData;
        }

        public int port() {
            return server.port();
        }

        public IpcClient client() {
            return client;
        }

        public IpcClient connectAdditionalClient() throws IOException {
            return new IpcClient(server.port());
        }

        public void restart() throws IOException {
            stopServer();
            startServer();
        }

        public void detachAndReconnect() throws IOException {
            if (client != null) {
                client.close();
            }
            this.client = new IpcClient(server.port());
        }

        private void stopServer() throws IOException {
            try {
                if (client != null) {
                    try {
                        client.sendRaw("core.stop", obj(), Duration.ofSeconds(5));
                    } catch (IOException ignored) {
                        // Ignore if already closing
                    }
                    client.close();
                }
            } finally {
                if (server != null) {
                    server.close();
                }
                if (serverThread != null) {
                    try {
                        serverThread.join(5000);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
            }
        }

        // ---- Protocol convenience methods ----

        public ObjectNode listOperations() throws IOException {
            return client.request("operation.list", obj());
        }

        public ObjectNode findOperation(String operationId) throws IOException {
            ObjectNode list = listOperations();
            for (JsonNode op : list.path("operations")) {
                if (operationId.equals(op.path("operationId").asText())) {
                    return (ObjectNode) op;
                }
            }
            return fail("Operation not found in operation.list: " + operationId);
        }

        public ObjectNode findFamily(String familyName) throws IOException {
            ObjectNode list = listOperations();
            for (JsonNode fam : list.path("families")) {
                if (familyName.equals(fam.path("family").asText())) {
                    return (ObjectNode) fam;
                }
            }
            return fail("Family not found in operation.list: " + familyName);
        }

        public ObjectNode family(String familyName) throws IOException {
            return findFamily(familyName);
        }

        public boolean isAvailable(String operationId) throws IOException {
            return findOperation(operationId).path("available").asBoolean(false);
        }

        public String unavailableReason(String operationId) throws IOException {
            ObjectNode op = findOperation(operationId);
            return op.hasNonNull("reason") ? op.get("reason").asText() : null;
        }

        public Set<String> availableFamilyIds(String familyName) throws IOException {
            ObjectNode fam = findFamily(familyName);
            Set<String> ids = new HashSet<>();
            fam.path("availableIds").forEach(n -> ids.add(n.asText()));
            return ids;
        }

        public List<String> familyAvailableIds(String familyName) throws IOException {
            ObjectNode fam = findFamily(familyName);
            List<String> ids = new ArrayList<>();
            fam.path("availableIds").forEach(n -> ids.add(n.asText()));
            return List.copyOf(ids);
        }

        public String familyPreferredId(String familyName) throws IOException {
            ObjectNode fam = findFamily(familyName);
            JsonNode pref = fam.get("preferredId");
            return (pref == null || pref.isNull()) ? null : pref.asText();
        }

        public ObjectNode getSettings(String group) throws IOException {
            return client.request("settings.get", obj().put("group", group));
        }

        public ObjectNode saveSettings(String group, JsonNode value) throws IOException {
            ObjectNode params = obj().put("group", group);
            params.set("value", value);
            return client.request("settings.save", params);
        }

        public ObjectNode saveAndRestart(String group, JsonNode value) throws IOException {
            ObjectNode saved = saveSettings(group, value);
            restart();
            return saved;
        }

        public ObjectNode saveFamilyPreferences(Map<String, String> prefs) throws IOException {
            ObjectNode node = obj();
            prefs.forEach((k, v) -> {
                if (v == null) node.putNull(k); else node.put(k, v);
            });
            return saveSettings("familyPreferences", node);
        }

        public ObjectNode listRoutines() throws IOException {
            return client.request("routine.list", obj());
        }

        public ObjectNode getRoutine(String routineId) throws IOException {
            return client.request("routine.get", obj().put("routineId", routineId));
        }

        public String saveRoutine(String displayName, ObjectNode declaration, String body) throws IOException {
            return saveRoutine(null, displayName, declaration, body);
        }

        public String saveRoutine(String existingRoutineId, String displayName, ObjectNode declaration, String body)
                throws IOException {
            ObjectNode params = obj()
                    .put("displayName", displayName)
                    .put("body", body);
            if (existingRoutineId != null) {
                params.put("routineId", existingRoutineId);
            }
            params.set("declaration", declaration);
            ObjectNode res = client.request("routine.save", params);
            return res.path("routineId").asText();
        }

        public String saveStandaloneRoutine(String displayName, Class<?> inputType, Class<?> outputType, String body)
                throws IOException {
            return saveRoutine(displayName,
                    obj().put("inputType", inputType.getName()).put("outputType", outputType.getName()),
                    body);
        }

        public String saveFamilyRoutine(String displayName, Class<?> familyType, String body) throws IOException {
            return saveRoutine(displayName, obj().put("family", familyType.getName()), body);
        }

        public String saveRoutine(String displayName, String familyFqcn, String body) throws IOException {
            return saveRoutine(null, displayName, obj().put("family", familyFqcn), body);
        }

        public String saveRoutine(String routineId, String displayName, String familyFqcn, String body)
                throws IOException {
            return saveRoutine(routineId, displayName, obj().put("family", familyFqcn), body);
        }

        public String saveRoutineTypes(String displayName, String inputTypeName, String outputTypeName, String body)
                throws IOException {
            return saveRoutine(displayName,
                    obj().put("inputType", inputTypeName).put("outputType", outputTypeName),
                    body);
        }

        public String invokeById(String operationId, JsonNode input) throws IOException {
            return invokeAsync(operationId, input);
        }

        public String invokeByFamily(String familyFqcn, String implementationIdOrNull, JsonNode input)
                throws IOException {
            return invokeFamilyAsync(familyFqcn, implementationIdOrNull, input);
        }

        public String invokeAsync(String operationId, JsonNode input) throws IOException {
            ObjectNode params = obj().put("operationId", operationId);
            params.set("arguments", obj().set("input", input));
            return client.request("operation.invoke", params).path("executionId").asText();
        }

        public String invokeFamilyAsync(String familyName, String implementationIdOrNull, JsonNode input)
                throws IOException {
            ObjectNode params = obj().put("family", familyName);
            if (implementationIdOrNull != null) {
                params.put("implementationId", implementationIdOrNull);
            }
            params.set("arguments", obj().set("input", input));
            return client.request("operation.invoke", params).path("executionId").asText();
        }

        public ObjectNode inspectExecution(String executionId) throws IOException {
            return client.request("execution.inspect", obj().put("executionId", executionId));
        }

        public ObjectNode listExecutions() throws IOException {
            return client.request("execution.list", obj());
        }

        public ObjectNode awaitExecution(String executionId) throws IOException {
            return awaitExecution(client, executionId, DEFAULT_EXECUTION_TIMEOUT);
        }

        public ObjectNode awaitExecution(IpcClient targetClient, String executionId, Duration timeout)
                throws IOException {
            Instant deadline = Instant.now().plus(timeout);
            while (Instant.now().isBefore(deadline)) {
                ObjectNode inspection = targetClient.request("execution.inspect", obj().put("executionId", executionId));
                String state = inspection.path("execution").path("state").asText();
                if ("returned".equals(state) || "failed".equals(state) || "noRecordedEnd".equals(state)) {
                    return inspection;
                }
                try {
                    targetClient.pollEvent(Duration.ofMillis(25));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Interrupted waiting for execution " + executionId, e);
                }
            }
            return fail("Timed out waiting for execution " + executionId);
        }

        public ObjectNode invokeAndExpectSuccess(String operationId, JsonNode input) throws IOException {
            String execId = invokeAsync(operationId, input);
            ObjectNode inspection = awaitExecution(execId);
            String state = inspection.path("execution").path("state").asText();
            assertEquals("returned", state,
                    "Expected execution to return cleanly for " + operationId + ", got: " + inspection);
            return inspection;
        }

        public JsonNode invokeResult(String operationId, JsonNode input) throws IOException {
            ObjectNode inspection = invokeAndExpectSuccess(operationId, input);
            return rootCall(inspection).get("result");
        }

        public <T> T invokeResultAs(String operationId, JsonNode input, Class<T> resultType) throws IOException {
            return fromJson(invokeResult(operationId, input), resultType);
        }

        public ObjectNode invokeFamilyAndExpectSuccess(String familyName, String implementationIdOrNull, JsonNode input)
                throws IOException {
            String execId = invokeFamilyAsync(familyName, implementationIdOrNull, input);
            ObjectNode inspection = awaitExecution(execId);
            String state = inspection.path("execution").path("state").asText();
            assertEquals("returned", state,
                    "Expected family execution to return cleanly for " + familyName + ", got: " + inspection);
            return inspection;
        }

        public JsonNode invokeFamilyResult(String familyName, String implementationIdOrNull, JsonNode input)
                throws IOException {
            ObjectNode inspection = invokeFamilyAndExpectSuccess(familyName, implementationIdOrNull, input);
            return rootCall(inspection).get("result");
        }

        public ObjectNode invokeAndExpectFailure(String operationId, JsonNode input) throws IOException {
            String execId = invokeAsync(operationId, input);
            ObjectNode inspection = awaitExecution(execId);
            String state = inspection.path("execution").path("state").asText();
            assertEquals("failed", state,
                    "Expected execution to fail for " + operationId + ", got: " + inspection);
            return inspection;
        }

        public ObjectNode invokeFamilyAndExpectFailure(String familyName, String implementationIdOrNull, JsonNode input)
                throws IOException {
            String execId = invokeFamilyAsync(familyName, implementationIdOrNull, input);
            ObjectNode inspection = awaitExecution(execId);
            String state = inspection.path("execution").path("state").asText();
            assertEquals("failed", state,
                    "Expected family execution to fail for " + familyName + ", got: " + inspection);
            return inspection;
        }

        public String expectInvokeError(String operationId, JsonNode input) throws IOException {
            ObjectNode params = obj().put("operationId", operationId);
            params.set("arguments", obj().set("input", input));
            return client.expectError("operation.invoke", params);
        }

        public String expectRawInvokeError(ObjectNode rawInvokeParams) throws IOException {
            return client.expectError("operation.invoke", rawInvokeParams);
        }

        public String expectFamilyInvokeError(String familyName, String implementationIdOrNull, JsonNode input)
                throws IOException {
            ObjectNode params = obj().put("family", familyName);
            if (implementationIdOrNull != null) {
                params.put("implementationId", implementationIdOrNull);
            }
            params.set("arguments", obj().set("input", input));
            return client.expectError("operation.invoke", params);
        }

        public String expectRequestError(String method, ObjectNode params) throws IOException {
            return client.expectError(method, params);
        }

        public ExecutionOutcome invokeAndAwaitSuccess(String operationId, JsonNode input) throws IOException {
            String execId = invokeAsync(operationId, input);
            ObjectNode inspection = awaitExecution(execId);
            String state = inspection.path("execution").path("state").asText();
            assertEquals("returned", state,
                    "Expected execution to return cleanly for " + operationId + ", got: " + inspection);
            return new ExecutionOutcome(execId, inspection, rootCall(inspection).get("result"));
        }

        public ExecutionOutcome invokeFamilyAndAwaitSuccess(
                String familyFqcn, String implementationIdOrNull, JsonNode input) throws IOException {
            String execId = invokeFamilyAsync(familyFqcn, implementationIdOrNull, input);
            ObjectNode inspection = awaitExecution(execId);
            String state = inspection.path("execution").path("state").asText();
            assertEquals("returned", state,
                    "Expected family execution to return cleanly for " + familyFqcn + ", got: " + inspection);
            return new ExecutionOutcome(execId, inspection, rootCall(inspection).get("result"));
        }

        public FailureOutcome invokeAndAwaitFailure(String operationId, JsonNode input) throws IOException {
            ObjectNode params = obj().put("operationId", operationId);
            params.set("arguments", obj().set("input", input));
            return invokeAndAwaitFailureParams(operationId, params);
        }

        public FailureOutcome invokeFamilyAndAwaitFailure(
                String familyFqcn, String implementationIdOrNull, JsonNode input) throws IOException {
            ObjectNode params = obj().put("family", familyFqcn);
            if (implementationIdOrNull != null) {
                params.put("implementationId", implementationIdOrNull);
            }
            params.set("arguments", obj().set("input", input));
            return invokeAndAwaitFailureParams(familyFqcn, params);
        }

        private FailureOutcome invokeAndAwaitFailureParams(String label, ObjectNode params) throws IOException {
            ObjectNode response = client.sendRaw("operation.invoke", params, DEFAULT_REQUEST_TIMEOUT);
            if (!response.path("ok").asBoolean(false)) {
                return new FailureOutcome(true, response.path("error").path("message").asText(""), null);
            }
            String execId = response.path("result").path("executionId").asText();
            ObjectNode inspection = awaitExecution(execId);
            String state = inspection.path("execution").path("state").asText();
            assertEquals("failed", state,
                    "Expected execution to fail for " + label + ", got: " + inspection);
            JsonNode exNode = rootCall(inspection).path("exception");
            String msg = exNode.hasNonNull("message") ? exNode.get("message").asText() : exNode.toString();
            return new FailureOutcome(false, msg, inspection);
        }

        @Override
        public void close() throws IOException {
            stopServer();
        }
    }
}
