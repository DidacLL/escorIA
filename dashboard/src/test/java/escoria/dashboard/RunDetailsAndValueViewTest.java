package escoria.dashboard;

import escoria.protocol.FieldDTO;
import escoria.protocol.OperationDTO;
import escoria.protocol.RunDTO;
import escoria.protocol.TypeDTO;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TitledPane;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RunDetailsAndValueViewTest {

    private static final ObjectMapper JSON = JsonMapper.builder().build();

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
            throw new RuntimeException("Timed out waiting for FX thread", e);
        }
    }

    private static TypeDTO scalar(String name) {
        return new TypeDTO(name, "", null, null, null);
    }

    private static TypeDTO recordType(String name, List<FieldDTO> fields) {
        return new TypeDTO(name, "", null, fields, null);
    }

    private static RunDTO completedRun(String opClass, JsonNode output) {
        return completedRun(opClass, List.of(), output);
    }

    private static RunDTO completedRun(String opClass, List<JsonNode> intermediates, JsonNode output) {
        Instant t0 = Instant.parse("2026-12-25T10:00:00Z");
        Instant t1 = Instant.parse("2026-12-25T10:00:00.250Z");
        return new RunDTO(UUID.randomUUID(), "dashboard", opClass, null, intermediates, output, t0, t1, null, null);
    }

    private static <T extends Node> List<T> findAll(Parent root, Class<T> type) {
        var found = new ArrayList<T>();
        collect(root, type, found);
        return found;
    }

    private static <T extends Node> void collect(Parent parent, Class<T> type, List<T> found) {
        for (Node child : parent.getChildrenUnmodifiable()) {
            if (type.isInstance(child)) {
                found.add(type.cast(child));
            }
            if (child instanceof TitledPane pane && pane.getContent() instanceof Parent contentParent) {
                if (type.isInstance(pane.getContent())) {
                    found.add(type.cast(pane.getContent()));
                }
                collect(contentParent, type, found);
            } else if (child instanceof Parent nested) {
                collect(nested, type, found);
            }
        }
    }

    private static Button findButton(Parent root, String text) {
        return findAll(root, Button.class).stream()
            .filter(b -> text.equals(b.getText()))
            .findFirst()
            .orElseThrow(() -> new AssertionError("Button not found: " + text));
    }

    // -------------------------------------------------------------------------
    // Generic TypeDTO & JsonNode ResultSummary across shapes and Run states
    // -------------------------------------------------------------------------

    @Test
    void resultSummaryFormatsGenericOutputsAndRunStates() {
        var outputType = recordType("escoria.test.CustomOp$Result", List.of(
            new FieldDTO("status", "", scalar("java.lang.String")),
            new FieldDTO("score", "", scalar("double")),
            new FieldDTO("items", "", scalar("java.util.List<java.lang.String>")),
            new FieldDTO("metadata", "", scalar("java.lang.Object"))
        ));
        var op = new OperationDTO(
            "escoria.test.CustomOp",
            "Custom Op",
            "Generic operation summary test.",
            scalar("void"),
            outputType,
            List.of("escoria.families.SampleFamily")
        );

        // Object with TypeDTO (>3 fields overflows cleanly into details)
        var objOutput = JSON.createObjectNode();
        objOutput.put("status", "OK");
        objOutput.put("score", 0.9125);
        objOutput.putArray("items").add("alpha").add("beta");
        objOutput.putObject("metadata").put("source", "local");
        var objSum = ResultSummary.summarize(completedRun(op.className(), objOutput), op);
        assertEquals(ResultSummary.Tone.SUCCESS, objSum.tone());
        assertEquals("CustomOp.Result", objSum.badge());
        assertTrue(objSum.headline().contains("status: OK"), objSum.headline());
        assertTrue(objSum.headline().contains("score: 0.9125"), objSum.headline());
        assertTrue(objSum.headline().contains("items: 2 item(s)"), objSum.headline());
        assertTrue(objSum.headline().contains("+1 more"), objSum.headline());
        assertTrue(objSum.details().contains("metadata: {1 field(s)}"), objSum.details());
        assertTrue(objSum.methodContext().contains("Method: Custom Op [SampleFamily]"), objSum.methodContext());

        // Object without OperationDTO/TypeDTO falls back to generic "Output" badge
        var unknownObj = JSON.createObjectNode().put("value", "55 kg").put("count", 3);
        var unknownObjSum = ResultSummary.summarize(completedRun("escoria.test.UnknownOp", unknownObj), null);
        assertEquals(ResultSummary.Tone.SUCCESS, unknownObjSum.tone());
        assertEquals("Output", unknownObjSum.badge());
        assertEquals("value: 55 kg · count: 3", unknownObjSum.headline());
        assertEquals("", unknownObjSum.details());

        // Empty object
        var emptyObjSum = ResultSummary.summarize(completedRun("escoria.test.EmptyOp", JSON.createObjectNode()), null);
        assertEquals("Output", emptyObjSum.badge());
        assertEquals("Empty object", emptyObjSum.headline());

        // Array output
        var arrOut = JSON.createArrayNode().add("first").add("second").add("third").add("fourth");
        var arrSum = ResultSummary.summarize(completedRun("escoria.test.ListOp", arrOut), null);
        assertEquals(ResultSummary.Tone.SUCCESS, arrSum.tone());
        assertEquals("Completed", arrSum.badge());
        assertTrue(arrSum.headline().startsWith("4 item(s) — first, second, third"), arrSum.headline());

        // Scalar outputs (string, number, boolean)
        var strSum = ResultSummary.summarize(completedRun("escoria.test.StrOp", JSON.valueToTree("hello world")), null);
        assertEquals("Completed", strSum.badge());
        assertEquals("hello world", strSum.headline());

        var numSum = ResultSummary.summarize(completedRun("escoria.test.NumOp", JSON.valueToTree(42.5)), null);
        assertEquals("Completed", numSum.badge());
        assertEquals("42.5", numSum.headline());

        var boolSum = ResultSummary.summarize(completedRun("escoria.test.BoolOp", JSON.valueToTree(true)), null);
        assertEquals("Completed", boolSum.badge());
        assertEquals("true", boolSum.headline());

        // Empty / void output
        var voidSum = ResultSummary.summarize(completedRun("VoidOp", null), null);
        assertEquals(ResultSummary.Tone.NEUTRAL, voidSum.tone());
        assertEquals("No output", voidSum.badge());
        assertEquals("Completed without an output", voidSum.headline());

        // Queued & Running states with intermediate output
        Instant t0 = Instant.parse("2026-12-25T10:00:00Z");
        Instant t1 = Instant.parse("2026-12-25T10:00:00.100Z");
        var queuedRun = new RunDTO(UUID.randomUUID(), "dashboard", "QueuedOp", null, List.of(), null,
            null, null, null, null);
        var queuedSum = ResultSummary.summarize(queuedRun, null);
        assertEquals(ResultSummary.Tone.NEUTRAL, queuedSum.tone());
        assertEquals("Queued", queuedSum.badge());

        var runningRun = new RunDTO(UUID.randomUUID(), "dashboard", "RunningOp", null,
            List.of(JSON.valueToTree("step 1")), null, t0, null, null, null);
        var runningSum = ResultSummary.summarize(runningRun, null);
        assertEquals(ResultSummary.Tone.WARNING, runningSum.tone());
        assertEquals("Running", runningSum.badge());
        assertTrue(runningSum.details().contains("step 1"), runningSum.details());

        // Failed Run
        var failedRun = new RunDTO(UUID.randomUUID(), "dashboard", "FailingOp", null, List.of(), null,
            t0, t1, "java.lang.IllegalStateException: Missing model\n\tat Foo.bar(Foo.java:10)", null);
        var failedSum = ResultSummary.summarize(failedRun, null);
        assertEquals(ResultSummary.Tone.DANGER, failedSum.tone());
        assertEquals("Failed", failedSum.badge());
        assertEquals("Failed: java.lang.IllegalStateException: Missing model", failedSum.headline());
    }

    // -------------------------------------------------------------------------
    // #134, #150, #151: RunDetails contracts
    // -------------------------------------------------------------------------

    @Test
    void runDetailsPassesOutputTypeToIntermediatesPromotesSummaryPropagatesReuseAndSkipsIdenticalPoll() {
        TypeDTO outputType = recordType("ScoredResult", List.of(
            new FieldDTO("score", "Method-specific relevance score.", scalar("double")),
            new FieldDTO("label", "Assigned category.", scalar("java.lang.String"))
        ));
        var op = new OperationDTO(
            "escoria.test.ScoredOp",
            "Scored Operation",
            "Computes scored intermediate and final outputs.",
            scalar("java.lang.String"),
            outputType,
            List.of()
        );
        var labels = new RunLabels();
        labels.update(List.of(op));

        ObjectNode inter1 = JSON.createObjectNode().put("score", 0.42).put("label", "draft");
        ObjectNode finalOut = JSON.createObjectNode().put("score", 0.95).put("label", "final");
        Instant t0 = Instant.parse("2026-12-25T10:00:00Z");
        Instant t1 = Instant.parse("2026-12-25T10:00:00.300Z");
        UUID runId = UUID.randomUUID();
        var run = new RunDTO(runId, "dashboard", op.className(), JSON.valueToTree("hello"),
            List.of(inter1), finalOut, t0, t1, null, null);
        var identicalCopy = new RunDTO(runId, "dashboard", op.className(), JSON.valueToTree("hello"),
            List.of(inter1.deepCopy()), finalOut.deepCopy(), t0, t1, null, null);

        onFxThread(() -> {
            var details = new RunDetails(labels);
            var reused = new ArrayList<JsonNode>();

            // Set reuse handler BEFORE showing run so dynamically created intermediateViews receive it.
            details.setOnReuseValue(reused::add);
            details.show(run);

            // Outcome banner and ResultSummary appear above Output TitledPane.
            var outcomeBanner = details.getContent().lookup(".run-outcome-banner");
            assertNotNull(outcomeBanner);
            var summaryCard = details.getContent().lookup(".result-summary-card");
            assertNotNull(summaryCard);
            assertTrue(summaryCard.isVisible());

            List<TitledPane> panes = findAll((Parent) details.getContent(), TitledPane.class);
            TitledPane outputPane = panes.stream().filter(p -> "Output".equals(p.getText())).findFirst().orElseThrow();
            TitledPane interSection = panes.stream()
                .filter(p -> "Intermediate outputs (1)".equals(p.getText())).findFirst().orElseThrow();

            Parent contentVBox = summaryCard.getParent();
            int summaryIdx = contentVBox.getChildrenUnmodifiable().indexOf(summaryCard);
            int outputIdx = contentVBox.getChildrenUnmodifiable().indexOf(outputPane);
            assertTrue(summaryIdx >= 0 && outputIdx > summaryIdx,
                "ResultSummary must be placed above raw Output ValueView");

            ValueView outputView = (ValueView) outputPane.getContent();
            TitledPane inter1Pane = findAll((Parent) interSection.getContent(), TitledPane.class).stream()
                .filter(p -> "Output 1".equals(p.getText())).findFirst().orElseThrow();
            ValueView inter1View = (ValueView) inter1Pane.getContent();

            // Verify outputType was passed to intermediate ValueView (selecting "score" displays FieldDTO description).
            @SuppressWarnings("unchecked")
            TreeView<Object> interTree = findAll(inter1View, TreeView.class).getFirst();
            interTree.getSelectionModel().select(0);
            Label interDesc = (Label) inter1View.lookup(".value-view-description");
            assertTrue(interDesc.isVisible());
            assertEquals("Method-specific relevance score.", interDesc.getText());

            // Verify Reuse value… works on both output and dynamically created intermediate ValueView.
            findButton(outputView, "Reuse value…").fire();
            findButton(inter1View, "Reuse value…").fire();
            assertEquals(List.of(finalOut, inter1.get("score")), reused);

            // Re-wire setOnReuseValue AFTER intermediateViews already exist and verify propagation.
            var reusedAfter = new ArrayList<JsonNode>();
            details.setOnReuseValue(reusedAfter::add);
            findButton(inter1View, "Reuse value…").fire();
            assertEquals(List.of(inter1.get("score")), reusedAfter);

            // Identical RunDTO poll skips rebuild, preserving tree selection & scroll position.
            @SuppressWarnings("unchecked")
            TreeView<Object> outputTree = findAll(outputView, TreeView.class).getFirst();
            outputTree.getSelectionModel().select(1);
            TreeItem<Object> selectedBefore = outputTree.getSelectionModel().getSelectedItem();
            details.setVvalue(0.45);

            details.show(identicalCopy);
            assertSame(selectedBefore, outputTree.getSelectionModel().getSelectedItem());
            assertEquals(0.45, details.getVvalue(), 1e-6);

            // Empty output and failed state rendering
            details.show(completedRun(op.className(), null));
            assertEquals("Completed without an output", ((Label) outcomeBanner.lookup(".run-outcome-title")).getText());
            assertFalse(outputPane.isVisible());

            var failed = new RunDTO(UUID.randomUUID(), "dashboard", op.className(), null, List.of(), null,
                t0, t1, "java.lang.RuntimeException: boom\n\tat Main.run(Main.java:5)", null);
            details.show(failed);
            assertTrue(((Label) outcomeBanner.lookup(".run-outcome-title")).getText().startsWith("Failed: "));
            TitledPane failurePane = findAll((Parent) details.getContent(), TitledPane.class).stream()
                .filter(p -> "Failure details".equals(p.getText())).findFirst().orElseThrow();
            assertTrue(failurePane.isVisible());
            assertTrue(failurePane.isExpanded());
            return null;
        });
    }

    // -------------------------------------------------------------------------
    // #151: ValueView preview, exact decimals, Copy JSON, & Reuse value…
    // -------------------------------------------------------------------------

    @Test
    void valueViewShowsPreviewForStructuredObjectsPreservesExactDecimalsAndTogglesCopyJsonAndReuse() {
        ObjectNode exactNode = JSON.createObjectNode();
        exactNode.set("bigInt", JSON.valueToTree(new BigInteger("9007199254740993")));
        exactNode.set("precise", JSON.valueToTree(new BigDecimal("12345678901234567890.12345678901234567890")));
        exactNode.put("note", "line1\nline2");

        onFxThread(() -> {
            var view = new ValueView();
            var reused = new AtomicReference<JsonNode>();
            view.setOnReuseValue(reused::set);

            // 1. Structured object keeps preview TextArea visible and selectable, hides Copy JSON
            view.show(exactNode);
            TextArea preview = findAll(view, TextArea.class).getFirst();
            assertTrue(preview.isVisible());
            assertFalse(preview.isEditable());
            assertEquals(exactNode.toPrettyString().replace("\r\n", "\n"), preview.getText());
            assertEquals(exactNode, view.selectedValue());

            Button copyValueBtn = findButton(view, "Copy value");
            Button copyJsonBtn = findButton(view, "Copy JSON");
            assertFalse(copyValueBtn.isDisabled());
            assertFalse(copyJsonBtn.isVisible());

            // Exact decimal/bigInt preservation
            assertEquals(exactNode.toPrettyString(), ValueView.exportText(exactNode));
            assertTrue(preview.getText().contains("9007199254740993"));
            assertTrue(preview.getText().contains("12345678901234567890.12345678901234567890"));

            // Trigger Reuse value… for root object
            findButton(view, "Reuse value…").fire();
            assertEquals(exactNode, reused.get());

            // 2. Selecting string child shows Copy JSON and triggers Reuse value… for sub-node
            @SuppressWarnings("unchecked")
            TreeView<Object> tree = findAll(view, TreeView.class).getFirst();
            tree.getSelectionModel().select(2); // "note" string node
            assertEquals(exactNode.get("note"), view.selectedValue());
            assertTrue(copyJsonBtn.isVisible());
            assertFalse(copyJsonBtn.isDisabled());
            assertEquals("line1\nline2", preview.getText());

            findButton(view, "Reuse value…").fire();
            assertEquals(exactNode.get("note"), reused.get());

            // Selecting numeric child hides Copy JSON again
            tree.getSelectionModel().select(1); // "precise" BigDecimal node
            assertEquals(exactNode.get("precise"), view.selectedValue());
            assertFalse(copyJsonBtn.isVisible());

            // Whole value button restores root selection
            findButton(view, "Whole value").fire();
            assertEquals(exactNode, view.selectedValue());

            // 3. Array keeps preview visible too
            var arr = JSON.createArrayNode().add("x").add("y");
            view.show(arr);
            assertTrue(preview.isVisible());
            assertEquals(arr.toPrettyString().replace("\r\n", "\n"), preview.getText());
            assertFalse(copyJsonBtn.isVisible());

            // 4. Standalone string shows Copy JSON and exports raw text
            var strNode = JSON.valueToTree("hello \"world\"");
            view.show(strNode);
            assertTrue(preview.isVisible());
            assertEquals("hello \"world\"", preview.getText());
            assertTrue(copyJsonBtn.isVisible());
            assertFalse(copyJsonBtn.isDisabled());
            assertEquals("hello \"world\"", ValueView.exportText(strNode));

            // 5. Large string truncates preview with hint while exportText stays exact
            String huge = "A".repeat(ValueView.PREVIEW_CHAR_LIMIT + 500);
            var hugeNode = JSON.valueToTree(huge);
            view.show(hugeNode);
            assertEquals(ValueView.PREVIEW_CHAR_LIMIT, preview.getText().length());
            Label hint = (Label) view.lookup(".value-view-hint");
            assertTrue(hint.isVisible());
            assertEquals(huge, ValueView.exportText(hugeNode));
            return null;
        });
    }
}
