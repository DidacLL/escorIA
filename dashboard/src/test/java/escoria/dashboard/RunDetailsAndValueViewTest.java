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
    // #150 & #134: ResultSummary across shipped Operation & Family contracts
    // -------------------------------------------------------------------------

    @Test
    void resultSummaryFormatsShippedOperationContractsAndStates() {
        var op = new OperationDTO(
            "escoria.operations.ranking.LexicalRank",
            "Lexical Rank",
            "BM25 lexical ranking.",
            scalar("void"),
            scalar("void"),
            List.of("escoria.families.Rank")
        );

        // Rank (non-empty and 0 matches)
        var rankOutput = JSON.createObjectNode();
        var matches = rankOutput.putArray("matches");
        matches.addObject().put("index", 2).put("text", "Invoice #104 overdue").put("score", 0.9125);
        matches.addObject().put("index", 0).put("text", "Payment receipt").put("score", 0.42);
        var rankSum = ResultSummary.summarize(completedRun(op.className(), rankOutput), op);
        assertEquals(ResultSummary.Tone.SUCCESS, rankSum.tone());
        assertEquals("2 matches", rankSum.badge());
        assertTrue(rankSum.headline().contains("Invoice #104 overdue"));
        assertTrue(rankSum.details().contains("idx 2"));
        assertFalse(rankSum.scoreNote().isBlank());

        var emptyRank = JSON.createObjectNode();
        emptyRank.putArray("matches");
        var emptyRankSum = ResultSummary.summarize(completedRun(op.className(), emptyRank), op);
        assertEquals(ResultSummary.Tone.WARNING, emptyRankSum.tone());
        assertEquals("0 matches", emptyRankSum.badge());
        assertEquals("No matches returned", emptyRankSum.headline());

        // TextSimilarity
        var simSum = ResultSummary.summarize(
            completedRun("escoria.operations.similarity.LevenshteinSimilarity",
                JSON.createObjectNode().put("score", 0.875)),
            null);
        assertEquals("Similarity", simSum.badge());
        assertTrue(simSum.headline().contains("0.875"));
        assertFalse(simSum.scoreNote().isBlank());

        // Extract (found & not found)
        var extractFound = JSON.createObjectNode()
            .put("found", true).put("value", "55 kg").put("start", 9).put("end", 14).put("score", 0.92);
        var extractFoundSum = ResultSummary.summarize(completedRun("escoria.families.Extract", extractFound), null);
        assertEquals("Extracted", extractFoundSum.badge());
        assertTrue(extractFoundSum.headline().contains("55 kg"));
        assertTrue(extractFoundSum.details().contains("[9..14)"));

        var extractMissing = JSON.createObjectNode()
            .put("found", false).put("value", "").put("start", -1).put("end", -1).put("score", 0.1);
        var extractMissingSum = ResultSummary.summarize(completedRun("escoria.families.Extract", extractMissing), null);
        assertEquals(ResultSummary.Tone.WARNING, extractMissingSum.tone());
        assertEquals("Not found", extractMissingSum.badge());
        assertEquals("Not found", extractMissingSum.headline());

        // EvidenceEvaluate (with & without score)
        var evWithScore = JSON.createObjectNode()
            .put("verdict", "SUPPORTED").put("score", 0.88).put("explanation", "Matches invoice.");
        var evWithSum = ResultSummary.summarize(completedRun("escoria.families.EvidenceEvaluate", evWithScore), null);
        assertEquals(ResultSummary.Tone.SUCCESS, evWithSum.tone());
        assertEquals("SUPPORTED", evWithSum.badge());
        assertTrue(evWithSum.headline().contains("score 0.88"));
        assertEquals("Matches invoice.", evWithSum.details());

        var evNoScore = JSON.createObjectNode()
            .put("verdict", "CONTRADICTED").putNull("score").put("explanation", "Dates conflict.");
        var evNoScoreSum = ResultSummary.summarize(completedRun("escoria.families.EvidenceEvaluate", evNoScore), null);
        assertEquals(ResultSummary.Tone.DANGER, evNoScoreSum.tone());
        assertEquals("CONTRADICTED", evNoScoreSum.badge());
        assertTrue(evNoScoreSum.headline().contains("score absent (null)"));
        assertEquals("Dates conflict.", evNoScoreSum.details());

        // StructuredPredicateEvaluate (verdict + explanation, no score field)
        var predOut = JSON.createObjectNode()
            .put("verdict", "SUPPORTED").put("explanation", "10 >= 5");
        var predSum = ResultSummary.summarize(
            completedRun("escoria.operations.evidence.StructuredPredicateEvaluate", predOut), null);
        assertEquals("SUPPORTED", predSum.badge());
        assertEquals("SUPPORTED", predSum.headline());
        assertEquals("10 >= 5", predSum.details());
        assertTrue(predSum.scoreNote().contains("no numeric score"));

        // Classify (label & abstained)
        var clsOk = JSON.createObjectNode().put("label", "urgent").put("score", 0.91).put("abstained", false);
        var clsOkSum = ResultSummary.summarize(completedRun("escoria.families.Classify", clsOk), null);
        assertEquals("Classified", clsOkSum.badge());
        assertTrue(clsOkSum.headline().contains("urgent"));
        assertTrue(clsOkSum.headline().contains("0.91"));

        var clsAbstained = JSON.createObjectNode().put("label", "").put("score", 0.51).put("abstained", true);
        var clsAbstSum = ResultSummary.summarize(completedRun("escoria.families.Classify", clsAbstained), null);
        assertEquals(ResultSummary.Tone.WARNING, clsAbstSum.tone());
        assertEquals("Abstained", clsAbstSum.badge());

        // OptionResolve (SELECTED / AMBIGUOUS / UNRESOLVED)
        var optSel = JSON.createObjectNode().put("status", "SELECTED").put("optionId", "opt-1");
        assertEquals("Selected", ResultSummary.summarize(completedRun("OptionResolve", optSel), null).badge());
        assertTrue(ResultSummary.summarize(completedRun("OptionResolve", optSel), null).headline().contains("opt-1"));

        var optAmb = JSON.createObjectNode().put("status", "AMBIGUOUS");
        optAmb.putArray("ambiguousIds").add("a").add("b");
        var optAmbSum = ResultSummary.summarize(completedRun("OptionResolve", optAmb), null);
        assertEquals("Ambiguous", optAmbSum.badge());
        assertTrue(optAmbSum.headline().contains("2 competing options"));
        assertTrue(optAmbSum.details().contains("a, b"));

        var optUnres = JSON.createObjectNode().put("status", "UNRESOLVED");
        optUnres.putNull("optionId");
        assertEquals("Unresolved", ResultSummary.summarize(completedRun("OptionResolve", optUnres), null).badge());

        // OcrRecognize
        var ocrOut = JSON.createObjectNode().put("text", "Hello OCR").put("language", "eng");
        ocrOut.putArray("boxes").addObject().put("text", "Hello").put("confidence", 95.0);
        var ocrSum = ResultSummary.summarize(completedRun("OcrRecognize", ocrOut), null);
        assertEquals("OCR", ocrSum.badge());
        assertTrue(ocrSum.headline().contains("1 word box(es) (eng)"));
        assertEquals("Hello OCR", ocrSum.details());

        // SpeechRecognize
        var speechOut = JSON.createObjectNode().put("transcript", "pay invoice");
        var speechWords = speechOut.putArray("words");
        speechWords.addObject().put("word", "pay");
        speechWords.addObject().put("word", "invoice");
        var speechSum = ResultSummary.summarize(completedRun("SpeechRecognize", speechOut), null);
        assertEquals("2 words", speechSum.badge());
        assertEquals("Transcript (2 word(s))", speechSum.headline());
        assertEquals("pay invoice", speechSum.details());

        // DocumentRecognizeRoutine
        var docOut = JSON.createObjectNode();
        var pages = docOut.putArray("pages");
        pages.addObject().put("page", 1).put("hasNativeText", true).put("text", "Page one text").putArray("boxes");
        pages.addObject().put("page", 2).put("hasNativeText", false).put("text", "Scan text")
            .putArray("boxes").addObject().put("text", "Scan");
        var docSum = ResultSummary.summarize(completedRun("DocumentRecognizeRoutine", docOut), null);
        assertEquals("2 pages", docSum.badge());
        assertTrue(docSum.headline().contains("1 native, 1 scanned/blank, 1 word box(es)"));
        assertTrue(docSum.details().contains("Page 1: Page one text"));

        // Cluster
        var clusterOut = JSON.createObjectNode();
        var groups = clusterOut.putArray("groups");
        groups.addObject().put("groupId", 0).putArray("itemIndices").add(0).add(2);
        groups.addObject().put("groupId", 1).putArray("itemIndices").add(1);
        var clusterSum = ResultSummary.summarize(completedRun("Cluster", clusterOut), null);
        assertEquals("2 groups", clusterSum.badge());
        assertTrue(clusterSum.headline().contains("2 cluster group(s) covering 3 item(s)"));

        // PairAssignment
        var pairOut = JSON.createObjectNode().put("totalWeight", 0.75);
        pairOut.putArray("matches").addObject().put("left", "A").put("right", "B").put("weight", 0.75);
        pairOut.putArray("unmatchedLeft").add("C");
        pairOut.putArray("unmatchedRight");
        var pairSum = ResultSummary.summarize(completedRun("PairAssignment", pairOut), null);
        assertEquals("1 pair", pairSum.badge());
        assertTrue(pairSum.headline().contains("1 matched pair(s)"));
        assertTrue(pairSum.details().contains("A ↔ B"));
        assertTrue(pairSum.details().contains("Unmatched: 1 left, 0 right."));

        // LineDiff
        var diffOut = JSON.createObjectNode().put("unchanged", 3).put("inserted", 2).put("deleted", 1);
        var diffEdits = diffOut.putArray("edits");
        diffEdits.addObject().put("type", "INSERT");
        diffEdits.addObject().put("type", "DELETE");
        var diffSum = ResultSummary.summarize(completedRun("LineDiff", diffOut), null);
        assertEquals("Diff", diffSum.badge());
        assertEquals("3 unchanged, +2 inserted, -1 deleted", diffSum.headline());
        assertEquals("2 line edit record(s).", diffSum.details());

        // DescriptiveStats
        var statsOut = JSON.createObjectNode()
            .put("count", 5).put("mean", 10.0).put("median", 9.0)
            .put("min", 2.0).put("max", 20.0).put("stdDev", 6.5)
            .put("q1", 5.0).put("q3", 15.0).put("mad", 4.0);
        var statsSum = ResultSummary.summarize(completedRun("DescriptiveStats", statsOut), null);
        assertEquals("n=5", statsSum.badge());
        assertTrue(statsSum.headline().contains("mean 10"));
        assertTrue(statsSum.headline().contains("median 9"));
        assertTrue(statsSum.details().contains("Q1 5"));

        // Empty / void output
        var voidSum = ResultSummary.summarize(completedRun("VoidOp", null), null);
        assertEquals("No output", voidSum.badge());
        assertEquals("Completed without an output", voidSum.headline());

        // Failed Run
        Instant t0 = Instant.parse("2026-12-25T10:00:00Z");
        Instant t1 = Instant.parse("2026-12-25T10:00:00.100Z");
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
