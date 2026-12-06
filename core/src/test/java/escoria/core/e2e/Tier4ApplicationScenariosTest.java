package escoria.core.e2e;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.callable.learning.AllocationDestination;
import escoria.callable.learning.AllocationItem;
import escoria.callable.learning.AllocationRequest;
import escoria.callable.learning.AllocationResult;
import escoria.callable.learning.AllocationStatus;
import escoria.callable.learning.Classification;
import escoria.callable.learning.ClassifyNbRequest;
import escoria.callable.learning.Correspondences;
import escoria.callable.learning.Estimate;
import escoria.callable.learning.FitNbRequest;
import escoria.callable.learning.KeyedItem;
import escoria.callable.learning.LabeledText;
import escoria.callable.learning.MatchKeysRequest;
import escoria.callable.learning.MeanState;
import escoria.callable.learning.NbModel;
import escoria.callable.learning.PairEvidence;
import escoria.callable.learning.UpdateMeanRequest;
import escoria.callable.learning.WeightedMatch;
import escoria.callable.learning.WeightedMatchRequest;
import escoria.callable.semantic.ChoiceResult;
import escoria.callable.semantic.ChooseText;
import escoria.callable.semantic.DenseRetrievalRequest;
import escoria.callable.semantic.DenseText;
import escoria.callable.semantic.E5Role;
import escoria.callable.semantic.EvidenceClaim;
import escoria.callable.semantic.EvidenceVerdict;
import escoria.callable.semantic.JudgeRequest;
import escoria.callable.semantic.Judgment;
import escoria.callable.semantic.PreparedCandidate;
import escoria.callable.semantic.RankedResult;
import escoria.callable.semantic.RetrievalRequest;
import escoria.callable.semantic.RetrievedResult;
import escoria.callable.semantic.Score;
import escoria.callable.semantic.SelectionRequest;
import escoria.callable.semantic.SparseRetrievalRequest;
import escoria.callable.semantic.SparseText;
import escoria.callable.semantic.TextCandidate;
import escoria.callable.semantic.TextCriterion;
import escoria.callable.semantic.TextCriterionMode;
import escoria.callable.semantic.TextInput;
import escoria.callable.semantic.TextPair;
import escoria.callable.text.EvidenceRequest;
import escoria.callable.text.EvidenceResult;
import escoria.callable.text.LineForm;
import escoria.callable.text.PatternExtractionRequest;
import escoria.callable.text.ReformulationResult;
import escoria.callable.text.SummaryResult;
import escoria.callable.text.TextPart;
import escoria.callable.text.TextSpan;
import escoria.core.e2e.E2ESupport.CoreHarness;
import escoria.core.e2e.E2ESupport.IpcClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static escoria.core.e2e.E2ESupport.DEFAULT_AVAILABLE_25_OPERATIONS;
import static escoria.core.e2e.E2ESupport.FAMILY_CHOOSE_TEXT;
import static escoria.core.e2e.E2ESupport.arr;
import static escoria.core.e2e.E2ESupport.assertFeasibleAllocationWitness;
import static escoria.core.e2e.E2ESupport.candidate;
import static escoria.core.e2e.E2ESupport.childCalls;
import static escoria.core.e2e.E2ESupport.labeledText;
import static escoria.core.e2e.E2ESupport.obj;
import static escoria.core.e2e.E2ESupport.readJson;
import static escoria.core.e2e.E2ESupport.rootCall;
import static escoria.core.e2e.E2ESupport.seedLocalE5Enabled;
import static escoria.core.e2e.E2ESupport.seedLocalQwenEnabled;
import static escoria.core.e2e.E2ESupport.seedRankedE5;
import static escoria.core.e2e.E2ESupport.seedRankedLexical;
import static escoria.core.e2e.E2ESupport.seedStopwords;
import static escoria.core.e2e.E2ESupport.syntheticDenseText;
import static escoria.core.e2e.E2ESupport.textPart;
import static escoria.core.e2e.E2ESupport.toJson;
import static escoria.core.e2e.E2ESupport.writeJson;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tier 4: Real-world multi-feature workflows, READINESS.md checks,
 * Routine authoring/diagnostics lifecycle, and cross-runtime JSON reuse (20 scenarios).
 */
class Tier4ApplicationScenariosTest {

    @TempDir
    Path tempDir;

    @Test
    void t401_readinessAdvancePreparationMeanStateAcrossSeparateRuntimes() throws Exception {
        Path appData1 = tempDir.resolve("runtime1");
        Path appData2 = tempDir.resolve("runtime2");
        Path stateFile = tempDir.resolve("mean-state.json");

        String execId1;
        try (var h1 = CoreHarness.start(appData1)) {
            ObjectNode updateIn = obj();
            updateIn.set("previous", obj().put("count", 3).put("sum", "30"));
            updateIn.set("added", arr().add("20"));
            ObjectNode insp1 = h1.invokeAndExpectSuccess("estimate.mean.update", updateIn);
            execId1 = insp1.path("execution").path("executionId").asText();
            MeanState updated = E2ESupport.fromJson(rootCall(insp1).get("result"), MeanState.class);
            assertEquals(4L, updated.count());
            assertEquals(0, new BigDecimal("50").compareTo(updated.sum()));
            writeJson(stateFile, toJson(updated));
        }

        try (var h2 = CoreHarness.start(appData2)) {
            // Runtime 2 has no execution logs from Runtime 1
            assertEquals(0, h2.listExecutions().path("executions").size());
            JsonNode retained = readJson(stateFile);
            ObjectNode insp2 = h2.invokeAndExpectSuccess("estimate.mean.prepared", retained);
            String execId2 = insp2.path("execution").path("executionId").asText();
            assertNotEquals(execId1, execId2);
            Estimate est = E2ESupport.fromJson(rootCall(insp2).get("result"), Estimate.class);
            assertEquals(4L, est.count());
            assertEquals(0, new BigDecimal("12.5").compareTo(est.value().orElseThrow()));

            String rid = h2.saveStandaloneRoutine("ReadPreparedMeanFromFile", TextInput.class, Estimate.class, """
                    String raw = Files.readString(Path.of(input.text()), StandardCharsets.UTF_8);
                    long count = Long.parseLong(raw.replaceAll("(?s).*\\"count\\"\\\\s*:\\\\s*(\\\\d+).*", "$1"));
                    String sumStr = raw.replaceAll("(?s).*\\"sum\\"\\\\s*:\\\\s*\\"([^\\"]+)\\".*", "$1");
                    var op = operations().require("estimate.mean.prepared", MeanState.class, Estimate.class);
                    return op.call(new MeanState(count, new java.math.BigDecimal(sumStr)));
                    """);
            h2.restart();
            Estimate fromRoutine = h2.invokeResultAs(rid, obj().put("text", stateFile.toString()), Estimate.class);
            assertEquals(4L, fromRoutine.count());
            assertEquals(0, new BigDecimal("12.5").compareTo(fromRoutine.value().orElseThrow()));
        }
    }

