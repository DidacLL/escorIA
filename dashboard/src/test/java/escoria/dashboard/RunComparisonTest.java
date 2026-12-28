package escoria.dashboard;

import escoria.protocol.FieldDTO;
import escoria.protocol.LocalProtocol;
import escoria.protocol.OperationDTO;
import escoria.protocol.Request;
import escoria.protocol.Response;
import escoria.protocol.RunDTO;
import escoria.protocol.RunSummary;
import escoria.protocol.TypeDTO;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.control.TitledPane;
import javafx.scene.layout.GridPane;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.EOFException;
import java.io.IOException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RunComparisonTest {

    private static final ObjectMapper JSON = JsonMapper.builder().build();

    private static final String OP_RANK = "escoria.operations.ranking.LexicalRank";
    private static final String OP_SIM = "escoria.operations.similarity.JaccardTextSimilarity";
    private static final String OP_EVIDENCE = "escoria.routines.evidence.ExtractAndEvaluateRoutine";
    private static final String OP_HISTORICAL = "escoria.operations.legacy.RetiredAnalyzer";

    private static final String FAM_RANK = "escoria.families.Rank";
    private static final String FAM_SIM = "escoria.families.TextSimilarity";
    private static final String FAM_EVIDENCE = "escoria.families.EvidenceEvaluate";

    private RunComparison comparison;
    private MockCoreServer server;

    @BeforeAll
    static void initJavaFx() {
        try {
            Platform.startup(() -> {});
        } catch (IllegalStateException alreadyStarted) {
            // Toolkit already initialized in this JVM.
        } catch (UnsupportedOperationException noDisplay) {
            Assumptions.abort("JavaFX display unavailable in headless environment: " + noDisplay.getMessage());
        }
        Platform.setImplicitExit(false);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (comparison != null) {
            onFxThread(() -> {
                comparison.setObserving(false);
                return null;
            });
            comparison = null;
        }
        CoreRequest.close();
        if (server != null) {
            server.close();
            server = null;
        }
    }

    private static <T> T onFxThread(Supplier<T> action) {
        if (Platform.isFxApplicationThread()) {
            return action.get();
        }
        var future = new CompletableFuture<T>();
        Platform.runLater(() -> {
            try {
                future.complete(action.get());
            } catch (Throwable t) {
                future.completeExceptionally(t);
            }
        });
        try {
            return future.get(15, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        } catch (ExecutionException e) {
            throw new RuntimeException(e.getCause());
        } catch (TimeoutException e) {
            throw new RuntimeException("FX operation timed out", e);
        }
    }

    private static void waitUntil(BooleanSupplier condition, String description) {
        long deadline = System.currentTimeMillis() + 10_000L;
        while (System.currentTimeMillis() < deadline) {
            if (onFxThread(condition::getAsBoolean)) {
                return;
            }
            try {
                Thread.sleep(25);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException(e);
            }
        }
        assertTrue(onFxThread(condition::getAsBoolean), "Timed out waiting for: " + description);
    }

    private static TypeDTO scalar(String name) {
        return new TypeDTO(name, "", null, null, null);
    }

    private static TypeDTO listOf(TypeDTO element) {
        return new TypeDTO("java.util.List<" + element.name() + ">", "", element, null, null);
    }

    private static TypeDTO recordType(String name, List<FieldDTO> fields) {
        return new TypeDTO(name, "", null, fields, null);
    }

    private static List<OperationDTO> sampleOperations() {
        TypeDTO str = scalar("java.lang.String");
        TypeDTO intType = scalar("int");
        TypeDTO doubleType = scalar("double");

        OperationDTO rank = new OperationDTO(
            OP_RANK,
            "Lexical Rank",
            "Ranks candidates lexically",
            recordType("Rank.Input", List.of(
                new FieldDTO("query", "", str),
                new FieldDTO("candidates", "", listOf(str)),
                new FieldDTO("topK", "", intType)
            )),
            recordType("Rank.Result", List.of(
                new FieldDTO("matches", "", listOf(recordType("Rank.Match", List.of(
                    new FieldDTO("index", "", intType),
                    new FieldDTO("text", "", str),
                    new FieldDTO("score", "", doubleType)
                ))))
            )),
            List.of(FAM_RANK)
        );
        OperationDTO sim = new OperationDTO(
            OP_SIM,
            "Jaccard Text Similarity",
            "Compares two texts",
            recordType("TextSimilarity.Input", List.of(
                new FieldDTO("left", "", str),
                new FieldDTO("right", "", str)
            )),
            recordType("TextSimilarity.Result", List.of(
                new FieldDTO("score", "", doubleType)
            )),
            List.of(FAM_SIM)
        );
        OperationDTO evidence = new OperationDTO(
            OP_EVIDENCE,
            "Extract And Evaluate",
            "Evaluates claim against source text",
            recordType("EvidenceEvaluate.Input", List.of(
                new FieldDTO("sourceText", "", str),
                new FieldDTO("claim", "", str)
            )),
            recordType("EvidenceEvaluate.Result", List.of(
                new FieldDTO("verdict", "", str),
                new FieldDTO("score", "", scalar("java.lang.Double")),
                new FieldDTO("explanation", "", str)
            )),
            List.of(FAM_EVIDENCE)
        );
        return List.of(rank, sim, evidence);
    }

    private static final class MockCoreServer implements AutoCloseable {
        private final Path socketPath;
        private final ServerSocketChannel server;
        private final List<SocketChannel> clientSockets = Collections.synchronizedList(new ArrayList<>());
        private final Thread acceptThread;
        private volatile boolean closed;

        private final List<OperationDTO> operations;
        private final List<RunSummary> summaries;
        private final Map<UUID, RunDTO> runs;
        private volatile Function<UUID, RunDTO> getRunInterceptor;

        MockCoreServer(List<OperationDTO> operations, List<RunSummary> summaries, Map<UUID, RunDTO> runs)
            throws IOException {
            this.operations = operations;
            this.summaries = summaries;
            this.runs = runs;
            this.socketPath = Path.of(System.getProperty("java.io.tmpdir"))
                .resolve("escoria-cmp-" + UUID.randomUUID().toString().substring(0, 8) + ".sock");
            Files.deleteIfExists(this.socketPath);
            this.server = ServerSocketChannel.open(StandardProtocolFamily.UNIX);
            this.server.bind(UnixDomainSocketAddress.of(this.socketPath));
            CoreRequest.useSocket(this.socketPath);
            this.acceptThread = new Thread(this::acceptLoop, "comparison-mock-server");
            this.acceptThread.setDaemon(true);
            this.acceptThread.start();
        }

        void setGetRunInterceptor(Function<UUID, RunDTO> interceptor) {
            this.getRunInterceptor = interceptor;
        }

        private void acceptLoop() {
            while (!closed && server.isOpen()) {
                try {
                    SocketChannel socket = server.accept();
                    clientSockets.add(socket);
                    Thread handler = new Thread(() -> handleClient(socket), "comparison-mock-client");
                    handler.setDaemon(true);
                    handler.start();
                } catch (IOException e) {
                    if (!closed) {
                        break;
                    }
                }
            }
        }

        private void handleClient(SocketChannel socket) {
            try (socket) {
                while (!closed && socket.isOpen()) {
                    Request req;
                    try {
                        req = LocalProtocol.read(socket, Request.class);
                    } catch (EOFException eof) {
                        break;
                    }
                    Response resp = switch (req.method()) {
                        case "getOperations" -> new Response(JSON.valueToTree(operations), null);
                        case "getRunSummaries" -> new Response(JSON.valueToTree(summaries), null);
                        case "getRun" -> {
                            UUID id = JSON.treeToValue(req.arguments(), UUID.class);
                            Function<UUID, RunDTO> interceptor = getRunInterceptor;
                            RunDTO dto = interceptor != null ? interceptor.apply(id) : runs.get(id);
                            yield new Response(JSON.valueToTree(dto), null);
                        }
                        default -> new Response(null, "Unsupported method: " + req.method());
                    };
                    LocalProtocol.write(socket, resp);
                }
            } catch (IOException ignored) {
                // Closed on teardown.
            }
        }

        @Override
        public void close() throws Exception {
            closed = true;
            synchronized (clientSockets) {
                for (SocketChannel s : clientSockets) {
                    try {
                        s.close();
                    } catch (IOException ignored) {
                        // Ignore close errors.
                    }
                }
                clientSockets.clear();
            }
            server.close();
            acceptThread.join(2000);
            Files.deleteIfExists(socketPath);
        }
    }

    private static <T extends Node> List<T> findAll(Node root, Class<T> type) {
        var found = new ArrayList<T>();
        Set<Node> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        collect(root, type, found, seen);
        return found;
    }

    private static <T extends Node> void collect(Node node, Class<T> type, List<T> out, Set<Node> seen) {
        if (node == null || !seen.add(node)) {
            return;
        }
        if (type.isInstance(node)) {
            out.add(type.cast(node));
        }
        if (node instanceof SplitPane split) {
            for (Node item : split.getItems()) {
                collect(item, type, out, seen);
            }
        }
        if (node instanceof ScrollPane scroll && scroll.getContent() != null) {
            collect(scroll.getContent(), type, out, seen);
        }
        if (node instanceof TabPane tabs) {
            for (Tab tab : tabs.getTabs()) {
                if (tab.getContent() != null) {
                    collect(tab.getContent(), type, out, seen);
                }
            }
        }
        if (node instanceof TitledPane titled && titled.getContent() != null) {
            collect(titled.getContent(), type, out, seen);
        }
        if (node instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                collect(child, type, out, seen);
            }
        }
    }

    private static Button findButton(Node root, String text) {
        return findAll(root, Button.class).stream()
            .filter(b -> text.equals(b.getText()))
            .findFirst()
            .orElseThrow(() -> new AssertionError("Button not found: " + text));
    }

    @SuppressWarnings("unchecked")
    private static List<ComboBox<RunSummary>> slotSelectors(RunComparison view) {
        return findAll(view, ComboBox.class).stream()
            .map(cb -> (ComboBox<?>) cb)
            .filter(cb -> "Select Run".equals(cb.getPromptText()))
            .map(cb -> (ComboBox<RunSummary>) cb)
            .toList();
    }

    @SuppressWarnings("unchecked")
    private static ComboBox<String> findComboByPrompt(RunComparison view, String prompt) {
        return findAll(view, ComboBox.class).stream()
            .map(cb -> (ComboBox<?>) cb)
            .filter(cb -> prompt.equals(cb.getPromptText()))
            .map(cb -> (ComboBox<String>) cb)
            .findFirst()
            .orElseThrow(() -> new AssertionError("ComboBox not found with prompt: " + prompt));
    }

    @SuppressWarnings("unchecked")
    private static ComboBox<String> stateCombo(RunComparison view) {
        return findAll(view, ComboBox.class).stream()
            .map(cb -> (ComboBox<?>) cb)
            .filter(cb -> cb.getItems().contains("All states"))
            .map(cb -> (ComboBox<String>) cb)
            .findFirst()
            .orElseThrow(() -> new AssertionError("State filter ComboBox not found"));
    }

    private static List<Button> visibleRemoveButtons(RunComparison view) {
        return findAll(view, Button.class).stream()
            .filter(b -> "Remove".equals(b.getText()) && b.isVisible())
            .toList();
    }

    private static GridPane summaryGrid(RunComparison view) {
        return findAll(view, GridPane.class).stream()
            .filter(g -> g.getChildren().stream()
                .anyMatch(n -> n instanceof Label l && "Slot".equals(l.getText())))
            .findFirst()
            .orElseThrow(() -> new AssertionError("Comparison summary GridPane not found"));
    }

    private static List<String> gridRowTexts(GridPane grid, int row) {
        var cells = new ArrayList<String>();
        for (Node child : grid.getChildren()) {
            Integer r = GridPane.getRowIndex(child);
            if (r != null && r == row && child instanceof Label label) {
                cells.add(label.getText());
            }
        }
        return cells;
    }

    private static List<String> summaryLabels(RunComparison view) {
        return findAll(view, Label.class).stream()
            .filter(Label::isVisible)
            .map(Label::getText)
            .toList();
    }

    @Test
    void supportsThreeOrMoreSlotsAddRemoveAndDeduplicatedOpenRun() throws Exception {
        var ops = sampleOperations();
        Instant t0 = Instant.parse("2026-12-25T10:00:00Z");
        UUID id1 = UUID.randomUUID();
        UUID id2 = UUID.randomUUID();
        UUID id3 = UUID.randomUUID();
        UUID id4 = UUID.randomUUID();

        var summaries = List.of(
            new RunSummary(id1, "dashboard", OP_RANK, t0, t0.plusMillis(40), false),
            new RunSummary(id2, "dashboard", OP_RANK, t0.plusSeconds(1), t0.plusSeconds(1).plusMillis(85), false),
            new RunSummary(id3, "dashboard", OP_SIM, t0.plusSeconds(2), t0.plusSeconds(2).plusMillis(15), false),
            new RunSummary(id4, "dashboard", OP_EVIDENCE, t0.plusSeconds(3), t0.plusSeconds(3).plusMillis(50), false)
        );
        var runs = Map.of(
            id1, new RunDTO(id1, "dashboard", OP_RANK, JSON.valueToTree(Map.of("query", "a", "candidates", List.of("x"), "topK", 1)),
                List.of(), JSON.valueToTree(Map.of("matches", List.of(Map.of("index", 0, "text", "x", "score", 0.9)))), t0, t0.plusMillis(40), null, null),
            id2, new RunDTO(id2, "dashboard", OP_RANK, JSON.valueToTree(Map.of("query", "b", "candidates", List.of("x"), "topK", 1)),
                List.of(), JSON.valueToTree(Map.of("matches", List.of(Map.of("index", 0, "text", "x", "score", 0.7)))), t0.plusSeconds(1), t0.plusSeconds(1).plusMillis(85), null, null),
            id3, new RunDTO(id3, "dashboard", OP_SIM, JSON.valueToTree(Map.of("left", "abc", "right", "abd")),
                List.of(), JSON.valueToTree(Map.of("score", 0.5)), t0.plusSeconds(2), t0.plusSeconds(2).plusMillis(15), null, null),
            id4, new RunDTO(id4, "dashboard", OP_EVIDENCE, JSON.valueToTree(Map.of("sourceText", "s", "claim", "c")),
                List.of(), JSON.valueToTree(Map.of("verdict", "SUPPORTED", "score", 0.88, "explanation", "ok")), t0.plusSeconds(3), t0.plusSeconds(3).plusMillis(50), null, null)
        );

        server = new MockCoreServer(ops, summaries, runs);
        onFxThread(() -> {
            comparison = new RunComparison();
            return null;
        });

        // Default 2 slots have Remove hidden; Add Run creates Run C and exposes per-slot Remove.
        onFxThread(() -> {
            assertEquals(2, slotSelectors(comparison).size());
            assertEquals(0, visibleRemoveButtons(comparison).size());
            findButton(comparison, "Add Run").fire();
            assertEquals(3, slotSelectors(comparison).size());
            assertEquals(3, visibleRemoveButtons(comparison).size());
            var grid = summaryGrid(comparison);
            List<String> labels = findAll(comparison, Label.class).stream()
                .filter(l -> l.getParent() != grid)
                .map(Label::getText)
                .filter(t -> t != null && t.startsWith("Run "))
                .toList();
            assertEquals(List.of("Run A", "Run B", "Run C"), labels);

            // Remove middle slot -> back to 2 slots, Remove hidden again.
            visibleRemoveButtons(comparison).get(1).fire();
            assertEquals(2, slotSelectors(comparison).size());
            assertEquals(0, visibleRemoveButtons(comparison).size());
            return null;
        });

        // openRun fills empty slots A and B, deduplicates id1, and appends Run C for id3 without overwriting A or B.
        onFxThread(() -> {
            comparison.openRun(id1);
            comparison.openRun(id1); // deduplicated while pending
            comparison.openRun(id2);
            return null;
        });

        waitUntil(() -> {
            var selectors = slotSelectors(comparison);
            return !comparison.isDisabled()
                && selectors.size() == 2
                && selectors.get(0).getValue() != null
                && selectors.get(1).getValue() != null;
        }, "first two openRun slots loaded");

        onFxThread(() -> {
            var selectors = slotSelectors(comparison);
            assertEquals(id1, selectors.get(0).getValue().id());
            assertEquals(id2, selectors.get(1).getValue().id());

            // Deduplicate already-loaded id1 and open a 3rd Run id3.
            comparison.openRun(id1);
            comparison.openRun(id3);
            return null;
        });

        waitUntil(() -> {
            var selectors = slotSelectors(comparison);
            return !comparison.isDisabled()
                && selectors.size() == 3
                && selectors.get(2).getValue() != null
                && id3.equals(selectors.get(2).getValue().id());
        }, "third slot appended by openRun without overwriting A/B");

        onFxThread(() -> {
            var selectors = slotSelectors(comparison);
            assertEquals(id1, selectors.get(0).getValue().id());
            assertEquals(id2, selectors.get(1).getValue().id());
            assertEquals(id3, selectors.get(2).getValue().id());

            // Removing Run C leaves Run A and Run B intact.
            visibleRemoveButtons(comparison).get(2).fire();
            assertEquals(2, slotSelectors(comparison).size());
            assertEquals(id1, slotSelectors(comparison).get(0).getValue().id());
            assertEquals(id2, slotSelectors(comparison).get(1).getValue().id());
            return null;
        });
    }

    @Test
    void familyFilterAndComposesWithOtherFiltersAndHandlesHistoricalOperations() throws Exception {
        var ops = sampleOperations();
        Instant t0 = Instant.parse("2026-12-25T11:00:00Z");
        UUID rankOk = UUID.randomUUID();
        UUID rankFail = UUID.randomUUID();
        UUID simOk = UUID.randomUUID();
        UUID historical = UUID.randomUUID();

        var summaries = List.of(
            new RunSummary(rankOk, "alpha-caller", OP_RANK, t0, t0.plusMillis(10), false),
            new RunSummary(rankFail, "beta-caller", OP_RANK, t0.plusSeconds(1), t0.plusSeconds(1).plusMillis(20), true),
            new RunSummary(simOk, "alpha-caller", OP_SIM, t0.plusSeconds(2), t0.plusSeconds(2).plusMillis(30), false),
            new RunSummary(historical, "alpha-caller", OP_HISTORICAL, t0.plusSeconds(3), t0.plusSeconds(3).plusMillis(40), false)
        );
        var runs = Map.of(
            rankOk, new RunDTO(rankOk, "alpha-caller", OP_RANK, null, List.of(), null, t0, t0.plusMillis(10), null, null),
            rankFail, new RunDTO(rankFail, "beta-caller", OP_RANK, null, List.of(), null, t0.plusSeconds(1), t0.plusSeconds(1).plusMillis(20), "boom", null),
            simOk, new RunDTO(simOk, "alpha-caller", OP_SIM, null, List.of(), null, t0.plusSeconds(2), t0.plusSeconds(2).plusMillis(30), null, null),
            historical, new RunDTO(historical, "alpha-caller", OP_HISTORICAL, null, List.of(), null, t0.plusSeconds(3), t0.plusSeconds(3).plusMillis(40), null, null)
        );

        server = new MockCoreServer(ops, summaries, runs);
        onFxThread(() -> {
            comparison = new RunComparison();
            comparison.refresh();
            return null;
        });

        waitUntil(() -> !comparison.isDisabled() && slotSelectors(comparison).getFirst().getItems().size() == 4,
            "all 4 Runs loaded");

        onFxThread(() -> {
            var famBox = findComboByPrompt(comparison, "All families");
            var opBox = findComboByPrompt(comparison, "All Operations");
            var stBox = stateCombo(comparison);
            var searchField = findAll(comparison, TextField.class).stream()
                .filter(tf -> tf.getPromptText() != null && tf.getPromptText().startsWith("Filter by ID"))
                .findFirst()
                .orElseThrow();
            var items = slotSelectors(comparison).getFirst().getItems();

            // Initially "All families" includes the historical undiscovered Run.
            assertEquals(4, items.size());
            assertTrue(items.stream().anyMatch(r -> r.id().equals(historical)));

            // Selecting a family excludes the historical undiscovered Operation and non-matching families.
            famBox.setValue(FAM_RANK);
            assertEquals(List.of(rankOk, rankFail), items.stream().map(RunSummary::id).toList());
            assertFalse(items.stream().anyMatch(r -> r.id().equals(historical)));

            // AND-compose with State filter ("Failed").
            stBox.setValue("Failed");
            assertEquals(List.of(rankFail), items.stream().map(RunSummary::id).toList());

            // Switch state back to "All states" and AND-compose with search text ("alpha-caller").
            stBox.setValue("All states");
            searchField.setText("alpha-caller");
            assertEquals(List.of(rankOk), items.stream().map(RunSummary::id).toList());

            // Reset family to All (null): search="alpha-caller" now includes rankOk, simOk, and historical.
            famBox.setValue(null);
            assertEquals(List.of(rankOk, simOk, historical), items.stream().map(RunSummary::id).toList());

            // AND-compose Operation filter for historical class.
            opBox.setValue(OP_HISTORICAL);
            assertEquals(List.of(historical), items.stream().map(RunSummary::id).toList());
            return null;
        });
    }

    @Test
    void rendersMixedStateComparisonSummaryAndForwardsReuseCallbacksAcrossDynamicSlots() throws Exception {
        var ops = sampleOperations();
        Instant t0 = Instant.parse("2026-12-25T12:00:00Z");
        UUID completedId = UUID.randomUUID();
        UUID failedId = UUID.randomUUID();
        UUID unfinishedId = UUID.randomUUID();

        var summaries = List.of(
            new RunSummary(completedId, "dashboard", OP_RANK, t0, t0.plusMillis(20), false),
            new RunSummary(failedId, "dashboard", OP_RANK, t0.plusSeconds(1), t0.plusSeconds(1).plusMillis(55), true),
            new RunSummary(unfinishedId, "dashboard", OP_RANK, t0.plusSeconds(2), null, false)
        );
        var commonMap = new LinkedHashMap<String, Object>();
        commonMap.put("query", "overdue");
        commonMap.put("candidates", List.of("invoice A", "invoice B"));
        commonMap.put("topK", 2);
        var commonInput = JSON.valueToTree(commonMap);

        var diffMap = new LinkedHashMap<String, Object>();
        diffMap.put("query", "paid");
        diffMap.put("candidates", List.of("invoice A", "invoice B"));
        diffMap.put("topK", 2);
        var diffInput = JSON.valueToTree(diffMap);
        var rankOutput = JSON.valueToTree(Map.of(
            "matches", List.of(Map.of("index", 0, "text", "invoice A", "score", 0.91))
        ));

        var runs = Map.of(
            completedId, new RunDTO(completedId, "dashboard", OP_RANK, commonInput,
                List.of(rankOutput), rankOutput, t0, t0.plusMillis(20), null, null),
            failedId, new RunDTO(failedId, "dashboard", OP_RANK, diffInput,
                List.of(), null, t0.plusSeconds(1), t0.plusSeconds(1).plusMillis(55), "IllegalStateException: index missing", null),
            unfinishedId, new RunDTO(unfinishedId, "dashboard", OP_RANK, commonInput,
                List.of(), null, t0.plusSeconds(2), null, null, null)
        );

        server = new MockCoreServer(ops, summaries, runs);
        var reusedInputs = new ArrayList<RunDTO>();
        var reusedValues = new ArrayList<JsonNode>();

        onFxThread(() -> {
            comparison = new RunComparison();
            comparison.setOnUseInput(reusedInputs::add);
            comparison.setOnReuseValue(reusedValues::add);
            comparison.openRun(completedId);
            comparison.openRun(failedId);
            comparison.openRun(unfinishedId);
            return null;
        });

        waitUntil(() -> {
            var grid = summaryGrid(comparison);
            return !comparison.isDisabled()
                && slotSelectors(comparison).size() == 3
                && gridRowTexts(grid, 1).contains("Completed")
                && gridRowTexts(grid, 2).contains("Failed")
                && gridRowTexts(grid, 3).contains("Unfinished")
                && summaryLabels(comparison).stream().anyMatch(t -> t.startsWith("Outputs:"));
        }, "all 3 mixed-state slots inspected and summarized");

        onFxThread(() -> {
            var grid = summaryGrid(comparison);
            var rowA = gridRowTexts(grid, 1);
            var rowB = gridRowTexts(grid, 2);
            var rowC = gridRowTexts(grid, 3);

            assertTrue(rowA.get(0).equals("Run A"));
            assertTrue(rowA.get(2).equals("Completed"));
            assertTrue(rowA.get(3).contains("(fastest)"));
            assertEquals("1", rowA.get(4));

            assertTrue(rowB.get(0).equals("Run B"));
            assertTrue(rowB.get(2).equals("Failed"));
            assertTrue(rowB.get(3).contains("(+35.00 ms)"));
            assertTrue(rowB.get(5).contains("IllegalStateException: index missing"));

            assertTrue(rowC.get(0).equals("Run C"));
            assertTrue(rowC.get(2).equals("Unfinished"));
            assertTrue(rowC.get(3).contains("N/A (unfinished)"));

            var labels = summaryLabels(comparison);
            String inputLine = labels.stream().filter(t -> t.startsWith("Inputs:")).findFirst().orElseThrow();
            assertTrue(inputLine.contains("matching fields: candidates, topK"));
            assertTrue(inputLine.contains("differing fields: query"));

            String outputLine = labels.stream().filter(t -> t.startsWith("Outputs:")).findFirst().orElseThrow();
            assertTrue(outputLine.contains("N/A (failed / unfinished / no output)"));
            assertTrue(outputLine.contains("Run B (failed)"));
            assertTrue(outputLine.contains("Run C (unfinished)"));

            // Verify setOnUseInput / setOnReuseValue forwarding on both initial and dynamically added 3rd slot.
            var reuseInputButtons = findAll(comparison, Button.class).stream()
                .filter(b -> "Use recorded input".equals(b.getText()) && b.isVisible())
                .toList();
            assertEquals(3, reuseInputButtons.size());
            reuseInputButtons.get(2).fire(); // dynamically added 3rd slot!
            assertEquals(1, reusedInputs.size());
            assertEquals(unfinishedId, reusedInputs.getFirst().id());

            var reuseValueButtons = findAll(comparison, Button.class).stream()
                .filter(b -> "Reuse value…".equals(b.getText()) && b.isVisible() && !b.isDisabled())
                .toList();
            assertFalse(reuseValueButtons.isEmpty());
            reuseValueButtons.getFirst().fire();
            assertEquals(1, reusedValues.size());
            assertEquals(rankOutput, reusedValues.getFirst());
            return null;
        });
    }

    @Test
    void summarizesScalarArrayObjectDiffsAndMethodContextCorrectly() throws Exception {
        var labels = new RunLabels();
        labels.update(sampleOperations());
        Instant t0 = Instant.parse("2026-12-25T13:00:00Z");

        // Exact JsonNode.equals check: 1 vs 1.0 must differ, schema mismatch, scalar/array diffs, null timestamps.
        var slotScalarA = new RunComparison.ComparedSlot(
            "Run A",
            new RunDTO(UUID.randomUUID(), "d", OP_SIM, JSON.valueToTree("hello"), List.of(),
                JSON.valueToTree(List.of(1.0, 2.0)), t0, t0.plusMillis(10), null, null),
            labels.operation(OP_SIM)
        );
        var slotScalarB = new RunComparison.ComparedSlot(
            "Run B",
            new RunDTO(UUID.randomUUID(), "d", OP_EVIDENCE, JSON.valueToTree("world"), List.of(),
                JSON.valueToTree(List.of(1, 2.0)), t0, null, null, null),
            labels.operation(OP_EVIDENCE)
        );
        var slotNullStart = new RunComparison.ComparedSlot(
            "Run C",
            new RunDTO(UUID.randomUUID(), "d", OP_HISTORICAL, JSON.valueToTree("world"), List.of(),
                JSON.valueToTree(Map.of("verdict", "SUPPORTED", "score", 0.9)), null, t0.plusMillis(5), null, null),
            null
        );

        String scalarInputSummary = RunComparison.summarizeInputs(List.of(slotScalarA, slotScalarB));
        assertTrue(scalarInputSummary.contains("scalar input values differ"));

        // Array diff preserving JsonNode.equals (1.0 vs 1 at index 0) when both completed.
        var slotArrB = new RunComparison.ComparedSlot(
            "Run B",
            new RunDTO(UUID.randomUUID(), "d", OP_SIM, JSON.valueToTree("hello"), List.of(),
                JSON.valueToTree(List.of(1, 2.0)), t0, t0.plusMillis(25), null, null),
            labels.operation(OP_SIM)
        );
        String arrOutSummary = RunComparison.summarizeOutputs(List.of(slotScalarA, slotArrB));
        assertTrue(arrOutSummary.contains("output arrays (length 2) differ at index(es): 0"));

        // Object field-level diff vs schema mismatch (use deterministic field insertion order).
        var objA = new LinkedHashMap<String, Object>();
        objA.put("verdict", "SUPPORTED");
        objA.put("score", 0.8);
        objA.put("explanation", "yes");
        var slotObjA = new RunComparison.ComparedSlot(
            "Run A",
            new RunDTO(UUID.randomUUID(), "d", OP_EVIDENCE, null, List.of(),
                JSON.valueToTree(objA), t0, t0.plusMillis(15), null, null),
            labels.operation(OP_EVIDENCE)
        );
        var objB = new LinkedHashMap<String, Object>();
        objB.put("verdict", "SUPPORTED");
        objB.put("score", 0.4);
        objB.put("explanation", "maybe");
        var slotObjB = new RunComparison.ComparedSlot(
            "Run B",
            new RunDTO(UUID.randomUUID(), "d", OP_EVIDENCE, null, List.of(),
                JSON.valueToTree(objB), t0, t0.plusMillis(30), null, null),
            labels.operation(OP_EVIDENCE)
        );
        String objOutSummary = RunComparison.summarizeOutputs(List.of(slotObjA, slotObjB));
        assertTrue(objOutSummary.contains("matching fields: verdict"), objOutSummary);
        assertTrue(objOutSummary.contains("differing fields: score, explanation"), objOutSummary);

        String schemaMismatch = RunComparison.summarizeOutputs(List.of(slotObjB, slotScalarA));
        assertTrue(schemaMismatch.contains("differing output schemas/value kinds"), schemaMismatch);

        // Different families method context note.
        String familyNote = RunComparison.summarizeMethodContext(List.of(slotScalarA, slotObjB), labels);
        assertTrue(familyNote.contains("span different Families"), familyNote);

        // Different operations / historical undiscovered note.
        String historicalNote = RunComparison.summarizeMethodContext(List.of(slotScalarA, slotNullStart), labels);
        assertTrue(historicalNote.contains("undiscovered"), historicalNote);

        // Fastest/delta ignores null timestamps (only 1 valid duration -> no "(fastest)" delta).
        assertNull(RunComparison.fastestElapsedNanos(List.of(slotScalarA, slotScalarB, slotNullStart)));
        assertEquals("N/A (missing timestamp)", RunComparison.formatElapsedCell(slotNullStart.run(), null));
        assertEquals("N/A (unfinished)", RunComparison.formatElapsedCell(slotScalarB.run(), null));
        assertNotNull(RunComparison.fastestElapsedNanos(List.of(slotScalarA, slotObjB)));
    }

    @Test
    void ignoresStaleAsyncGetRunResponseWhenSlotChangesOrIsRemoved() throws Exception {
        var ops = sampleOperations();
        Instant t0 = Instant.parse("2026-12-25T14:00:00Z");
        UUID slowId = UUID.randomUUID();
        UUID fastId = UUID.randomUUID();
        UUID removedSlotId = UUID.randomUUID();

        var slowRun = new RunDTO(slowId, "dashboard", OP_SIM, JSON.valueToTree(Map.of("left", "slow", "right", "slow")),
            List.of(), JSON.valueToTree(Map.of("score", 0.1111)), t0, t0.plusMillis(100), null, null);
        var fastRun = new RunDTO(fastId, "dashboard", OP_SIM, JSON.valueToTree(Map.of("left", "fast", "right", "fast")),
            List.of(), JSON.valueToTree(Map.of("score", 0.9999)), t0, t0.plusMillis(5), null, null);
        var removedRun = new RunDTO(removedSlotId, "dashboard", OP_SIM, JSON.valueToTree(Map.of("left", "rem", "right", "rem")),
            List.of(), JSON.valueToTree(Map.of("score", 0.5555)), t0, t0.plusMillis(30), null, null);

        var summaries = List.of(
            new RunSummary(slowId, "dashboard", OP_SIM, t0, t0.plusMillis(100), false),
            new RunSummary(fastId, "dashboard", OP_SIM, t0, t0.plusMillis(5), false),
            new RunSummary(removedSlotId, "dashboard", OP_SIM, t0, t0.plusMillis(30), false)
        );
        var runs = Map.of(slowId, slowRun, fastId, fastRun, removedSlotId, removedRun);

        var slowEntered = new CountDownLatch(1);
        var releaseSlow = new CountDownLatch(1);
        var slowCallCount = new AtomicInteger();

        server = new MockCoreServer(ops, summaries, runs);
        server.setGetRunInterceptor(id -> {
            if (slowId.equals(id) && slowCallCount.incrementAndGet() == 1) {
                slowEntered.countDown();
                try {
                    releaseSlow.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            return runs.get(id);
        });

        onFxThread(() -> {
            comparison = new RunComparison();
            comparison.refresh();
            return null;
        });
        waitUntil(() -> !comparison.isDisabled() && slotSelectors(comparison).getFirst().getItems().size() == 3,
            "initial Run list loaded");

        // Select slowId in Run A and removedSlotId in a newly added Run C.
        onFxThread(() -> {
            findButton(comparison, "Add Run").fire();
            var selectors = slotSelectors(comparison);
            selectors.get(0).setValue(summaries.get(0)); // triggers slow getRun(slowId)
            selectors.get(2).setValue(summaries.get(2)); // triggers getRun(removedSlotId)
            return null;
        });

        assertTrue(slowEntered.await(5, TimeUnit.SECONDS), "slow getRun should start");

        // While slowId is in-flight: mutate Run A to fastId, and remove Run C before slowId completes.
        var fastSelected = new AtomicReference<RunSummary>();
        onFxThread(() -> {
            var selectors = slotSelectors(comparison);
            fastSelected.set(summaries.get(1));
            selectors.get(0).setValue(fastSelected.get());
            visibleRemoveButtons(comparison).get(2).fire();
            return null;
        });

        // Release the blocked slowId response; CoreRequest lock unblocks and fastId proceeds next.
        releaseSlow.countDown();

        waitUntil(() -> {
            var grid = summaryGrid(comparison);
            return gridRowTexts(grid, 1).stream().anyMatch(t -> t.contains("0.9999"));
        }, "Run A displays fastId (0.9999) and ignored stale slowId");

        onFxThread(() -> {
            assertEquals(2, slotSelectors(comparison).size());
            assertEquals(fastId, slotSelectors(comparison).get(0).getValue().id());
            var rowA = gridRowTexts(summaryGrid(comparison), 1);
            assertTrue(rowA.stream().anyMatch(t -> t.contains("0.9999")), "Expected fastId result to remain, got: " + rowA);
            assertFalse(rowA.stream().anyMatch(t -> t.contains("0.1111")), "Stale slowId response leaked into Run A");
            return null;
        });
    }
}
