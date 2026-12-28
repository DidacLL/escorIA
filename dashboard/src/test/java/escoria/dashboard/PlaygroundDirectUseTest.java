package escoria.dashboard;

import escoria.protocol.FieldDTO;
import escoria.protocol.LocalProtocol;
import escoria.protocol.OperationDTO;
import escoria.protocol.Request;
import escoria.protocol.Response;
import escoria.protocol.RunDTO;
import escoria.protocol.RunRequest;
import escoria.protocol.RunSummary;
import escoria.protocol.TypeDTO;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.TitledPane;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlaygroundDirectUseTest {

    private static final ObjectMapper JSON = JsonMapper.builder().build();

    private static final String OP_OCR = "escoria.operations.ocr.OcrRecognize";
    private static final String OP_RANK = "escoria.operations.ranking.LexicalRank";
    private static final String OP_VEC_SIM = "escoria.operations.similarity.VectorSimilarity";
    private static final String OP_TEXT_SIM = "escoria.operations.similarity.JaccardTextSimilarity";
    private static final String OP_EXTRACT = "escoria.routines.extraction.LocateAndExtractRoutine";

    private PlaygroundView playground;
    private ActivityView activity;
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
        if (activity != null) {
            onFxThread(() -> {
                activity.setObserving(false);
                return null;
            });
            activity = null;
        }
        if (playground != null) {
            onFxThread(() -> {
                playground.setObserving(false);
                return null;
            });
            playground = null;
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

    private static TypeDTO arrayOf(String name, TypeDTO element) {
        return new TypeDTO(name, "", element, null, null);
    }

    private static TypeDTO recordType(String name, List<FieldDTO> fields) {
        return new TypeDTO(name, "", null, fields, null);
    }

    private static List<OperationDTO> directUseOperations() {
        TypeDTO str = scalar("java.lang.String");
        TypeDTO intType = scalar("int");
        TypeDTO boxedInt = scalar("java.lang.Integer");
        TypeDTO doubleType = scalar("double");
        TypeDTO floatArray = arrayOf("float[]", scalar("float"));

        TypeDTO ocrInput = recordType("OcrRecognize.Input", List.of(
            new FieldDTO("filePath", "Path to an image or scanned PDF", str),
            new FieldDTO("page", "Optional 1-based page number", boxedInt)
        ));
        TypeDTO ocrOutput = recordType("OcrRecognize.Result", List.of(
            new FieldDTO("text", "Recognized text", str),
            new FieldDTO("language", "OCR language", str),
            new FieldDTO("boxes", "Word bounding boxes", listOf(recordType("OcrRecognize.WordBox", List.of(
                new FieldDTO("text", "", str),
                new FieldDTO("confidence", "", doubleType)
            ))))
        ));

        TypeDTO rankInput = recordType("Rank.Input", List.of(
            new FieldDTO("query", "Search query", str),
            new FieldDTO("candidates", "Candidate items", listOf(str)),
            new FieldDTO("topK", "Maximum matches", intType)
        ));
        TypeDTO rankOutput = recordType("Rank.Result", List.of(
            new FieldDTO("matches", "", listOf(recordType("Rank.Match", List.of(
                new FieldDTO("index", "", intType),
                new FieldDTO("text", "", str),
                new FieldDTO("score", "", doubleType)
            ))))
        ));

        TypeDTO vecSimInput = recordType("VectorSimilarity.Input", List.of(
            new FieldDTO("left", "Left embedding vector", floatArray),
            new FieldDTO("right", "Right embedding vector", floatArray)
        ));
        TypeDTO simOutput = recordType("Similarity.Result", List.of(
            new FieldDTO("score", "Similarity score", doubleType)
        ));

        TypeDTO textSimInput = recordType("TextSimilarity.Input", List.of(
            new FieldDTO("left", "Left text", str),
            new FieldDTO("right", "Right text", str)
        ));

        TypeDTO extractionTarget = recordType("escoria.families.Extract.ExtractionTarget", List.of(
            new FieldDTO("fieldName", "", str),
            new FieldDTO("description", "", str),
            new FieldDTO("patternHint", "", str)
        ));
        TypeDTO extractInput = recordType("Extract.Input", List.of(
            new FieldDTO("sourceText", "Source text", str),
            new FieldDTO("target", "Extraction target", extractionTarget)
        ));
        TypeDTO extractOutput = recordType("Extract.Result", List.of(
            new FieldDTO("found", "", scalar("boolean")),
            new FieldDTO("value", "", str),
            new FieldDTO("start", "", intType),
            new FieldDTO("end", "", intType),
            new FieldDTO("score", "", doubleType)
        ));

        return List.of(
            new OperationDTO(OP_OCR, "OCR Recognize", "Recognizes text in images and scanned PDFs",
                ocrInput, ocrOutput, List.of()),
            new OperationDTO(OP_RANK, "Lexical Rank", "Ranks candidate strings",
                rankInput, rankOutput, List.of("escoria.families.Rank")),
            new OperationDTO(OP_VEC_SIM, "Vector Similarity", "Computes cosine similarity of vectors",
                vecSimInput, simOutput, List.of()),
            new OperationDTO(OP_TEXT_SIM, "Jaccard Text Similarity", "Compares two texts",
                textSimInput, simOutput, List.of("escoria.families.TextSimilarity")),
            new OperationDTO(OP_EXTRACT, "Locate And Extract", "Extracts structured field from text",
                extractInput, extractOutput, List.of("escoria.families.Extract"))
        );
    }

    private static final class MockCoreServer implements AutoCloseable {
        private final Path socketPath;
        private final ServerSocketChannel server;
        private final List<SocketChannel> clientSockets = Collections.synchronizedList(new ArrayList<>());
        private final Thread acceptThread;
        private volatile boolean closed;

        private final List<OperationDTO> operations;
        private final List<RunSummary> summaries = new CopyOnWriteArrayList<>();
        private final Map<UUID, RunDTO> runs = new ConcurrentHashMap<>();
        private final List<RunRequest> submittedRequests = new CopyOnWriteArrayList<>();

        MockCoreServer(List<OperationDTO> operations) throws IOException {
            this.operations = operations;
            this.socketPath = Path.of(System.getProperty("java.io.tmpdir"))
                .resolve("escoria-pg-" + UUID.randomUUID().toString().substring(0, 8) + ".sock");
            Files.deleteIfExists(this.socketPath);
            this.server = ServerSocketChannel.open(StandardProtocolFamily.UNIX);
            this.server.bind(UnixDomainSocketAddress.of(this.socketPath));
            CoreRequest.useSocket(this.socketPath);
            this.acceptThread = new Thread(this::acceptLoop, "playground-mock-server");
            this.acceptThread.setDaemon(true);
            this.acceptThread.start();
        }

        void seedRun(RunDTO run) {
            runs.put(run.id(), run);
            summaries.add(new RunSummary(
                run.id(),
                run.callerId(),
                run.operationClass(),
                run.startedAt(),
                run.finishedAt(),
                run.exception() != null
            ));
        }

        List<RunRequest> submittedRequests() {
            return List.copyOf(submittedRequests);
        }

        private JsonNode defaultOutputFor(String operationClass) {
            return switch (operationClass) {
                case OP_OCR -> JSON.valueToTree(Map.of(
                    "text", "Invoice #1042 Total $99.00",
                    "language", "eng",
                    "boxes", List.of(
                        Map.of("text", "Invoice", "confidence", 96.0),
                        Map.of("text", "#1042", "confidence", 94.0)
                    )
                ));
                case OP_VEC_SIM, OP_TEXT_SIM -> JSON.valueToTree(Map.of("score", 0.875));
                case OP_RANK -> JSON.valueToTree(Map.of(
                    "matches", List.of(Map.of("index", 0, "text", "invoice 1", "score", 0.92))
                ));
                default -> JSON.valueToTree(Map.of("ok", true));
            };
        }

        private void acceptLoop() {
            while (!closed && server.isOpen()) {
                try {
                    SocketChannel socket = server.accept();
                    clientSockets.add(socket);
                    Thread handler = new Thread(() -> handleClient(socket), "playground-mock-client");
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
                        case "getRoutines" -> new Response(JSON.valueToTree(List.of()), null);
                        case "getSessionRunSummaries", "getRunSummaries" ->
                            new Response(JSON.valueToTree(List.copyOf(summaries)), null);
                        case "getSessionRunSummaryUpdates" -> new Response(JSON.valueToTree(
                            new escoria.protocol.RunSummaryUpdate(summaries.size(), List.copyOf(summaries))), null);
                        case "getRun" -> {
                            UUID id = JSON.treeToValue(req.arguments(), UUID.class);
                            yield new Response(JSON.valueToTree(runs.get(id)), null);
                        }
                        case "run" -> {
                            RunRequest runReq = JSON.treeToValue(req.arguments(), RunRequest.class);
                            submittedRequests.add(runReq);
                            UUID id = UUID.randomUUID();
                            Instant now = Instant.now();
                            JsonNode outJson = defaultOutputFor(runReq.operationClass());
                            seedRun(new RunDTO(
                                id,
                                runReq.callerId(),
                                runReq.operationClass(),
                                runReq.input(),
                                List.of(),
                                outJson,
                                now,
                                now.plusMillis(12),
                                null,
                                null
                            ));
                            yield new Response(JSON.valueToTree(id), null);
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
    private static TreeView<Object> operationsTree(PlaygroundView view) {
        return (TreeView<Object>) findAll(view, TreeView.class).getFirst();
    }

    private static List<OperationDTO> discoveredOperations(PlaygroundView view) {
        var result = new ArrayList<OperationDTO>();
        collectTreeOperations(operationsTree(view).getRoot(), result);
        return result;
    }

    private static void collectTreeOperations(TreeItem<Object> node, List<OperationDTO> out) {
        if (node == null) return;
        if (node.getValue() instanceof OperationDTO op) {
            out.add(op);
        }
        for (TreeItem<Object> child : node.getChildren()) {
            collectTreeOperations(child, out);
        }
    }

    private static TreeItem<Object> findTreeOperation(TreeItem<Object> node, String className) {
        if (node == null) return null;
        if (node.getValue() instanceof OperationDTO op && className.equals(op.className())) {
            return node;
        }
        for (TreeItem<Object> child : node.getChildren()) {
            TreeItem<Object> found = findTreeOperation(child, className);
            if (found != null) return found;
        }
        return null;
    }

    private static OperationInput operationInput(PlaygroundView view) {
        return findAll(view, OperationInput.class).getFirst();
    }

    private static boolean isEffectivelyVisible(Node node) {
        for (Node current = node; current != null; current = current.getParent()) {
            if (!current.isVisible()) {
                return false;
            }
        }
        return true;
    }

    private static List<TextInputControl> formTextInputs(PlaygroundView view) {
        return findAll(operationInput(view), TextInputControl.class).stream()
            .filter(Node::isVisible)
            .filter(c -> c.getPromptText() == null
                || (!c.getPromptText().contains("Enter one item per line")
                    && !c.getPromptText().contains("Enter numbers separated")))
            .toList();
    }

    private static TabPane workspaceTabs(PlaygroundView view) {
        return (TabPane) view.getCenter();
    }

    private static Label bottomStatus(PlaygroundView view) {
        return (Label) view.getBottom();
    }

    private static void selectOperation(PlaygroundView view, String className) {
        onFxThread(() -> {
            var tree = operationsTree(view);
            TreeItem<Object> target = findTreeOperation(tree.getRoot(), className);
            if (target == null) {
                throw new AssertionError("Operation not found: " + className);
            }
            if (target.getParent() != null) {
                target.getParent().setExpanded(true);
            }
            tree.getSelectionModel().select(target);
            return null;
        });
    }

    @Test
    void submitsOcrRecognizeWithEmptyPageAsNullAndHandlesNullRecordedInput() throws Exception {
        var ops = directUseOperations();
        server = new MockCoreServer(ops);

        onFxThread(() -> {
            playground = new PlaygroundView();
            playground.setObserving(true);
            return null;
        });

        waitUntil(() -> !playground.isDisabled() && discoveredOperations(playground).size() == ops.size(),
            "operations discovered in Playground");

        selectOperation(playground, OP_OCR);

        // Set filePath and leave optional page blank -> submits page=null with zero validation errors.
        onFxThread(() -> {
            var textInputs = formTextInputs(playground);
            assertEquals(2, textInputs.size());
            textInputs.get(0).setText("invoice-scan.png");
            textInputs.get(1).setText(""); // blank boxed Integer -> null
            findButton(playground, "Run").fire();
            return null;
        });

        waitUntil(() -> !server.submittedRequests().isEmpty()
            && findAll(playground, ResultSummary.class).getFirst().isVisible(),
            "OCR run submitted and ResultSummary displayed");

        RunRequest req = server.submittedRequests().getFirst();
        assertEquals(OP_OCR, req.operationClass());
        assertEquals("invoice-scan.png", req.input().get("filePath").asString());
        assertTrue(req.input().get("page").isNull(), "Empty optional page must submit as JSON null");

        onFxThread(() -> {
            assertEquals("", bottomStatus(playground).getText());
            var summaryLabels = findAll(findAll(playground, ResultSummary.class).getFirst(), Label.class).stream()
                .filter(Label::isVisible)
                .map(Label::getText)
                .toList();
            assertTrue(summaryLabels.contains("OcrRecognize.Result"),
                "Expected TypeDTO badge in ResultSummary, got: " + summaryLabels);
            assertTrue(summaryLabels.stream().anyMatch(t -> t.contains("text: Invoice #1042 Total $99.00")),
                "Expected generic ResultSummary headline, got: " + summaryLabels);
            return null;
        });

        // Top-level RunDTO.input() == null on a non-Void Operation in useRecordedInput.
        UUID nullInputRunId = UUID.randomUUID();
        Instant now = Instant.now();
        var nullInputRun = new RunDTO(
            nullInputRunId,
            "dashboard",
            OP_OCR,
            null,
            List.of(),
            null,
            now,
            now.plusMillis(5),
            null,
            null
        );

        onFxThread(() -> {
            playground.reuseInput(nullInputRun);
            return null;
        });

        waitUntil(() -> !playground.isDisabled()
            && bottomStatus(playground).getText().contains("recorded no input (null)"),
            "null recorded input handled cleanly");

        onFxThread(() -> {
            var selected = operationsTree(playground).getSelectionModel().getSelectedItem();
            assertTrue(selected != null && selected.getValue() instanceof OperationDTO op && OP_OCR.equals(op.className()));
            var textInputs = formTextInputs(playground);
            assertEquals("", textInputs.get(0).getText(), "Stale filePath must be cleared when recorded input is null");
            return null;
        });
    }

    @Test
    void reusesListRecordAndMultiMatchFloatArrayPreservingOtherFieldsAndSavedInputs() throws Exception {
        var ops = directUseOperations();
        server = new MockCoreServer(ops);

        onFxThread(() -> {
            playground = new PlaygroundView();
            playground.setObserving(true);
            return null;
        });
        waitUntil(() -> !playground.isDisabled() && discoveredOperations(playground).size() == ops.size(),
            "operations discovered");

        // 1) Single-match direct populate: List<String> -> LexicalRank.candidates, preserving query and topK.
        selectOperation(playground, OP_RANK);
        onFxThread(() -> {
            var textInputs = formTextInputs(playground);
            textInputs.get(0).setText("overdue invoice"); // query
            textInputs.get(1).setText("4"); // topK
            playground.reuseValue(JSON.valueToTree(List.of("doc alpha", "doc beta")));

            var updatedInputs = formTextInputs(playground);
            assertEquals(4, updatedInputs.size(), "Expected query, topK, and 2 candidate items");
            assertEquals("overdue invoice", updatedInputs.get(0).getText());
            assertEquals("doc alpha", updatedInputs.get(1).getText());
            assertEquals("doc beta", updatedInputs.get(2).getText());
            assertEquals("4", updatedInputs.get(3).getText());
            return null;
        });

        // 2) Structured record reuse: ExtractionTarget -> LocateAndExtractRoutine.target, preserving sourceText.
        selectOperation(playground, OP_EXTRACT);
        onFxThread(() -> {
            var textInputs = formTextInputs(playground);
            textInputs.get(0).setText("Invoice #99 due Monday");
            playground.reuseValue(JSON.valueToTree(Map.of(
                "fieldName", "invoiceNumber",
                "description", "Invoice ID",
                "patternHint", "#\\d+"
            )));
            var updatedInputs = formTextInputs(playground);
            assertEquals("Invoice #99 due Monday", updatedInputs.get(0).getText());
            assertEquals("invoiceNumber", updatedInputs.get(1).getText());
            assertEquals("Invoice ID", updatedInputs.get(2).getText());
            assertEquals("#\\d+", updatedInputs.get(3).getText());
            return null;
        });

        // 3) Multi-match picker: float[] -> VectorSimilarity (left vs right), choosing 'right' and verifying savedInputs sync.
        selectOperation(playground, OP_VEC_SIM);
        onFxThread(() -> {
            playground.reuseValue(JSON.valueToTree(new float[]{0.25f, 0.5f, 0.75f}));

            @SuppressWarnings("unchecked")
            ComboBox<Object> targetBox = findAll(playground, ComboBox.class).stream()
                .filter(ComboBox::isVisible)
                .map(cb -> (ComboBox<Object>) cb)
                .filter(cb -> cb.getItems().stream().anyMatch(item -> item.toString().startsWith("right")))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Reuse target picker not visible"));

            Object rightChoice = targetBox.getItems().stream()
                .filter(item -> item.toString().startsWith("right"))
                .findFirst()
                .orElseThrow();
            targetBox.setValue(rightChoice);
            findButton(playground, "Apply").fire();
            assertFalse(targetBox.isVisible(), "Reuse picker should hide after applying");
            return null;
        });

        // Switch to another Operation and back to VectorSimilarity to prove savedInputs kept 'right' vector!
        selectOperation(playground, OP_OCR);
        selectOperation(playground, OP_VEC_SIM);

        onFxThread(() -> {
            findButton(playground, "Run").fire();
            return null;
        });

        waitUntil(() -> !server.submittedRequests().isEmpty(), "VectorSimilarity run submitted");
        RunRequest vecReq = server.submittedRequests().getFirst();
        assertEquals(OP_VEC_SIM, vecReq.operationClass());
        assertEquals(0, vecReq.input().get("left").size());
        assertEquals(3, vecReq.input().get("right").size());
        assertEquals(0.25, vecReq.input().get("right").get(0).asDouble(), 1e-4);
        assertEquals(0.50, vecReq.input().get("right").get(1).asDouble(), 1e-4);
        assertEquals(0.75, vecReq.input().get("right").get(2).asDouble(), 1e-4);
    }

    @Test
    void queuesColdStartReuseFromActivityViewAndJumpsFromPlaygroundAndActivityToRunComparison() throws Exception {
        var ops = directUseOperations();
        server = new MockCoreServer(ops);

        UUID seededRunId = UUID.randomUUID();
        Instant t0 = Instant.parse("2026-12-25T15:00:00Z");
        server.seedRun(new RunDTO(
            seededRunId,
            "dashboard",
            OP_OCR,
            JSON.valueToTree(Map.of("filePath", "scan.png", "page", 1)),
            List.of(),
            JSON.valueToTree("Reused cold-start OCR text"),
            t0,
            t0.plusMillis(25),
            null,
            null
        ));

        // Fresh PlaygroundView (observing=false, activeOperation=null) wired to ActivityView as in Dashboard.java.
        onFxThread(() -> {
            playground = new PlaygroundView();
            activity = new ActivityView(
                runId -> playground.compareRun(runId),
                run -> playground.reuseInput(run)
            );
            activity.setOnReuseValue(value -> playground.reuseValue(value));
            activity.setObserving(true);
            return null;
        });

        // Wait for ActivityView to list and select the seeded Run, then load its RunDetails.
        waitUntil(() -> {
            @SuppressWarnings("unchecked")
            TreeView<RunSummary> tree = findAll(activity, TreeView.class).getFirst();
            return !tree.getRoot().getChildren().isEmpty();
        }, "ActivityView lists seeded Run");

        onFxThread(() -> {
            @SuppressWarnings("unchecked")
            TreeView<RunSummary> tree = findAll(activity, TreeView.class).getFirst();
            TreeItem<RunSummary> first = tree.getRoot().getChildren().getFirst();
            tree.getSelectionModel().select(first);
            return null;
        });

        waitUntil(() -> findAll(activity, Button.class).stream()
            .anyMatch(b -> "Reuse value…".equals(b.getText()) && b.isVisible() && !b.isDisabled()),
            "ActivityView RunDetails enables Reuse value");

        // Trigger cold-start reuse from ActivityView into PlaygroundView (where activeOperation == null).
        onFxThread(() -> {
            Button reuseBtn = findAll(activity, Button.class).stream()
                .filter(b -> "Reuse value…".equals(b.getText()) && b.isVisible() && !b.isDisabled())
                .findFirst()
                .orElseThrow();
            reuseBtn.fire();
            return null;
        });

        // PlaygroundView queues the value and triggers Operation discovery.
        waitUntil(() -> !playground.isDisabled() && discoveredOperations(playground).size() == ops.size(),
            "Playground cold-start discovery completed");

        onFxThread(() -> {
            assertTrue(findAll(playground, Label.class).stream()
                .anyMatch(l -> l.isVisible() && l.getText().contains("Reused value ready")),
                "Expected cold-start pending reuse banner");
            return null;
        });

        // Selecting TextSimilarity auto-triggers the queued reuse and presents left/right choices.
        selectOperation(playground, OP_TEXT_SIM);

        onFxThread(() -> {
            @SuppressWarnings("unchecked")
            ComboBox<Object> targetBox = findAll(playground, ComboBox.class).stream()
                .filter(ComboBox::isVisible)
                .map(cb -> (ComboBox<Object>) cb)
                .filter(cb -> cb.getItems().stream().anyMatch(item -> item.toString().startsWith("left")))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Expected left/right reuse picker after cold-start selection"));
            targetBox.setValue(targetBox.getItems().getFirst());
            findButton(playground, "Apply").fire();

            var inputs = formTextInputs(playground);
            assertEquals("Reused cold-start OCR text", inputs.get(0).getText());
            inputs.get(1).setText("Comparison target text");
            findButton(playground, "Run").fire();
            return null;
        });

        waitUntil(() -> !server.submittedRequests().isEmpty()
            && findAll(playground, Button.class).stream()
                .anyMatch(b -> "Compare".equals(b.getText()) && !b.isDisabled()),
            "TextSimilarity Run completed and Playground Compare enabled");

        // 1) Jump from PlaygroundView -> RunComparison (opens submitted Run in Run A).
        onFxThread(() -> {
            findButton(playground, "Compare").fire();
            assertEquals(1, workspaceTabs(playground).getSelectionModel().getSelectedIndex(),
                "Expected Comparison tab selected");
            return null;
        });

        RunComparison comp = onFxThread(() -> findAll(playground, RunComparison.class).getFirst());
        waitUntil(() -> !comp.isDisabled() && findAll(comp, ComboBox.class).stream()
            .filter(cb -> "Select Run".equals(cb.getPromptText()))
            .anyMatch(cb -> cb.getValue() != null),
            "Playground Compare loaded Run into Run A");

        // 2) Jump from ActivityView -> RunComparison (opens seededRunId alongside Run A without overwriting).
        onFxThread(() -> {
            findButton(activity, "Compare").fire();
            assertEquals(1, workspaceTabs(playground).getSelectionModel().getSelectedIndex());
            return null;
        });

        waitUntil(() -> {
            var selectors = findAll(comp, ComboBox.class).stream()
                .filter(cb -> "Select Run".equals(cb.getPromptText()))
                .toList();
            return !comp.isDisabled()
                && selectors.size() == 2
                && selectors.get(0).getValue() != null
                && selectors.get(1).getValue() != null;
        }, "ActivityView Compare opened seeded Run in Run B alongside Playground Run in Run A");

        onFxThread(() -> {
            @SuppressWarnings("unchecked")
            List<ComboBox<RunSummary>> selectors = findAll(comp, ComboBox.class).stream()
                .filter(cb -> "Select Run".equals(cb.getPromptText()))
                .map(cb -> (ComboBox<RunSummary>) cb)
                .toList();
            assertNotNull(selectors.get(0).getValue());
            assertEquals(seededRunId, selectors.get(1).getValue().id());
            return null;
        });
    }

    @Test
    void reAppliesPendingIncompatibleReuseValueWhenSwitchingToCompatibleOperation() throws Exception {
        var ops = directUseOperations();
        server = new MockCoreServer(ops);

        onFxThread(() -> {
            playground = new PlaygroundView();
            playground.setObserving(true);
            return null;
        });
        waitUntil(() -> !playground.isDisabled() && discoveredOperations(playground).size() == ops.size(),
            "operations discovered");

        selectOperation(playground, OP_OCR);
        onFxThread(() -> {
            playground.reuseValue(JSON.valueToTree(List.of("doc1", "doc2")));
            assertTrue(findAll(playground, Label.class).stream()
                .anyMatch(l -> isEffectivelyVisible(l) && l.getText().contains("not compatible with OCR Recognize")),
                "Expected incompatibility banner for OCR Recognize");
            return null;
        });

        selectOperation(playground, OP_RANK);
        onFxThread(() -> {
            assertFalse(findAll(playground, Label.class).stream()
                .anyMatch(l -> isEffectivelyVisible(l) && l.getText().contains("not compatible")),
                "Expected reuse banner to clear when switching to compatible Lexical Rank");
            var inputs = formTextInputs(playground);
            assertEquals(4, inputs.size(), "Expected query, 2 candidate items, and topK");
            assertEquals("doc1", inputs.get(1).getText());
            assertEquals("doc2", inputs.get(2).getText());
            return null;
        });
    }
}