    @Test
    void t402_readinessRetainedPreparedLexicalRetrievalAndSourceUpdate() throws Exception {
        Path appData1 = tempDir.resolve("r1");
        Path appData2 = tempDir.resolve("r2");
        Path jsonlFile = tempDir.resolve("retained-lexical.jsonl");

        record Row(String id, String path, int page, String text, SparseText sparse) {}
        List<TextCandidate> passages = List.of(
                new TextCandidate("p1", "Railway schedule for Monday morning departures.", List.of()),
                new TextCandidate("p2", "Cafeteria menu includes soup and salad.", List.of()),
                new TextCandidate("p3", "Invoice payment deadline is December 15.", List.of()),
                new TextCandidate("p4", "Browser proxy settings and TLS certificates.", List.of()),
                new TextCandidate("p5", "Backup rotation policy for weekly archives.", List.of()));

        try (var h1 = CoreHarness.start(appData1)) {
            List<String> lines = new ArrayList<>();
            for (int i = 0; i < passages.size(); i++) {
                TextCandidate p = passages.get(i);
                SparseText sp = h1.invokeResultAs("represent.lexical", obj().put("text", p.text()), SparseText.class);
                lines.add(E2ESupport.JSON.writeValueAsString(new Row(p.id(), "doc-" + i + ".txt", i + 1, p.text(), sp)));
            }
            Files.write(jsonlFile, lines, StandardCharsets.UTF_8);
        }

        try (var h2 = CoreHarness.start(appData2)) {
            List<Row> rows = new ArrayList<>();
            for (String line : Files.readAllLines(jsonlFile, StandardCharsets.UTF_8)) {
                rows.add(E2ESupport.JSON.readValue(line, Row.class));
            }
            String query = "invoice deadline";
            SparseText qSparse = h2.invokeResultAs("represent.lexical", obj().put("text", query), SparseText.class);
            List<PreparedCandidate<SparseText>> prepCands = rows.stream()
                    .map(r -> new PreparedCandidate<>(r.id(), r.sparse())).toList();
            RetrievedResult prepRes = h2.invokeResultAs("retrieve.prepared.lexical",
                    toJson(new SparseRetrievalRequest(qSparse, prepCands, 3)), RetrievedResult.class);
            RetrievedResult rawRes = h2.invokeResultAs("retrieve.lexical",
                    toJson(new RetrievalRequest(query, passages, 3)), RetrievedResult.class);
            assertEquals(rawRes, prepRes);
            assertEquals("p3", prepRes.hits().get(0).id());

            // Edit passage #2 on disk and re-prepare only passage #2
            String updatedText2 = "Updated invoice deadline notice: immediate payment deadline!";
            SparseText updatedSparse2 = h2.invokeResultAs("represent.lexical",
                    obj().put("text", updatedText2), SparseText.class);
            rows.set(1, new Row("p2", rows.get(1).path(), rows.get(1).page(), updatedText2, updatedSparse2));
            List<PreparedCandidate<SparseText>> updatedPrep = rows.stream()
                    .map(r -> new PreparedCandidate<>(r.id(), r.sparse())).toList();
            RetrievedResult afterUpdate = h2.invokeResultAs("retrieve.prepared.lexical",
                    toJson(new SparseRetrievalRequest(qSparse, updatedPrep, 3)), RetrievedResult.class);
            assertTrue(afterUpdate.hits().stream().limit(2).map(s -> s.id()).toList().contains("p2"));
        }
    }

    @Test
    void t403_readinessRetainedDenseTextReuseWithE5DisabledOffline() throws Exception {
        Path vectorsFile = tempDir.resolve("retained-dense.json");
        DenseText q = syntheticDenseText(E5Role.QUERY, 1.0, 0.0);
        List<PreparedCandidate<DenseText>> cands = List.of(
                new PreparedCandidate<>("d1", syntheticDenseText(E5Role.PASSAGE, 0.0, 1.0)),
                new PreparedCandidate<>("d2", syntheticDenseText(E5Role.PASSAGE, 0.9, 0.43588989)),
                new PreparedCandidate<>("d3", syntheticDenseText(E5Role.PASSAGE, 1.0, 0.0)),
                new PreparedCandidate<>("d4", syntheticDenseText(E5Role.PASSAGE, 0.5, 0.8660254)));
        writeJson(vectorsFile, toJson(new DenseRetrievalRequest(q, cands, 2)));

        try (var h = CoreHarness.start(tempDir.resolve("e5-disabled-runtime"))) {
            assertFalse(h.findOperation("retrieve.e5").path("available").asBoolean());
            assertTrue(h.findOperation("retrieve.prepared.e5").path("available").asBoolean());

            JsonNode reqNode = readJson(vectorsFile);
            RetrievedResult res = h.invokeResultAs("retrieve.prepared.e5", reqNode, RetrievedResult.class);
            assertEquals(List.of("d3", "d2"), res.hits().stream().map(s -> s.id()).toList());
            assertEquals(1.0, res.hits().get(0).score().value(), 1e-6);

            String rid = h.saveStandaloneRoutine("PreparedE5Offline", DenseRetrievalRequest.class, RetrievedResult.class, """
                    return operations().require("retrieve.prepared.e5",
                            DenseRetrievalRequest.class, RetrievedResult.class).call(input);
                    """);
            h.restart();
            RetrievedResult viaRoutine = h.invokeResultAs(rid, reqNode, RetrievedResult.class);
            assertEquals(res, viaRoutine);
        }
    }

    @Test
    void t404_readinessRetainedNbModelFitAndReuseAcrossSeparateRuntimes() throws Exception {
        Path appData1 = tempDir.resolve("nb-r1");
        Path appData2 = tempDir.resolve("nb-r2");
        Path modelFile = tempDir.resolve("nb-model.json");

        List<LabeledText> examples = List.of(
                new LabeledText("invoice", "invoice total eur payment"),
                new LabeledText("invoice", "factura pagament termini"),
                new LabeledText("invoice", "importe factura vencimiento"),
                new LabeledText("invoice", "payment due invoice"),
                new LabeledText("meeting", "meeting agenda room"),
                new LabeledText("meeting", "reuni\u00f3 sala ordre"),
                new LabeledText("meeting", "reuni\u00f3n equipo agenda"),
                new LabeledText("meeting", "schedule weekly meeting"),
                new LabeledText("incident", "server outage error trace"),
                new LabeledText("incident", "caiguda servidor error"),
                new LabeledText("incident", "incidencia fallo servidor"),
                new LabeledText("incident", "crash alert incident"));

        try (var h1 = CoreHarness.start(appData1)) {
            NbModel model = h1.invokeResultAs("classify.nb.fit",
                    toJson(new FitNbRequest(examples)), NbModel.class);
            assertEquals(3, model.labels().size());
            writeJson(modelFile, toJson(model));
        }

        try (var h2 = CoreHarness.start(appData2)) {
            NbModel loaded = E2ESupport.fromJson(readJson(modelFile), NbModel.class);
            List<String> queries = List.of(
                    "factura pagament",
                    "reuni\u00f3 sala",
                    "servidor error",
                    "completely unseen token xyz",
                    "invoice payment",
                    "meeting agenda");
            for (String q : queries) {
                Classification cFitted = h2.invokeResultAs("classify.nb.fitted",
                        toJson(new ClassifyNbRequest(q, loaded)), Classification.class);
                Classification cRaw = h2.invokeResultAs("classify.examples.nb",
                        obj().put("text", q).set("examples", toJson(examples)), Classification.class);
                assertEquals(cRaw, cFitted, "Mismatch for query: " + q);
            }
            assertEquals(Optional.empty(), h2.invokeResultAs("classify.nb.fitted",
                    toJson(new ClassifyNbRequest("completely unseen token xyz", loaded)),
                    Classification.class).label());

            h2.saveSettings("classify.nb", obj().put("minimumLogLead", 100.0));
            h2.restart();
            assertEquals(Optional.empty(), h2.invokeResultAs("classify.nb.fitted",
                    toJson(new ClassifyNbRequest("factura pagament", loaded)),
                    Classification.class).label());
        }
    }

    @Test
    void t405_readinessUsefulCompositionLosslessObjectIdMappingViaChooseText() throws Exception {
        Path filesDir = tempDir.resolve("workspace-files");
        Files.createDirectories(filesDir);
        Files.writeString(filesDir.resolve("monthly-invoice-2026.txt"), "inv");
        Files.writeString(filesDir.resolve("team-meeting-notes.txt"), "mtg");
        Files.writeString(filesDir.resolve("system-backup-log.txt"), "log");

        Path markerFile = tempDir.resolve("chosen-marker.txt");

        try (var h = CoreHarness.start(tempDir.resolve("core-data"))) {
            String rid = h.saveStandaloneRoutine("ChooseAndMarkFile", TextPair.class, ChoiceResult.class, """
                    Path dir = Path.of(input.left());
                    var map = new LinkedHashMap<String, Path>();
                    var candidates = new ArrayList<TextCandidate>();
                    int idx = 0;
                    try (var stream = Files.list(dir)) {
                        for (Path p : stream.sorted().toList()) {
                            String id = "cand-" + (idx++);
                            map.put(id, p);
                            String name = p.getFileName().toString();
                            String stem = name.replace(".txt", "").replace("-", " ");
                            candidates.add(new TextCandidate(id, stem, List.of(name)));
                        }
                    }
                    ChoiceResult choice = operations().preferred(ChooseText.class)
                            .call(new SelectionRequest(input.right(), candidates));
                    if (choice.selectedId().isPresent()) {
                        Path resolved = map.get(choice.selectedId().get());
                        Files.writeString(Path.of("%s"), resolved.toString());
                    }
                    return choice;
                    """.formatted(markerFile.toString().replace("\\", "\\\\")));
            h.restart();

            // Exact alias match via choose.alias
            ObjectNode inspExact = h.invokeAndExpectSuccess(rid,
                    obj().put("left", filesDir.toString()).put("right", "monthly-invoice-2026.txt"));
            ChoiceResult exactRes = E2ESupport.fromJson(rootCall(inspExact).get("result"), ChoiceResult.class);
            assertTrue(exactRes.selectedId().isPresent());
            assertTrue(Files.exists(markerFile));
            assertTrue(Files.readString(markerFile).endsWith("monthly-invoice-2026.txt"));
            Files.delete(markerFile);

            // Unresolved query leaves marker untouched
            ChoiceResult missRes = h.invokeResultAs(rid,
                    obj().put("left", filesDir.toString()).put("right", "nonexistent"), ChoiceResult.class);
            assertEquals(Optional.empty(), missRes.selectedId());
            assertFalse(Files.exists(markerFile));

            // Configure choose.ranked.lexical and verify nested rank.lexical (non-exact-alias query)
            h.saveSettings("choose.ranked.lexical", E2ESupport.rankedChoiceConfig(0.5, 0.2));
            h.restart();
            h.saveFamilyPreferences(Map.of(FAMILY_CHOOSE_TEXT, "choose.ranked.lexical"));
            ObjectNode inspRanked = h.invokeAndExpectSuccess(rid,
                    obj().put("left", filesDir.toString()).put("right", "team meeting"));
            ChoiceResult rankedRes = E2ESupport.fromJson(rootCall(inspRanked).get("result"), ChoiceResult.class);
            assertTrue(rankedRes.selectedId().isPresent());
            assertTrue(Files.readString(markerFile).endsWith("team-meeting-notes.txt"));
            List<ObjectNode> children = childCalls(inspRanked, rootCall(inspRanked).path("callId").asText());
            assertEquals("choose.ranked.lexical", children.get(0).path("operationId").asText());
            List<ObjectNode> grandChildren = childCalls(inspRanked, children.get(0).path("callId").asText());
            assertEquals(1, grandChildren.size());
            assertEquals("rank.lexical", grandChildren.get(0).path("operationId").asText());
        }
    }

    @Test
    void t406_readinessRoutineAuthoringFailedEditDiagnosticsRestartAndReload() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            String validBodyV1 = """
                    return new ChoiceResult(Optional.of("v1"));
                    """;
            String rid = h.saveFamilyRoutine("AuthoringLifecycle", ChooseText.class, validBodyV1);

            // Before restart: restartRequired=true, not callable yet
            JsonNode row1 = findRoutineRow(h.listRoutines(), rid);
            assertTrue(row1.path("restartRequired").asBoolean());
            assertFalse(row1.path("loaded").asBoolean());
            assertFalse(h.expectInvokeError(rid, obj().put("query", "q").set("candidates", arr())).isBlank());

            // Runtime 2: loaded & callable
            h.restart();
            JsonNode row2 = findRoutineRow(h.listRoutines(), rid);
            assertTrue(row2.path("loaded").asBoolean());
            assertFalse(row2.path("restartRequired").asBoolean());
            assertEquals(Optional.of("v1"), h.invokeResultAs(rid,
                    obj().put("query", "q").set("candidates", arr()), ChoiceResult.class).selectedId());

            // Save invalid Java syntax
            String invalidBody = "return broken syntax !!!;";
            h.saveRoutine(rid, "AuthoringLifecycle", obj().put("family", FAMILY_CHOOSE_TEXT), invalidBody);
            assertTrue(findRoutineRow(h.listRoutines(), rid).path("restartRequired").asBoolean());

            // Runtime 3: loaded=false, diagnostics populated, verbatim invalid body retained, built-ins still healthy
            h.restart();
            ObjectNode get3 = h.getRoutine(rid);
            assertFalse(get3.path("loaded").asBoolean());
            assertTrue(get3.path("diagnostics").size() > 0);
            assertEquals(invalidBody, get3.path("body").asText());
            for (String baseId : DEFAULT_AVAILABLE_25_OPERATIONS) {
                assertTrue(h.findOperation(baseId).path("available").asBoolean());
            }

            // Runtime 4: fix body and reload
            String validBodyV2 = """
                    return new ChoiceResult(Optional.of("v2"));
                    """;
            h.saveRoutine(rid, "AuthoringLifecycle", obj().put("family", FAMILY_CHOOSE_TEXT), validBodyV2);
            h.restart();
            assertTrue(findRoutineRow(h.listRoutines(), rid).path("loaded").asBoolean());
            assertEquals(Optional.of("v2"), h.invokeResultAs(rid,
                    obj().put("query", "q").set("candidates", arr()), ChoiceResult.class).selectedId());
        }
    }

    @Test
    void t407_multilingualSupportTicketTriageEnEsCa() throws Exception {
        seedRankedLexical(tempDir, 0.3, 0.1);
        try (var h = CoreHarness.start(tempDir)) {
            String rid = h.saveStandaloneRoutine("TicketTriage", TextInput.class, ChoiceResult.class, """
                    var nb = operations().require("classify.examples.nb",
                            escoria.callable.learning.ClassifyExamples.class);
                    var ret = operations().require("retrieve.lexical", RetrieveText.class);
                    var jdg = operations().require("judge.text-condition", JudgeRequest.class, Judgment.class);
                    var chs = operations().require("choose.ranked.lexical", ChooseText.class);

                    var examples = List.of(
                            new LabeledText("billing", "invoice payment eur factura pagament"),
                            new LabeledText("infra", "server outage caiguda servidor error"),
                            new LabeledText("schedule", "train horari l'entrega termini"));
                    var cls = nb.call(new ClassifyExamplesRequest(input.text(), examples));
                    String topic = cls.label().orElse("general");

                    var kb = List.of(
                            new TextCandidate("kb-billing", "billing invoice factura pagament eur", List.of()),
                            new TextCandidate("kb-infra", "infra server outage servidor error", List.of()),
                            new TextCandidate("kb-schedule", "schedule train horari entrega termini", List.of()));
                    ret.call(new RetrievalRequest(topic + " " + input.text(), kb, 1));

                    var urgent = jdg.call(new JudgeRequest(input.text(),
                            new TextCriterion(TextCriterionMode.CONTAINS_REGEX, "urgent|cr\u00edtic|l\u00edmit", true)));
                    String queueQuery = urgent.satisfied() ? "p1 critical queue" : topic + " standard queue";
                    var queues = List.of(
                            new TextCandidate("q-p1", "p1 critical escalation queue", List.of()),
                            new TextCandidate("q-billing", "billing standard queue", List.of()),
                            new TextCandidate("q-infra", "infra standard queue", List.of()));
                    return chs.call(new SelectionRequest(queueQuery, queues));
                    """);
            h.restart();

            ObjectNode inspUrgent = h.invokeAndExpectSuccess(rid,
                    obj().put("text", "URGENT: termini l\u00edmit d'entrega i factura caf\u00e8"));
            assertEquals(Optional.of("q-p1"),
                    E2ESupport.fromJson(rootCall(inspUrgent).get("result"), ChoiceResult.class).selectedId());

            ChoiceResult billing = h.invokeResultAs(rid,
                    obj().put("text", "Consulta sobre factura i pagament"), ChoiceResult.class);
            assertEquals(Optional.of("q-billing"), billing.selectedId());
        }
    }

    @Test
    void t408_contractSlaExtractionJudgmentAndExecutiveSummary() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            List<TextPart> parts = List.of(
                    new TextPart("sec1", "\u00a71 Notice: Either party requires 30 days written notice for termination."),
                    new TextPart("sec2", "\u00a72 Penalty \uD83D\uDCCC: Late SLA delivery triggers EUR 250.00 penalty by 2026-12-31."));

            EvidenceResult amounts = h.invokeResultAs("text.extract.regex",
                    toJson(new PatternExtractionRequest(parts, "EUR ([0-9]+\\.[0-9]{2})", 1, 5)),
                    EvidenceResult.class);
            assertEquals("250.00", amounts.spans().get(0).text());

            EvidenceResult lit = h.invokeResultAs("text.extract.literal",
                    toJson(new EvidenceRequest(parts, "termination", 5)), EvidenceResult.class);
            assertEquals(1, lit.spans().size());
            assertEquals(parts.get(0).text().substring(lit.spans().get(0).start(), lit.spans().get(0).end()),
                    lit.spans().get(0).text());

            Judgment notice = h.invokeResultAs("judge.text-condition",
                    toJson(new JudgeRequest(parts.get(0).text(),
                            new TextCriterion(TextCriterionMode.CONTAINS_LITERAL, "30 days", false))),
                    Judgment.class);
            assertTrue(notice.satisfied());

            SummaryResult summary = h.invokeResultAs("text.summarize.extractive",
                    toJson(new escoria.callable.text.SummaryRequest(parts, "penalty", "en", 250)),
                    SummaryResult.class);
            assertTrue(summary.text().length() <= 250);
            assertEquals(1, summary.excerpts().size());
            TextSpan ex = summary.excerpts().get(0);
            assertEquals(parts.get(1).text().substring(ex.start(), ex.end()), ex.text());

            ReformulationResult bullets = h.invokeResultAs("text.reformulate.lines",
                    obj().put("text", summary.text()).put("form", "BULLETS"), ReformulationResult.class);
            assertTrue(bullets.text().startsWith("- "));
        }
    }

    @Test
    void t409_candidateToSlotWeightedMatchingPlusFeasibleAllocation() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            List<String> applicants = List.of("app1", "app2", "app3", "app4", "app5");
            Map<String, String> appSkills = Map.of(
                    "app1", "java backend sql",
                    "app2", "java frontend css",
                    "app3", "python data ml",
                    "app4", "rust systems linux",
                    "app5", "sql reporting");
            List<String> slots = List.of("slotA", "slotB", "slotC", "slotD");
            Map<String, String> slotSkills = Map.of(
                    "slotA", "java backend",
                    "slotB", "python data",
                    "slotC", "rust linux",
                    "slotD", "frontend css");

            List<PairEvidence> edges = new ArrayList<>();
            for (String a : applicants) {
                for (String s : slots) {
                    Score sc = h.invokeResultAs("compare.tokens",
                            obj().put("left", appSkills.get(a)).put("right", slotSkills.get(s)), Score.class);
                    if (sc.value() >= 0.25) {
                        edges.add(new PairEvidence(a, s, Math.toIntExact(Math.round(sc.value() * 1000.0))));
                    }
                }
            }

            WeightedMatch wm = h.invokeResultAs("match.weighted",
                    toJson(new WeightedMatchRequest(applicants, slots, edges)), WeightedMatch.class);
            assertEquals(4, wm.matches().pairs().size());
            assertEquals(List.of("app5"), wm.matches().unmatchedLeft());

            AllocationRequest allocReq = new AllocationRequest(
                    wm.matches().pairs().stream()
                            .map(p -> new AllocationItem(p.leftId(), 3L, List.of("team-1", "team-2"))).toList(),
                    List.of(new AllocationDestination("team-1", 6L), new AllocationDestination("team-2", 6L)),
                    500L, 2000L);
            AllocationResult alloc = h.invokeResultAs("allocate.feasible.search",
                    toJson(allocReq), AllocationResult.class);
            assertFeasibleAllocationWitness(allocReq, alloc);
        }
    }

    @Test
    void t410_fileSizeBaselineMonitoringIncrementalMeanVsMedian() throws Exception {
        Path stateFile = tempDir.resolve("size-mean.json");
        try (var h = CoreHarness.start(tempDir)) {
            MeanState s1 = h.invokeResultAs("estimate.mean.update",
                    toJson(new UpdateMeanRequest(new MeanState(0L, BigDecimal.ZERO),
                            List.of(BigDecimal.valueOf(1024), BigDecimal.valueOf(2048), BigDecimal.valueOf(4096)))),
                    MeanState.class);
            writeJson(stateFile, toJson(s1));
            h.restart();

            MeanState loaded = E2ESupport.fromJson(readJson(stateFile), MeanState.class);
            MeanState s2 = h.invokeResultAs("estimate.mean.update",
                    toJson(new UpdateMeanRequest(loaded,
                            List.of(BigDecimal.valueOf(8192), BigDecimal.valueOf(512)))),
                    MeanState.class);
            Estimate meanEst = h.invokeResultAs("estimate.mean.prepared", toJson(s2), Estimate.class);
            Estimate medEst = h.invokeResultAs("estimate.median",
                    obj().set("values", arr().add("1024").add("2048").add("4096").add("8192").add("512")),
                    Estimate.class);
            assertEquals(5L, meanEst.count());
            assertEquals(0, new BigDecimal("3174.4").compareTo(meanEst.value().orElseThrow()));
            assertEquals(0, new BigDecimal("2048").compareTo(medEst.value().orElseThrow()));
        }
    }

    @Test
    void t411_twoStageRecordReconciliationExactKeysAndFuzzyWeighted() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            List<KeyedItem> left = List.of(
                    new KeyedItem("l-exact", "SKU-100"),
                    new KeyedItem("l-dup1", "SKU-DUP"),
                    new KeyedItem("l-dup2", "SKU-DUP"),
                    new KeyedItem("l-fuzzy", "Caf\u00e9 Latte 250g"),
                    new KeyedItem("l-orphan", "ZZZ-999"));
            List<KeyedItem> right = List.of(
                    new KeyedItem("r-exact", "SKU-100"),
                    new KeyedItem("r-dup", "SKU-DUP"),
                    new KeyedItem("r-fuzzy", "cafe\u0301 latte 250g"));

            Correspondences exact = h.invokeResultAs("match.keys",
                    toJson(new MatchKeysRequest(left, right)), Correspondences.class);
            assertEquals(1, exact.pairs().size());
            assertEquals("l-exact", exact.pairs().get(0).leftId());
            assertTrue(exact.unmatchedLeft().containsAll(List.of("l-dup1", "l-dup2", "l-fuzzy", "l-orphan")));
            assertTrue(exact.unmatchedRight().containsAll(List.of("r-dup", "r-fuzzy")));

            Map<String, String> lKeys = new LinkedHashMap<>();
            left.forEach(i -> lKeys.put(i.id(), i.key()));
            Map<String, String> rKeys = new LinkedHashMap<>();
            right.forEach(i -> rKeys.put(i.id(), i.key()));

            List<PairEvidence> edges = new ArrayList<>();
            for (String lid : exact.unmatchedLeft()) {
                for (String rid : exact.unmatchedRight()) {
                    Score edit = h.invokeResultAs("compare.edit",
                            obj().put("left", lKeys.get(lid)).put("right", rKeys.get(rid)), Score.class);
                    Score tok = h.invokeResultAs("compare.tokens",
                            obj().put("left", lKeys.get(lid)).put("right", rKeys.get(rid)), Score.class);
                    double avg = 0.5 * (edit.value() + tok.value());
                    if (avg >= 0.7) {
                        edges.add(new PairEvidence(lid, rid, Math.toIntExact(Math.round(avg * 1000.0))));
                    }
                }
            }
            WeightedMatch residual = h.invokeResultAs("match.weighted",
                    toJson(new WeightedMatchRequest(exact.unmatchedLeft(), exact.unmatchedRight(), edges)),
                    WeightedMatch.class);
            assertEquals(1, residual.matches().pairs().size());
            assertEquals("l-fuzzy", residual.matches().pairs().get(0).leftId());
            assertEquals("r-fuzzy", residual.matches().pairs().get(0).rightId());
        }
    }

    @Test
    void t412_extractiveMultilingualSummaryWithStopwordsAndDeduplication() throws Exception {
        Path enStop = tempDir.resolve("en.txt");
        Path caStop = tempDir.resolve("ca.txt");
        Files.writeString(enStop, "the\nis\nand\n");
        Files.writeString(caStop, "el\nla\nde\ni\n");
        seedStopwords(tempDir, Map.of("en", enStop, "ca", caStop));

        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode caIn = obj().put("focus", "de la c\u00f2pia").put("languageTag", "ca").put("maxChars", 120);
            caIn.set("sources", arr()
                    .add(textPart("c1", "El sistema de c\u00f2pia funciona. El sistema de c\u00f2pia funciona!"))
                    .add(textPart("c2", "La xifra final \u00e9s 42.")));
            SummaryResult res = h.invokeResultAs("text.summarize.extractive", caIn, SummaryResult.class);
            assertEquals("El sistema de c\u00f2pia funciona.", res.text());
            assertEquals(1, res.excerpts().size());
        }
    }

    @Test
    void t413_readinessDetachedClientReconnectAndConcurrentExecutions() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            String slowRoutine = h.saveStandaloneRoutine("SlowBatchAndJudge", AllocationRequest.class, AllocationResult.class, """
                    var jdg = operations().require("judge.text-condition", JudgeRequest.class, Judgment.class);
                    jdg.call(new JudgeRequest("batch-ok", new TextCriterion(TextCriterionMode.CONTAINS_LITERAL, "ok", false)));
                    var alloc = operations().require("allocate.feasible.search", AllocationRequest.class, AllocationResult.class);
                    return alloc.call(input);
                    """);
            h.restart();

            List<String> destIds = new ArrayList<>();
            List<AllocationDestination> dests = new ArrayList<>();
            for (int d = 0; d < 17; d++) {
                destIds.add("d" + d);
                dests.add(new AllocationDestination("d" + d, 5L));
            }
            List<AllocationItem> items = new ArrayList<>();
            for (int i = 0; i < 18; i++) {
                items.add(new AllocationItem("i" + i, 3L, destIds));
            }
            AllocationRequest slowReq = new AllocationRequest(items, dests, 10_000_000L, 400L);

            // Client 1 starts slow Routine and disconnects immediately
            String slowExecId;
            try (IpcClient client1 = h.connectAdditionalClient()) {
                ObjectNode invokeParams = obj().put("operationId", slowRoutine);
                invokeParams.set("arguments", obj().set("input", toJson(slowReq)));
                slowExecId = client1.request("operation.invoke", invokeParams).path("executionId").asText();
            }

            // Client 2 runs independent concurrent work and inspects both
            try (IpcClient client2 = h.connectAdditionalClient()) {
                ObjectNode fastParams = obj().put("operationId", "compare.tokens");
                fastParams.set("arguments", obj().set("input", obj().put("left", "a b").put("right", "b c")));
                String fastExecId = client2.request("operation.invoke", fastParams).path("executionId").asText();
                assertNotEquals(slowExecId, fastExecId);

                ObjectNode fastInsp = h.awaitExecution(client2, fastExecId, E2ESupport.DEFAULT_EXECUTION_TIMEOUT);
                assertEquals("returned", fastInsp.path("execution").path("state").asText());
                assertEquals(1.0 / 3.0, rootCall(fastInsp).path("result").path("value").asDouble(), 1e-12);

                ObjectNode slowInsp = h.awaitExecution(client2, slowExecId, E2ESupport.DEFAULT_EXECUTION_TIMEOUT);
                assertEquals("returned", slowInsp.path("execution").path("state").asText());
                AllocationResult slowRes = E2ESupport.fromJson(rootCall(slowInsp).get("result"), AllocationResult.class);
                assertEquals(AllocationStatus.TIME_LIMIT, slowRes.status());
            }
        }
    }

    @Test
    void t414_strictDirectInputAndSettingsFaultResilienceWorkflow() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            // Bad DirectInput payloads fail before creating an execution
            assertFalse(h.expectInvokeError("estimate.mean", obj().set("values", arr().add(10))).isBlank());
            assertFalse(h.expectInvokeError("text.reformulate.lines", obj().put("text", "a").put("form", "BAD")).isBlank());
            assertFalse(h.expectInvokeError("rank.lexical", obj().put("query", "q").set("candidates", arr().addNull())).isBlank());
            assertEquals(0, h.listExecutions().path("executions").size());

            // Corrupt/out-of-range settings saved and restarted
            h.saveSettings("choose.ranked.lexical", E2ESupport.rankedChoiceConfig(2.0, 0.2));
            h.saveSettings("classify.nb", obj().put("minimumLogLead", -1.0));
            h.restart();

            assertTrue(h.getSettings("choose.ranked.lexical").path("problems").size() > 0);
            assertTrue(h.getSettings("classify.nb").path("problems").size() > 0);
            assertFalse(h.findOperation("choose.ranked.lexical").path("available").asBoolean());

            // Unrelated baseline Ops stay healthy
            assertTrue(h.findOperation("compare.exact").path("available").asBoolean());
            Score exact = h.invokeResultAs("compare.exact",
                    obj().put("left", "ok").put("right", "ok"), Score.class);
            assertEquals(1.0, exact.value(), 1e-12);
        }
    }

    @Test
    void t415_incrementalNbModelAndMinimumLogLeadCalibrationWorkflow() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            NbModel model = h.invokeResultAs("classify.nb.fit", toJson(new FitNbRequest(List.of(
                    new LabeledText("a", "shared"),
                    new LabeledText("a", "shared"),
                    new LabeledText("a", "shared"),
                    new LabeledText("b", "shared")))), NbModel.class);

            // With default minimumLogLead = 0.0, lead = ln(3) ~ 1.0986 resolves "a"
            Classification c0 = h.invokeResultAs("classify.nb.fitted",
                    toJson(new ClassifyNbRequest("shared", model)), Classification.class);
            assertEquals(Optional.of("a"), c0.label());

            // Raise minimumLogLead to 1.5 and restart -> same model abstains
            h.saveSettings("classify.nb", obj().put("minimumLogLead", 1.5));
            h.restart();
            Classification c1 = h.invokeResultAs("classify.nb.fitted",
                    toJson(new ClassifyNbRequest("shared", model)), Classification.class);
            assertEquals(Optional.empty(), c1.label());
        }
    }

    @Test
    void t416_unicodeTortureWorkflowAcrossLexicalAndTextOps() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            String nfc = "Caf\u00e9 \uD83D\uDE00 Stra\u00dfe \u0130";
            String nfd = "Cafe\u0301 \uD83D\uDE00 Stra\u00dfe i\u0307";

            assertEquals(1.0, h.invokeResultAs("compare.edit",
                    obj().put("left", nfc).put("right", nfd), Score.class).value(), 1e-12);
            assertEquals(1.0, h.invokeResultAs("compare.tokens",
                    obj().put("left", nfc).put("right", nfd), Score.class).value(), 1e-12);

            SparseText s1 = h.invokeResultAs("represent.lexical", obj().put("text", nfc), SparseText.class);
            SparseText s2 = h.invokeResultAs("represent.lexical", obj().put("text", nfd), SparseText.class);
            assertEquals(s1, s2);

            String doc = "L\u00ednia\uD83D\uDE00 1. Caf\u00e9 \uD83D\uDE00 aqu\u00ed!";
            EvidenceResult reg = h.invokeResultAs("text.extract.regex",
                    toJson(new PatternExtractionRequest(List.of(new TextPart("u1", doc)), "\uD83D\uDE00", 0, 5)),
                    EvidenceResult.class);
            assertEquals(2, reg.spans().size());
            for (TextSpan sp : reg.spans()) {
                assertEquals(doc.substring(sp.start(), sp.end()), sp.text());
            }

            EvidenceResult lit = h.invokeResultAs("text.extract.literal",
                    toJson(new EvidenceRequest(List.of(new TextPart("u1", doc)), "CAF\u00c9", 5)),
                    EvidenceResult.class);
            assertEquals(1, lit.spans().size());

            SummaryResult sum = h.invokeResultAs("text.summarize.extractive",
                    toJson(new escoria.callable.text.SummaryRequest(
                            List.of(new TextPart("u1", doc)), "caf\u00e9", "ca", 100)),
                    SummaryResult.class);
            assertEquals(1, sum.excerpts().size());

            ReformulationResult fmt = h.invokeResultAs("text.reformulate.lines",
                    obj().put("text", "  A\uD83D\uDE00B \r\n\r\n Caf\u00e8  ").put("form", "BULLETS"),
                    ReformulationResult.class);
            assertEquals("- A\uD83D\uDE00B\n- Caf\u00e8", fmt.text());

            Classification cls = h.invokeResultAs("classify.examples.nearest",
                    obj().put("text", "cafe\u0301").set("examples", arr().add(labeledText("cat", "CAF\u00c9"))),
                    Classification.class);
            assertEquals(Optional.of("cat"), cls.label());

            NbModel nbModel = h.invokeResultAs("classify.nb.fit",
                    obj().set("examples", arr().add(labeledText("cat", nfd))), NbModel.class);
            assertTrue(nbModel.labels().get(0).termCounts().containsKey("caf\u00e9"));
        }
    }

    @Test
    void t417_batchPartitioningAndAllocationUnderTightSearchBudgets() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            String rid = h.saveStandaloneRoutine("BudgetedAllocator", AllocationRequest.class, ReformulationResult.class, """
                    var alloc = operations().require("allocate.feasible.search", AllocationRequest.class, AllocationResult.class);
                    var fmt = operations().require("text.reformulate.lines", LineFormatRequest.class, ReformulationResult.class);

                    AllocationResult tight = alloc.call(input);
                    if (tight.status() == AllocationStatus.FEASIBLE) {
                        return fmt.call(new LineFormatRequest("DIRECT_FEASIBLE", LineForm.PARAGRAPH));
                    }
                    if (tight.status() != AllocationStatus.NODE_LIMIT) {
                        return fmt.call(new LineFormatRequest("ABORT:" + tight.status(), LineForm.PARAGRAPH));
                    }
                    AllocationResult retried = alloc.call(new AllocationRequest(
                            input.items(), input.destinations(), 1000L, 5000L));
                    if (retried.status() != AllocationStatus.FEASIBLE) {
                        return fmt.call(new LineFormatRequest("RETRY_FAILED:" + retried.status(), LineForm.PARAGRAPH));
                    }
                    var lines = retried.placements().stream()
                            .map(p -> p.itemId() + "->" + p.destinationId())
                            .collect(Collectors.joining("\\n"));
                    return fmt.call(new LineFormatRequest(lines, LineForm.BULLETS));
                    """);
            h.restart();

            AllocationRequest req = new AllocationRequest(
                    List.of(
                            new AllocationItem("a", 4L, List.of("X", "Y")),
                            new AllocationItem("b", 3L, List.of("X", "Y")),
                            new AllocationItem("c", 2L, List.of("X", "Y"))),
                    List.of(
                            new AllocationDestination("X", 5L),
                            new AllocationDestination("Y", 4L)),
                    1L, 5000L);
            ReformulationResult res = h.invokeResultAs(rid, toJson(req), ReformulationResult.class);
            assertTrue(res.text().contains("- a->"));
            assertTrue(res.text().contains("- b->"));
            assertTrue(res.text().contains("- c->"));
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalE5Assets")
    void t418_liveE5SemanticRetrievalPreparedReuseAndRankedChoice() throws Exception {
        Path appData1 = tempDir.resolve("e5-r1");
        Path appData2 = tempDir.resolve("e5-r2");
        Path savedFile = tempDir.resolve("e5-prepared.json");

        seedLocalE5Enabled(appData1);
        seedRankedE5(appData1, 0.5, 0.02);

        List<TextCandidate> cands = List.of(
                new TextCandidate("p1", "fecha l\u00edmite de entrega", List.of()),
                new TextCandidate("p2", "delivery deadline tomorrow", List.of()),
                new TextCandidate("p3", "configuraci\u00f3n del navegador", List.of()));

        RankedResult ranked1;
        try (var h1 = CoreHarness.start(appData1)) {
            ranked1 = h1.invokeResultAs("rank.e5",
                    toJson(new SelectionRequest("termini de lliurament", cands)), RankedResult.class);
            assertEquals(3, ranked1.items().size());

            ObjectNode chooseInsp = h1.invokeAndExpectSuccess("choose.ranked.e5",
                    toJson(new SelectionRequest("termini de lliurament",
                            List.of(cands.get(0), cands.get(2)))));
            ChoiceResult chosen = E2ESupport.fromJson(rootCall(chooseInsp).get("result"), ChoiceResult.class);
            assertEquals(Optional.of("p1"), chosen.selectedId());
            assertEquals("rank.e5",
                    childCalls(chooseInsp, rootCall(chooseInsp).path("callId").asText())
                            .get(0).path("operationId").asText());

            DenseText qVec = h1.invokeResultAs("represent.e5",
                    obj().put("text", "termini de lliurament").put("role", "QUERY"), DenseText.class);
            List<PreparedCandidate<DenseText>> pCands = new ArrayList<>();
            for (TextCandidate c : cands) {
                DenseText pVec = h1.invokeResultAs("represent.e5",
                        obj().put("text", c.text()).put("role", "PASSAGE"), DenseText.class);
                pCands.add(new PreparedCandidate<>(c.id(), pVec));
            }
            writeJson(savedFile, toJson(new DenseRetrievalRequest(qVec, pCands, 3)));
        }

        // Runtime 2 with E5 disabled reuses saved DenseText vectors offline
        try (var h2 = CoreHarness.start(appData2)) {
            assertFalse(h2.findOperation("rank.e5").path("available").asBoolean());
            assertTrue(h2.findOperation("retrieve.prepared.e5").path("available").asBoolean());
            RetrievedResult offline = h2.invokeResultAs("retrieve.prepared.e5",
                    readJson(savedFile), RetrievedResult.class);
            assertEquals(ranked1.items().get(0).id(), offline.hits().get(0).id());
            for (int i = 0; i < ranked1.items().size(); i++) {
                assertEquals(ranked1.items().get(i).score().value(), offline.hits().get(i).score().value(), 1e-5);
            }
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalQwenAssets")
    void t419_liveQwenGroundedExtractionSupportJudgmentAndBoundedRewrite() throws Exception {
        seedLocalQwenEnabled(tempDir);
        try (var h = CoreHarness.start(tempDir)) {
            String src = "Delivery was postponed to Tuesday. Invoice #99 is paid.";
            EvidenceResult ev = h.invokeResultAs("text.extract.qwen",
                    toJson(new EvidenceRequest(List.of(new TextPart("s1", src)), "new delivery day", 2)),
                    EvidenceResult.class);
            for (TextSpan sp : ev.spans()) {
                assertEquals(src.substring(sp.start(), sp.end()), sp.text());
            }

            EvidenceVerdict verdict = h.invokeResultAs("judge.support.qwen",
                    obj().put("evidence", src).put("claim", "Delivery was moved to Tuesday."),
                    EvidenceVerdict.class);
            assertNotNull(verdict);

            SummaryResult summary = h.invokeResultAs("text.summarize.qwen",
                    toJson(new escoria.callable.text.SummaryRequest(
                            List.of(new TextPart("s1", src)), "delivery", "en", 100)),
                    SummaryResult.class);
            assertTrue(summary.text().length() <= 100);
            assertTrue(summary.excerpts().isEmpty());

            ReformulationResult rewrite = h.invokeResultAs("text.reformulate.qwen",
                    obj().put("text", src).put("purpose", "polite short note")
                            .put("languageTag", "en").put("maxChars", 120),
                    ReformulationResult.class);
            assertTrue(rewrite.text().length() <= 120);
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalE5AndQwenAssets")
    void t420_hybridE5QwenDeterministicVerificationRoutine() throws Exception {
        seedLocalE5Enabled(tempDir);
        seedLocalQwenEnabled(tempDir);
        try (var h = CoreHarness.start(tempDir)) {
            String rid = h.saveStandaloneRoutine("HybridPipeline", TextInput.class, ChoiceResult.class, """
                    var ret = operations().require("retrieve.e5", RetrieveText.class);
                    var ext = operations().require("text.extract.qwen", ExtractEvidence.class);
                    var jdg = operations().require("judge.text-condition", JudgeRequest.class, Judgment.class);
                    var chs = operations().require("choose.criterion.qwen",
                            escoria.callable.semantic.CriterionChoiceRequest.class, ChoiceResult.class);

                    var docs = List.of(
                            new TextCandidate("doc-train", "The 08:00 express train departs from Platform 2.", List.of()),
                            new TextCandidate("doc-cafe", "Coffee shop opens at 11:00.", List.of()));
                    RetrievedResult hits = ret.call(new RetrievalRequest(input.text(), docs, 2));
                    var parts = new ArrayList<TextPart>();
                    for (var hit : hits.hits()) {
                        String text = docs.stream().filter(d -> d.id().equals(hit.id())).findFirst().orElseThrow().text();
                        parts.add(new TextPart(hit.id(), text));
                    }
                    EvidenceResult ev = ext.call(new EvidenceRequest(parts, "departure time", 2));
                    var cands = new ArrayList<TextCandidate>();
                    for (int i = 0; i < ev.spans().size(); i++) {
                        TextSpan sp = ev.spans().get(i);
                        Judgment hasTime = jdg.call(new JudgeRequest(sp.text(),
                                new TextCriterion(TextCriterionMode.CONTAINS_REGEX, "[0-9]{2}:[0-9]{2}", false)));
                        if (hasTime.satisfied()) {
                            cands.add(new TextCandidate(sp.sourceId() + "#" + i, sp.text(), List.of()));
                        }
                    }
                    return chs.call(new escoria.callable.semantic.CriterionChoiceRequest(
                            "Which option is before 09:00?", cands));
                    """);
            h.restart();

            ObjectNode insp = h.invokeAndExpectSuccess(rid, obj().put("text", "early morning train"));
            ChoiceResult res = E2ESupport.fromJson(rootCall(insp).get("result"), ChoiceResult.class);
            assertNotNull(res);
            List<ObjectNode> children = childCalls(insp, rootCall(insp).path("callId").asText());
            assertTrue(children.stream().anyMatch(c -> "retrieve.e5".equals(c.path("operationId").asText())));
            assertTrue(children.stream().anyMatch(c -> "text.extract.qwen".equals(c.path("operationId").asText())));
            assertTrue(children.stream().anyMatch(c -> "choose.criterion.qwen".equals(c.path("operationId").asText())));
        }
    }

    private static JsonNode findRoutineRow(ObjectNode listResult, String routineId) {
        for (JsonNode row : listResult.path("routines")) {
            if (routineId.equals(row.path("routineId").asText())) {
                return row;
            }
        }
        throw new AssertionError("Routine not found: " + routineId + " in " + listResult);
    }
}
