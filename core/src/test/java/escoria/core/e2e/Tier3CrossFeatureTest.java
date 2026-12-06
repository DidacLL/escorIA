package escoria.core.e2e;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.callable.learning.AllocationDestination;
import escoria.callable.learning.AllocationItem;
import escoria.callable.learning.AllocationRequest;
import escoria.callable.learning.AllocationResult;
import escoria.callable.learning.AllocationStatus;
import escoria.callable.learning.Classification;
import escoria.callable.learning.ClassifyExamples;
import escoria.callable.learning.ClassifyExamplesRequest;
import escoria.callable.learning.ClassifyNbRequest;
import escoria.callable.learning.Correspondences;
import escoria.callable.learning.Estimate;
import escoria.callable.learning.FitNbRequest;
import escoria.callable.learning.KeyedItem;
import escoria.callable.learning.LabeledText;
import escoria.callable.learning.MatchKeysRequest;
import escoria.callable.learning.MeanState;
import escoria.callable.learning.NbModel;
import escoria.callable.learning.Observations;
import escoria.callable.learning.PairEvidence;
import escoria.callable.learning.UpdateMeanRequest;
import escoria.callable.learning.WeightedMatch;
import escoria.callable.learning.WeightedMatchRequest;
import escoria.callable.semantic.ChoiceResult;
import escoria.callable.semantic.ChooseText;
import escoria.callable.semantic.CriterionChoiceRequest;
import escoria.callable.semantic.DenseRetrievalRequest;
import escoria.callable.semantic.DenseText;
import escoria.callable.semantic.E5Role;
import escoria.callable.semantic.EncodeTextRequest;
import escoria.callable.semantic.EvidenceClaim;
import escoria.callable.semantic.EvidenceVerdict;
import escoria.callable.semantic.JudgeRequest;
import escoria.callable.semantic.Judgment;
import escoria.callable.semantic.PreparedCandidate;
import escoria.callable.semantic.RankText;
import escoria.callable.semantic.RankedResult;
import escoria.callable.semantic.RetrievalRequest;
import escoria.callable.semantic.RetrieveText;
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
import escoria.callable.text.ExtractEvidence;
import escoria.callable.text.LineForm;
import escoria.callable.text.LineFormatRequest;
import escoria.callable.text.PatternExtractionRequest;
import escoria.callable.text.ReformulateText;
import escoria.callable.text.ReformulationRequest;
import escoria.callable.text.ReformulationResult;
import escoria.callable.text.SummarizeText;
import escoria.callable.text.SummaryRequest;
import escoria.callable.text.SummaryResult;
import escoria.callable.text.TextPart;
import escoria.callable.text.TextSpan;
import escoria.core.e2e.E2ESupport.CoreHarness;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static escoria.core.e2e.E2ESupport.DEFAULT_AVAILABLE_25_OPERATIONS;
import static escoria.core.e2e.E2ESupport.FAMILY_CHOOSE_TEXT;
import static escoria.core.e2e.E2ESupport.FAMILY_CLASSIFY_EXAMPLES;
import static escoria.core.e2e.E2ESupport.FAMILY_EXTRACT_EVIDENCE;
import static escoria.core.e2e.E2ESupport.FAMILY_RANK_TEXT;
import static escoria.core.e2e.E2ESupport.FAMILY_REFORMULATE_TEXT;
import static escoria.core.e2e.E2ESupport.FAMILY_RETRIEVE_TEXT;
import static escoria.core.e2e.E2ESupport.FAMILY_SUMMARIZE_TEXT;
import static escoria.core.e2e.E2ESupport.arr;
import static escoria.core.e2e.E2ESupport.assertFeasibleAllocationWitness;
import static escoria.core.e2e.E2ESupport.candidate;
import static escoria.core.e2e.E2ESupport.childCalls;
import static escoria.core.e2e.E2ESupport.dot;
import static escoria.core.e2e.E2ESupport.e5Config;
import static escoria.core.e2e.E2ESupport.labeledText;
import static escoria.core.e2e.E2ESupport.newDirectRuntime;
import static escoria.core.e2e.E2ESupport.obj;
import static escoria.core.e2e.E2ESupport.qwenConfig;
import static escoria.core.e2e.E2ESupport.rootCall;
import static escoria.core.e2e.E2ESupport.seedLocalE5Enabled;
import static escoria.core.e2e.E2ESupport.seedLocalQwenEnabled;
import static escoria.core.e2e.E2ESupport.seedNb;
import static escoria.core.e2e.E2ESupport.seedRankedE5;
import static escoria.core.e2e.E2ESupport.seedRankedLexical;
import static escoria.core.e2e.E2ESupport.syntheticDenseText;
import static escoria.core.e2e.E2ESupport.textPart;
import static escoria.core.e2e.E2ESupport.toJson;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tier 3: Cross-feature pairwise interactions, all 7 family substitutions,
 * observed ExecutionTrace trees, and RoutineStore compositions (40 cases).
 */
class Tier3CrossFeatureTest {

    @TempDir
    Path tempDir;

    @Test
    void t301_familySubstitutionRankText() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("query", "alpha");
            input.set("candidates", arr().add(candidate("a", "beta")).add(candidate("b", "alpha")));
            assertEquals("rank.lexical",
                    rootCall(h.invokeFamilyAndExpectSuccess(FAMILY_RANK_TEXT, null, input)).path("operationId").asText());

            String customId = h.saveFamilyRoutine("ReverseRanker", RankText.class, """
                    var base = operations().require("rank.lexical", RankText.class).call(input);
                    var rev = new ArrayList<>(base.items());
                    Collections.reverse(rev);
                    return new RankedResult(rev);
                    """);
            h.restart();

            assertFalse(h.expectFamilyInvokeError(FAMILY_RANK_TEXT, null, input).isBlank());

            h.saveFamilyPreferences(Map.of(FAMILY_RANK_TEXT, customId));
            ObjectNode prefInsp = h.invokeFamilyAndExpectSuccess(FAMILY_RANK_TEXT, null, input);
            assertEquals(customId, rootCall(prefInsp).path("operationId").asText());
            RankedResult prefRes = E2ESupport.fromJson(rootCall(prefInsp).get("result"), RankedResult.class);
            assertEquals(List.of("a", "b"), prefRes.items().stream().map(s -> s.id()).toList());

            ObjectNode ovrInsp = h.invokeFamilyAndExpectSuccess(FAMILY_RANK_TEXT, "rank.lexical", input);
            assertEquals("rank.lexical", rootCall(ovrInsp).path("operationId").asText());
            RankedResult ovrRes = E2ESupport.fromJson(rootCall(ovrInsp).get("result"), RankedResult.class);
            assertEquals(List.of("b", "a"), ovrRes.items().stream().map(s -> s.id()).toList());
        }
    }

    @Test
    void t302_familySubstitutionRetrieveText() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            String customId = h.saveFamilyRoutine("TopOneRetriever", RetrieveText.class, """
                    var base = operations().require("retrieve.lexical", RetrieveText.class).call(input);
                    if (base.hits().isEmpty()) return base;
                    return new RetrievedResult(List.of(base.hits().getFirst()));
                    """);
            h.restart();

            ObjectNode input = obj().put("query", "alpha").put("limit", 2);
            input.set("collection", arr().add(candidate("a", "alpha")).add(candidate("b", "alpha beta")));
            assertFalse(h.expectFamilyInvokeError(FAMILY_RETRIEVE_TEXT, null, input).isBlank());

            h.saveFamilyPreferences(Map.of(FAMILY_RETRIEVE_TEXT, customId));
            ObjectNode prefInsp = h.invokeFamilyAndExpectSuccess(FAMILY_RETRIEVE_TEXT, null, input);
            assertEquals(customId, rootCall(prefInsp).path("operationId").asText());
            assertEquals(1, E2ESupport.fromJson(rootCall(prefInsp).get("result"), RetrievedResult.class).hits().size());

            ObjectNode ovrInsp = h.invokeFamilyAndExpectSuccess(FAMILY_RETRIEVE_TEXT, "retrieve.lexical", input);
            assertEquals("retrieve.lexical", rootCall(ovrInsp).path("operationId").asText());
            assertEquals(2, E2ESupport.fromJson(rootCall(ovrInsp).get("result"), RetrievedResult.class).hits().size());
        }
    }

    @Test
    void t303_familySubstitutionChooseText() throws Exception {
        seedRankedLexical(tempDir, 0.5, 0.2);
        try (var h = CoreHarness.start(tempDir)) {
            String customId = h.saveFamilyRoutine("FirstCandidateChooser", ChooseText.class, """
                    if (input.candidates().isEmpty()) return new ChoiceResult(Optional.empty());
                    return new ChoiceResult(Optional.of(input.candidates().getFirst().id()));
                    """);
            h.restart();

            ObjectNode input = obj().put("query", "firefox browser");
            input.set("candidates", arr()
                    .add(candidate("c1", "Notes"))
                    .add(candidate("c2", "Firefox web browser")));

            assertFalse(h.expectFamilyInvokeError(FAMILY_CHOOSE_TEXT, null, input).isBlank());

            h.saveFamilyPreferences(Map.of(FAMILY_CHOOSE_TEXT, "choose.alias"));
            assertEquals(Optional.empty(), E2ESupport.fromJson(
                    h.invokeFamilyResult(FAMILY_CHOOSE_TEXT, null, input), ChoiceResult.class).selectedId());

            h.saveFamilyPreferences(Map.of(FAMILY_CHOOSE_TEXT, "choose.ranked.lexical"));
            assertEquals(Optional.of("c2"), E2ESupport.fromJson(
                    h.invokeFamilyResult(FAMILY_CHOOSE_TEXT, null, input), ChoiceResult.class).selectedId());

            h.saveFamilyPreferences(Map.of(FAMILY_CHOOSE_TEXT, customId));
            assertEquals(Optional.of("c1"), E2ESupport.fromJson(
                    h.invokeFamilyResult(FAMILY_CHOOSE_TEXT, null, input), ChoiceResult.class).selectedId());

            assertEquals(Optional.of("c2"), E2ESupport.fromJson(
                    h.invokeFamilyResult(FAMILY_CHOOSE_TEXT, "choose.ranked.lexical", input), ChoiceResult.class)
                    .selectedId());
        }
    }

    @Test
    void t304_familySubstitutionExtractEvidence() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            String customId = h.saveFamilyRoutine("RegexBackedExtractor", ExtractEvidence.class, """
                    var regex = operations().require("text.extract.regex",
                            PatternExtractionRequest.class, EvidenceResult.class);
                    return regex.call(new PatternExtractionRequest(
                            input.sources(), java.util.regex.Pattern.quote(input.criterion()), 0, input.maxMatches()));
                    """);
            h.restart();

            ObjectNode input = obj().put("criterion", "EUR 50").put("maxMatches", 2);
            input.set("sources", arr().add(textPart("p1", "Cost: EUR 50.")));
            assertFalse(h.expectFamilyInvokeError(FAMILY_EXTRACT_EVIDENCE, null, input).isBlank());

            h.saveFamilyPreferences(Map.of(FAMILY_EXTRACT_EVIDENCE, customId));
            ObjectNode prefInsp = h.invokeFamilyAndExpectSuccess(FAMILY_EXTRACT_EVIDENCE, null, input);
            assertEquals(customId, rootCall(prefInsp).path("operationId").asText());

            ObjectNode ovrInsp = h.invokeFamilyAndExpectSuccess(FAMILY_EXTRACT_EVIDENCE, "text.extract.literal", input);
            assertEquals("text.extract.literal", rootCall(ovrInsp).path("operationId").asText());
        }
    }

    @Test
    void t305_familySubstitutionSummarizeText() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            String customId = h.saveFamilyRoutine("CustomSummarizer", SummarizeText.class, """
                    var base = operations().require("text.summarize.extractive", SummarizeText.class).call(input);
                    return new SummaryResult(base.text(), base.excerpts());
                    """);
            h.restart();

            ObjectNode input = obj().put("focus", "Cost").put("languageTag", "en").put("maxChars", 80);
            input.set("sources", arr().add(textPart("n1", "Due: 2026. Cost: EUR 50.")));
            assertFalse(h.expectFamilyInvokeError(FAMILY_SUMMARIZE_TEXT, null, input).isBlank());

            h.saveFamilyPreferences(Map.of(FAMILY_SUMMARIZE_TEXT, customId));
            assertEquals(customId,
                    rootCall(h.invokeFamilyAndExpectSuccess(FAMILY_SUMMARIZE_TEXT, null, input))
                            .path("operationId").asText());

            assertEquals("text.summarize.extractive",
                    rootCall(h.invokeFamilyAndExpectSuccess(FAMILY_SUMMARIZE_TEXT, "text.summarize.extractive", input))
                            .path("operationId").asText());
        }
    }

    @Test
    void t306_familySubstitutionReformulateTextRoutineFulfillsAbsentQwen() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("text", "First\nSecond").put("purpose", "bullets")
                    .put("languageTag", "en").put("maxChars", 100);
            assertFalse(h.expectFamilyInvokeError(FAMILY_REFORMULATE_TEXT, null, input).isBlank());

            String customId = h.saveFamilyRoutine("LineReformulateFallback", ReformulateText.class, """
                    var fmt = operations().require("text.reformulate.lines",
                            LineFormatRequest.class, ReformulationResult.class);
                    return fmt.call(new LineFormatRequest(input.text(), LineForm.BULLETS));
                    """);
            h.restart();

            ObjectNode insp = h.invokeFamilyAndExpectSuccess(FAMILY_REFORMULATE_TEXT, null, input);
            assertEquals(customId, rootCall(insp).path("operationId").asText());
            ReformulationResult res = E2ESupport.fromJson(rootCall(insp).get("result"), ReformulationResult.class);
            assertEquals("- First\n- Second", res.text());
        }
    }

    @Test
    void t307_familySubstitutionClassifyExamples() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("text", "foo foo");
            input.set("examples", arr()
                    .add(labeledText("a", "foo foo bar"))
                    .add(labeledText("b", "bar baz")));

            assertFalse(h.expectFamilyInvokeError(FAMILY_CLASSIFY_EXAMPLES, null, input).isBlank());

            h.saveFamilyPreferences(Map.of(FAMILY_CLASSIFY_EXAMPLES, "classify.examples.nearest"));
            ObjectNode nearestInsp = h.invokeFamilyAndExpectSuccess(FAMILY_CLASSIFY_EXAMPLES, null, input);
            assertEquals("classify.examples.nearest", rootCall(nearestInsp).path("operationId").asText());

            h.saveFamilyPreferences(Map.of(FAMILY_CLASSIFY_EXAMPLES, "classify.examples.nb"));
            ObjectNode nbInsp = h.invokeFamilyAndExpectSuccess(FAMILY_CLASSIFY_EXAMPLES, null, input);
            assertEquals("classify.examples.nb", rootCall(nbInsp).path("operationId").asText());

            ObjectNode ovrInsp = h.invokeFamilyAndExpectSuccess(
                    FAMILY_CLASSIFY_EXAMPLES, "classify.examples.nearest", input);
            assertEquals("classify.examples.nearest", rootCall(ovrInsp).path("operationId").asText());
        }
    }

    @Test
    void t308_unavailableSavedFamilyPreferenceRefusesWithoutSilentFallback() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            Map<String, String> badPrefs = Map.of(
                    FAMILY_RANK_TEXT, "rank.e5",
                    FAMILY_RETRIEVE_TEXT, "retrieve.e5",
                    FAMILY_CHOOSE_TEXT, "choose.ranked.lexical",
                    FAMILY_EXTRACT_EVIDENCE, "text.extract.qwen",
                    FAMILY_SUMMARIZE_TEXT, "text.summarize.qwen",
                    FAMILY_REFORMULATE_TEXT, "text.reformulate.qwen",
                    FAMILY_CLASSIFY_EXAMPLES, "missing.op");
            h.saveFamilyPreferences(badPrefs);

            assertFalse(h.expectFamilyInvokeError(FAMILY_RANK_TEXT, null,
                    obj().put("query", "q").set("candidates", arr())).isBlank());
            assertFalse(h.expectFamilyInvokeError(FAMILY_RETRIEVE_TEXT, null,
                    obj().put("query", "q").put("limit", 1).set("collection", arr())).isBlank());
            assertFalse(h.expectFamilyInvokeError(FAMILY_CHOOSE_TEXT, null,
                    obj().put("query", "q").set("candidates", arr())).isBlank());
            assertFalse(h.expectFamilyInvokeError(FAMILY_EXTRACT_EVIDENCE, null,
                    obj().put("criterion", "c").put("maxMatches", 1).set("sources", arr())).isBlank());
            assertFalse(h.expectFamilyInvokeError(FAMILY_SUMMARIZE_TEXT, null,
                    obj().put("focus", "").put("languageTag", "en").put("maxChars", 10).set("sources", arr())).isBlank());
            assertFalse(h.expectFamilyInvokeError(FAMILY_REFORMULATE_TEXT, null,
                    obj().put("text", "a").put("purpose", "p").put("languageTag", "en").put("maxChars", 10)).isBlank());
            assertFalse(h.expectFamilyInvokeError(FAMILY_CLASSIFY_EXAMPLES, null,
                    obj().put("text", "a").set("examples", arr())).isBlank());
        }
    }

    @Test
    void t309_chooseRankedLexicalObservesNestedRankLexicalCall() throws Exception {
        seedRankedLexical(tempDir, 0.5, 0.2);
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("query", "firefox browser");
            input.set("candidates", arr()
                    .add(candidate("c1", "Firefox web browser"))
                    .add(candidate("c2", "Notes")));
            ObjectNode inspection = h.invokeAndExpectSuccess("choose.ranked.lexical", input);
            ObjectNode root = rootCall(inspection);
            assertEquals("choose.ranked.lexical", root.path("operationId").asText());
            List<ObjectNode> children = childCalls(inspection, root.path("callId").asText());
            assertEquals(1, children.size());
            ObjectNode child = children.get(0);
            assertEquals("rank.lexical", child.path("operationId").asText());
            assertEquals("returned", child.path("state").asText());
            assertEquals("firefox browser", child.path("input").path("query").asText());
            assertEquals("c1", child.path("result").path("items").get(0).path("id").asText());
        }
    }

    @Test
    void t310_chooseRankedLexicalShortCircuitsOnExactAlias() throws Exception {
        seedRankedLexical(tempDir, 0.5, 0.2);
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode singleHit = obj().put("query", "fx");
            singleHit.set("candidates", arr().add(candidate("c1", "Browser", "fx")).add(candidate("c2", "fx tool")));
            ObjectNode insp1 = h.invokeAndExpectSuccess("choose.ranked.lexical", singleHit);
            assertEquals(Optional.of("c1"),
                    E2ESupport.fromJson(rootCall(insp1).get("result"), ChoiceResult.class).selectedId());
            assertTrue(childCalls(insp1, rootCall(insp1).path("callId").asText()).isEmpty());

            ObjectNode multiHit = obj().put("query", "fx");
            multiHit.set("candidates", arr().add(candidate("c1", "App1", "fx")).add(candidate("c2", "App2", "fx")));
            ObjectNode insp2 = h.invokeAndExpectSuccess("choose.ranked.lexical", multiHit);
            assertEquals(Optional.empty(),
                    E2ESupport.fromJson(rootCall(insp2).get("result"), ChoiceResult.class).selectedId());
            assertTrue(childCalls(insp2, rootCall(insp2).path("callId").asText()).isEmpty());
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalE5Assets")
    void t311_chooseRankedE5ObservesNestedRankE5Call() throws Exception {
        seedLocalE5Enabled(tempDir);
        seedRankedE5(tempDir, 0.5, 0.02);
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode input = obj().put("query", "termini de lliurament");
            input.set("candidates", arr()
                    .add(candidate("p1", "fecha l\u00edmite de entrega"))
                    .add(candidate("p2", "configuraci\u00f3n del navegador")));
            ObjectNode insp = h.invokeAndExpectSuccess("choose.ranked.e5", input);
            ObjectNode root = rootCall(insp);
            List<ObjectNode> children = childCalls(insp, root.path("callId").asText());
            assertEquals(1, children.size());
            assertEquals("rank.e5", children.get(0).path("operationId").asText());
        }
    }

    @Test
    void t312_chooseTextRoutineLosslessOriginalObjectMapping() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            String rid = h.saveStandaloneRoutine("LosslessDomainLookup", TextInput.class, TextInput.class, """
                    record Endpoint(String id, String label, int port, String secretPath) {}
                    var catalog = List.of(
                            new Endpoint("ep-1", "Mozilla Firefox", 9001, "/opt/fx/bin"),
                            new Endpoint("ep-2", "System Monitor", 9002, "/opt/sys/mon"));
                    var byId = new LinkedHashMap<String, Endpoint>();
                    var candidates = new ArrayList<TextCandidate>();
                    for (var ep : catalog) {
                        byId.put(ep.id(), ep);
                        candidates.add(new TextCandidate(ep.id(), ep.label(),
                                ep.id().equals("ep-1") ? List.of("Firefox") : List.of("Monitor")));
                    }
                    var chosen = operations().preferred(ChooseText.class)
                            .call(new SelectionRequest(input.text(), candidates));
                    if (chosen.selectedId().isEmpty()) {
                        return new TextInput("UNRESOLVED");
                    }
                    var resolved = byId.get(chosen.selectedId().get());
                    return new TextInput(resolved.secretPath() + ":" + resolved.port());
                    """);
            h.restart();

            assertEquals("/opt/fx/bin:9001",
                    h.invokeResultAs(rid, obj().put("text", "firefox"), TextInput.class).text());
            assertEquals("UNRESOLVED",
                    h.invokeResultAs(rid, obj().put("text", "missing app"), TextInput.class).text());
        }
    }

    @Test
    void t313_compareTokensToMatchWeightedRoutineComposition() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            String rid = h.saveStandaloneRoutine("SemanticWeightedMatcher", WeightedMatchRequest.class, WeightedMatch.class, """
                    // Expects leftIds/rightIds to hold the descriptive texts themselves for this pairwise test
                    var cmp = operations().require("compare.tokens", TextPair.class, Score.class);
                    var matcher = operations().require("match.weighted", WeightedMatchRequest.class, WeightedMatch.class);
                    var edges = new ArrayList<PairEvidence>();
                    for (String l : input.leftIds()) {
                        for (String r : input.rightIds()) {
                            Score s = cmp.call(new TextPair(l, r));
                            if (!"lexical-set-jaccard".equals(s.measure())) {
                                throw new IllegalStateException("Unexpected measure: " + s.measure());
                            }
                            if (s.value() >= 0.4) {
                                int w = Math.toIntExact(Math.round(s.value() * 1_000_000.0));
                                if (w > 0) edges.add(new PairEvidence(l, r, w));
                            }
                        }
                    }
                    return matcher.call(new WeightedMatchRequest(input.leftIds(), input.rightIds(), edges));
                    """);
            h.restart();

            WeightedMatchRequest req = new WeightedMatchRequest(
                    List.of("invoice payment due", "weekly meeting notes"),
                    List.of("meeting notes team", "payment due today"),
                    List.of());
            ObjectNode insp = h.invokeAndExpectSuccess(rid, toJson(req));
            WeightedMatch res = E2ESupport.fromJson(rootCall(insp).get("result"), WeightedMatch.class);
            assertEquals(2, res.matches().pairs().size());
            assertEquals("payment due today", res.matches().pairs().get(0).rightId());
            assertEquals("meeting notes team", res.matches().pairs().get(1).rightId());
            List<ObjectNode> children = childCalls(insp, rootCall(insp).path("callId").asText());
            assertEquals(4, children.stream().filter(c -> "compare.tokens".equals(c.path("operationId").asText())).count());
            assertEquals(1, children.stream().filter(c -> "match.weighted".equals(c.path("operationId").asText())).count());
        }
    }

    @Test
    void t314_extractRegexToReformulateLinesRoutine() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            String rid = h.saveStandaloneRoutine("ExtractDatesAsBullets", TextInput.class, ReformulationResult.class, """
                    var regex = operations().require("text.extract.regex", PatternExtractionRequest.class, EvidenceResult.class);
                    var fmt = operations().require("text.reformulate.lines", LineFormatRequest.class, ReformulationResult.class);
                    var parts = List.of(
                            new TextPart("p1", input.text()),
                            new TextPart("p2", "Due: 2026-12-15."));
                    var ev = regex.call(new PatternExtractionRequest(parts, "Due: ([0-9-]+)", 1, 10));
                    var lines = ev.spans().stream().map(TextSpan::text).collect(Collectors.joining("\\n"));
                    return fmt.call(new LineFormatRequest(lines, LineForm.BULLETS));
                    """);
            h.restart();

            ObjectNode insp = h.invokeAndExpectSuccess(rid, obj().put("text", "Due: 2026-12-01."));
            ReformulationResult res = E2ESupport.fromJson(rootCall(insp).get("result"), ReformulationResult.class);
            assertEquals("- 2026-12-01\n- 2026-12-15", res.text());
            assertEquals(2, childCalls(insp, rootCall(insp).path("callId").asText()).size());
        }
    }

    @Test
    void t315_extractLiteralToSummarizeExtractivePreservingSourceIdentity() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            String rid = h.saveStandaloneRoutine("ExtractAndSummarize", EvidenceRequest.class, SummaryResult.class, """
                    var ext = operations().require("text.extract.literal", ExtractEvidence.class);
                    var sum = operations().require("text.summarize.extractive", SummarizeText.class);
                    var ev = ext.call(input);
                    var parts = new ArrayList<TextPart>();
                    for (var s : ev.spans()) {
                        parts.add(new TextPart(s.sourceId() + ":" + s.start(), s.text() + " penalty applies."));
                    }
                    return sum.call(new SummaryRequest(parts, "penalty", "en", 200));
                    """);
            h.restart();

            ObjectNode input = obj().put("criterion", "SLA").put("maxMatches", 3);
            input.set("sources", arr().add(textPart("docA", "First SLA breach.")));
            SummaryResult res = h.invokeResultAs(rid, input, SummaryResult.class);
            assertFalse(res.excerpts().isEmpty());
            assertEquals("docA:6", res.excerpts().get(0).sourceId());
        }
    }

    @Test
    void t316_retrieveLexicalJudgeConditionChooseFilterPipeline() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            String rid = h.saveStandaloneRoutine("RetrieveJudgeChoose", SelectionRequest.class, ChoiceResult.class, """
                    var ret = operations().require("retrieve.lexical", RetrieveText.class);
                    var jdg = operations().require("judge.text-condition", JudgeRequest.class, Judgment.class);
                    var chs = operations().require("choose.alias", ChooseText.class);
                    var hits = ret.call(new RetrievalRequest(input.query(), input.candidates(), 3));
                    var byId = new LinkedHashMap<String, TextCandidate>();
                    input.candidates().forEach(c -> byId.put(c.id(), c));
                    var allowed = new ArrayList<TextCandidate>();
                    for (var hit : hits.hits()) {
                        var cand = byId.get(hit.id());
                        var neg = jdg.call(new JudgeRequest(cand.text(),
                                new TextCriterion(TextCriterionMode.CONTAINS_LITERAL, "not", true)));
                        if (!neg.satisfied()) {
                            allowed.add(new TextCandidate(cand.id(), "eligible", List.of("eligible")));
                        }
                    }
                    return chs.call(new SelectionRequest("eligible", allowed));
                    """);
            h.restart();

            SelectionRequest req = new SelectionRequest("Sunday", List.of(
                    new TextCandidate("neg", "Service does not run on Sunday", List.of()),
                    new TextCandidate("pos", "Service runs on Sunday", List.of())));
            ChoiceResult res = h.invokeResultAs(rid, toJson(req), ChoiceResult.class);
            assertEquals(Optional.of("pos"), res.selectedId());
        }
    }

    @Test
    void t317_compareExactVsEditVsTokensSemanticDivergence() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var exact = rt.bindings().operations().require("compare.exact", TextPair.class, Score.class);
            var edit = rt.bindings().operations().require("compare.edit", TextPair.class, Score.class);
            var tokens = rt.bindings().operations().require("compare.tokens", TextPair.class, Score.class);

            TextPair p1 = new TextPair("Firefox", "firefox");
            assertEquals(0.0, exact.call(p1).value(), 1e-12);
            assertEquals(1.0, edit.call(p1).value(), 1e-12);
            assertEquals(1.0, tokens.call(p1).value(), 1e-12);

            TextPair p2 = new TextPair("   ", "...");
            assertEquals(0.0, exact.call(p2).value(), 1e-12);
            assertEquals(0.0, edit.call(p2).value(), 1e-12);
            assertEquals(1.0, tokens.call(p2).value(), 1e-12);

            TextPair p3 = new TextPair("a b", "b a");
            assertEquals(0.0, exact.call(p3).value(), 1e-12);
            assertEquals(1.0 / 3.0, edit.call(p3).value(), 1e-12);
            assertEquals(1.0, tokens.call(p3).value(), 1e-12);

            TextPair p4 = new TextPair("Cafe\u0301", "caf\u00e9");
            assertEquals(0.0, exact.call(p4).value(), 1e-12);
            assertEquals(1.0, edit.call(p4).value(), 1e-12);
            assertEquals(1.0, tokens.call(p4).value(), 1e-12);
        }
    }

    @Test
    void t318_compareTokensVsRetrieveLexicalEmptySetDivergence() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var cmp = rt.bindings().operations().require("compare.tokens", TextPair.class, Score.class);
            var ret = rt.bindings().operations().require("retrieve.lexical", RetrieveText.class);

            assertEquals(1.0, cmp.call(new TextPair("...", "...")).value(), 1e-12);
            RetrievedResult res = ret.call(new RetrievalRequest("...", List.of(new TextCandidate("c1", "...", List.of())), 1));
            assertEquals(0.0, res.hits().get(0).score().value(), 1e-12);
        }
    }

    @Test
    void t319_representLexicalPreparedVsRawRetrieveExactParity() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var rep = rt.bindings().operations().require("represent.lexical", TextInput.class, SparseText.class);
            var prep = rt.bindings().operations().require("retrieve.prepared.lexical", SparseRetrievalRequest.class, RetrievedResult.class);
            var raw = rt.bindings().operations().require("retrieve.lexical", RetrieveText.class);

            String query = "Caf\u00e8 2026";
            List<TextCandidate> rawCands = List.of(
                    new TextCandidate("1", "Cafe\u0301 amb llet 2026", List.of()),
                    new TextCandidate("2", "---", List.of()),
                    new TextCandidate("3", "2026 caf\u00e8", List.of()),
                    new TextCandidate("4", "L'hora d'entrega", List.of()),
                    new TextCandidate("5", "CAF\u00c8! 2026.", List.of()),
                    new TextCandidate("6", "Notes", List.of()));
            List<PreparedCandidate<SparseText>> prepCands = new ArrayList<>();
            for (TextCandidate c : rawCands) {
                prepCands.add(new PreparedCandidate<>(c.id(), rep.call(new TextInput(c.text()))));
            }
            RetrievedResult prepRes = prep.call(new SparseRetrievalRequest(rep.call(new TextInput(query)), prepCands, 6));
            RetrievedResult rawRes = raw.call(new RetrievalRequest(query, rawCands, 6));
            assertEquals(rawRes, prepRes);
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalE5Assets")
    void t320_representE5PreparedVsRawRetrieveE5Parity() throws Exception {
        seedLocalE5Enabled(tempDir);
        try (var rt = newDirectRuntime(tempDir)) {
            var rep = rt.bindings().operations().require("represent.e5", EncodeTextRequest.class, DenseText.class);
            var prep = rt.bindings().operations().require("retrieve.prepared.e5", DenseRetrievalRequest.class, RetrievedResult.class);
            var raw = rt.bindings().operations().require("retrieve.e5", RetrieveText.class);

            String query = "termini de lliurament";
            List<TextCandidate> cands = List.of(
                    new TextCandidate("1", "fecha l\u00edmite de entrega", List.of()),
                    new TextCandidate("2", "delivery deadline tomorrow", List.of()),
                    new TextCandidate("3", "recepta de paella", List.of()),
                    new TextCandidate("4", "configuraci\u00f3n del navegador", List.of()),
                    new TextCandidate("5", "horari de trens", List.of()));
            DenseText qVec = rep.call(new EncodeTextRequest(query, E5Role.QUERY));
            List<PreparedCandidate<DenseText>> pCands = new ArrayList<>();
            for (TextCandidate c : cands) {
                pCands.add(new PreparedCandidate<>(c.id(), rep.call(new EncodeTextRequest(c.text(), E5Role.PASSAGE))));
            }
            RetrievedResult prepRes = prep.call(new DenseRetrievalRequest(qVec, pCands, 5));
            RetrievedResult rawRes = raw.call(new RetrievalRequest(query, cands, 5));
            assertEquals(rawRes.hits().stream().map(s -> s.id()).toList(),
                    prepRes.hits().stream().map(s -> s.id()).toList());
            for (int i = 0; i < rawRes.hits().size(); i++) {
                assertEquals(rawRes.hits().get(i).score().value(), prepRes.hits().get(i).score().value(), 1e-5);
            }
        }
    }

    @Test
    void t321_nbFitAndFittedMatchesClassifyExamplesNbAcrossEightQueries() throws Exception {
        seedNb(tempDir, 0.25);
        try (var rt = newDirectRuntime(tempDir)) {
            var fit = rt.bindings().operations().require("classify.nb.fit", FitNbRequest.class, NbModel.class);
            var fitted = rt.bindings().operations().require("classify.nb.fitted", ClassifyNbRequest.class, Classification.class);
            var raw = rt.bindings().operations().require("classify.examples.nb", ClassifyExamples.class);

            List<LabeledText> examples = List.of(
                    new LabeledText("invoice", "invoice payment eur total"),
                    new LabeledText("invoice", "invoice due date"),
                    new LabeledText("meeting", "meeting room agenda"),
                    new LabeledText("ops", "restart server log"));
            NbModel model = fit.call(new FitNbRequest(examples));

            List<String> queries = List.of(
                    "invoice payment",
                    "agenda room",
                    "invoice meeting",
                    "unseen words only",
                    "eur total due invoice",
                    "restart server",
                    "log",
                    "");
            for (String q : queries) {
                assertEquals(raw.call(new ClassifyExamplesRequest(q, examples)),
                        fitted.call(new ClassifyNbRequest(q, model)),
                        "Parity mismatch for query: '" + q + "'");
            }
        }
    }

    @Test
    void t322_nearestVsNbDivergenceOnDuplicatesAndTermFrequency() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var nearest = rt.bindings().operations().require("classify.examples.nearest", ClassifyExamples.class);
            var nb = rt.bindings().operations().require("classify.examples.nb", ClassifyExamples.class);

            // Equal class priors (D_A=D_B=1), |V|=4:
            // - nearest: A Jaccard=1/2=0.5 > B Jaccard=1/3 -> Optional.of("A")
            // - nb: score(A)=ln(0.5)+2*ln(2/6)=-2.8904 < score(B)=ln(0.5)+2*ln(4/9)=-2.3150 -> Optional.of("B")
            List<LabeledText> examples = List.of(
                    new LabeledText("A", "alpha beta"),
                    new LabeledText("B", "alpha alpha alpha gamma delta"));
            Classification nRes = nearest.call(new ClassifyExamplesRequest("alpha alpha", examples));
            Classification nbRes = nb.call(new ClassifyExamplesRequest("alpha alpha", examples));
            assertNotNull(nRes);
            assertNotNull(nbRes);
            assertEquals(Optional.of("A"), nRes.label());
            assertEquals(Optional.of("B"), nbRes.label());

            // Repeating "B" does not accumulate votes in nearest (max Jaccard stays 1/3 < 0.5),
            // while nb strengthens B's prior and term frequency:
            List<LabeledText> duplicateExamples = List.of(
                    new LabeledText("A", "alpha beta"),
                    new LabeledText("B", "alpha alpha alpha gamma delta"),
                    new LabeledText("B", "alpha alpha alpha gamma delta"));
            Classification dupNRes = nearest.call(new ClassifyExamplesRequest("alpha alpha", duplicateExamples));
            Classification dupNbRes = nb.call(new ClassifyExamplesRequest("alpha alpha", duplicateExamples));
            assertNotNull(dupNRes);
            assertNotNull(dupNbRes);
            assertEquals(Optional.of("A"), dupNRes.label());
            assertEquals(Optional.of("B"), dupNbRes.label());
        }
    }

    @Test
    void t323_estimateMeanVsIncrementalUpdatePreparedExactParity() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var mean = rt.bindings().operations().require("estimate.mean", Observations.class, Estimate.class);
            var update = rt.bindings().operations().require("estimate.mean.update", UpdateMeanRequest.class, MeanState.class);
            var prepared = rt.bindings().operations().require("estimate.mean.prepared", MeanState.class, Estimate.class);

            List<BigDecimal> all = List.of(
                    new BigDecimal("0.1"), new BigDecimal("0.2"), BigDecimal.valueOf(100),
                    new BigDecimal("-5.5"), new BigDecimal("33.333"));
            MeanState s1 = update.call(new UpdateMeanRequest(new MeanState(0L, BigDecimal.ZERO), all.subList(0, 2)));
            MeanState s2 = update.call(new UpdateMeanRequest(s1, all.subList(2, 4)));
            MeanState s3 = update.call(new UpdateMeanRequest(s2, all.subList(4, 5)));
            Estimate ePrep = prepared.call(s3);
            Estimate eRaw = mean.call(new Observations(all));
            assertEquals(eRaw.count(), ePrep.count());
            assertEquals(0, eRaw.value().orElseThrow().compareTo(ePrep.value().orElseThrow()));
        }
    }

    @Test
    void t324_estimateMeanVsMedianOutlierRobustness() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var mean = rt.bindings().operations().require("estimate.mean", Observations.class, Estimate.class);
            var median = rt.bindings().operations().require("estimate.median", Observations.class, Estimate.class);

            Observations skewed = new Observations(List.of(BigDecimal.ONE, BigDecimal.valueOf(2), BigDecimal.valueOf(100)));
            assertEquals(0, new BigDecimal("2").compareTo(median.call(skewed).value().orElseThrow()));
            assertTrue(mean.call(skewed).value().orElseThrow().compareTo(BigDecimal.TEN) > 0);

            Observations symmetric = new Observations(List.of(BigDecimal.TEN, BigDecimal.valueOf(12), BigDecimal.valueOf(8)));
            assertEquals(0, mean.call(symmetric).value().orElseThrow().compareTo(median.call(symmetric).value().orElseThrow()));
        }
    }

    @Test
    void t325_matchKeysThenCompareEditThenMatchWeightedRoutine() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            String rid = h.saveStandaloneRoutine("TwoStageMatch", MatchKeysRequest.class, WeightedMatch.class, """
                    var exact = operations().require("match.keys", MatchKeysRequest.class, Correspondences.class);
                    var edit = operations().require("compare.edit", TextPair.class, Score.class);
                    var weighted = operations().require("match.weighted", WeightedMatchRequest.class, WeightedMatch.class);
                    var first = exact.call(input);
                    var leftMap = new LinkedHashMap<String, String>();
                    input.left().forEach(i -> leftMap.put(i.id(), i.key()));
                    var rightMap = new LinkedHashMap<String, String>();
                    input.right().forEach(i -> rightMap.put(i.id(), i.key()));
                    var edges = new ArrayList<PairEvidence>();
                    for (String lid : first.unmatchedLeft()) {
                        for (String rid2 : first.unmatchedRight()) {
                            Score s = edit.call(new TextPair(leftMap.get(lid), rightMap.get(rid2)));
                            if (s.value() >= 0.7) {
                                int w = Math.toIntExact(Math.round(s.value() * 1000.0));
                                if (w > 0) edges.add(new PairEvidence(lid, rid2, w));
                            }
                        }
                    }
                    var second = weighted.call(new WeightedMatchRequest(first.unmatchedLeft(), first.unmatchedRight(), edges));
                    var combined = new ArrayList<>(first.pairs());
                    combined.addAll(second.matches().pairs());
                    return new WeightedMatch(
                            new Correspondences(combined, second.matches().unmatchedLeft(), second.matches().unmatchedRight()),
                            second.totalWeight());
                    """);
            h.restart();

            MatchKeysRequest req = new MatchKeysRequest(
                    List.of(new KeyedItem("l1", "exact-k"), new KeyedItem("l2", "invoice-2026")),
                    List.of(new KeyedItem("r1", "invoice-2027"), new KeyedItem("r2", "exact-k")));
            WeightedMatch res = h.invokeResultAs(rid, toJson(req), WeightedMatch.class);
            assertEquals(2, res.matches().pairs().size());
            assertTrue(res.matches().unmatchedLeft().isEmpty());
        }
    }

    @Test
    void t326_matchWeightedThenAllocateFeasibleSearch() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var matchOp = rt.bindings().operations().require("match.weighted", WeightedMatchRequest.class, WeightedMatch.class);
            var allocOp = rt.bindings().operations().require("allocate.feasible.search", AllocationRequest.class, AllocationResult.class);

            WeightedMatch match = matchOp.call(new WeightedMatchRequest(
                    List.of("t1", "t2"),
                    List.of("s1", "s2"),
                    List.of(new PairEvidence("t1", "s1", 10), new PairEvidence("t2", "s2", 8))));
            assertEquals(18L, match.totalWeight());

            AllocationRequest allocReq = new AllocationRequest(
                    match.matches().pairs().stream()
                            .map(p -> new AllocationItem(p.leftId(), 4L, List.of(p.rightId()))).toList(),
                    List.of(new AllocationDestination("s1", 5L), new AllocationDestination("s2", 5L)),
                    100L, 1000L);
            AllocationResult alloc = allocOp.call(allocReq);
            assertFeasibleAllocationWitness(allocReq, alloc);
        }
    }

    @Test
    void t327_extractRegexToMeanAndMedianRoutine() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            String rid = h.saveStandaloneRoutine("ExtractAmountsMean", PatternExtractionRequest.class, Estimate.class, """
                    var regex = operations().require("text.extract.regex", PatternExtractionRequest.class, EvidenceResult.class);
                    var mean = operations().require("estimate.mean", Observations.class, Estimate.class);
                    var ev = regex.call(input);
                    var vals = new ArrayList<java.math.BigDecimal>();
                    for (var span : ev.spans()) {
                        vals.add(new java.math.BigDecimal(span.text()));
                    }
                    return mean.call(new Observations(vals));
                    """);
            h.restart();

            ObjectNode input = obj().put("regex", "EUR ([0-9]+\\.[0-9]{2})").put("captureGroup", 1).put("maxMatches", 10);
            input.set("sources", arr().add(textPart("inv", "EUR 10.25 and EUR 4.75")));
            Estimate res = h.invokeResultAs(rid, input, Estimate.class);
            assertEquals(2L, res.count());
            assertEquals(0, new BigDecimal("7.5").compareTo(res.value().orElseThrow()));
        }
    }

    @Test
    void t328_summarizeExtractiveToRankLexicalRoutine() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            String rid = h.saveStandaloneRoutine("SummarizeThenRank", SelectionRequest.class, RankedResult.class, """
                    var sum = operations().require("text.summarize.extractive", SummarizeText.class);
                    var rank = operations().require("rank.lexical", RankText.class);
                    var summarized = new ArrayList<TextCandidate>();
                    for (var c : input.candidates()) {
                        var sr = sum.call(new SummaryRequest(List.of(new TextPart(c.id(), c.text())), "", "en", 120));
                        summarized.add(new TextCandidate(c.id(), sr.text().isEmpty() ? c.text() : sr.text(), List.of()));
                    }
                    return rank.call(new SelectionRequest(input.query(), summarized));
                    """);
            h.restart();

            SelectionRequest req = new SelectionRequest("penalty", List.of(
                    new TextCandidate("d1", "General intro. No problem.", List.of()),
                    new TextCandidate("d2", "Penalty applies. Penalty is EUR 50.", List.of())));
            ObjectNode insp = h.invokeAndExpectSuccess(rid, toJson(req));
            RankedResult res = E2ESupport.fromJson(rootCall(insp).get("result"), RankedResult.class);
            assertEquals("d2", res.items().get(0).id());
        }
    }

    @Test
    void t329_summarizeExtractiveToReformulateLinesNumbered() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            String rid = h.saveStandaloneRoutine("SummarizeToNumbered", SummaryRequest.class, ReformulationResult.class, """
                    var sum = operations().require("text.summarize.extractive", SummarizeText.class);
                    var fmt = operations().require("text.reformulate.lines", LineFormatRequest.class, ReformulationResult.class);
                    var sr = sum.call(input);
                    return fmt.call(new LineFormatRequest(sr.text(), LineForm.NUMBERED));
                    """);
            h.restart();

            SummaryRequest req = new SummaryRequest(
                    List.of(new TextPart("p1", "Alpha beta. Alpha gamma.")),
                    "alpha", "en", 200);
            ReformulationResult res = h.invokeResultAs(rid, toJson(req), ReformulationResult.class);
            assertEquals("1. Alpha beta.\n2. Alpha gamma.", res.text());
        }
    }

    @Test
    void t330_judgeTextConditionToAllocateEligibilityFiltering() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            String rid = h.saveStandaloneRoutine("JudgeFilterAllocate", TextInput.class, AllocationResult.class, """
                    var jdg = operations().require("judge.text-condition", JudgeRequest.class, Judgment.class);
                    var alloc = operations().require("allocate.feasible.search", AllocationRequest.class, AllocationResult.class);
                    var tags = Map.of("bin-ssd", "fast ssd nvme", "bin-hdd", "archive hdd");
                    var eligible = new ArrayList<String>();
                    for (var e : tags.entrySet()) {
                        if (jdg.call(new JudgeRequest(e.getValue(),
                                new TextCriterion(TextCriterionMode.CONTAINS_LITERAL, input.text(), true))).satisfied()) {
                            eligible.add(e.getKey());
                        }
                    }
                    return alloc.call(new AllocationRequest(
                            List.of(new AllocationItem("job1", 5L, eligible)),
                            List.of(new AllocationDestination("bin-ssd", 10L), new AllocationDestination("bin-hdd", 10L)),
                            100L, 1000L));
                    """);
            h.restart();

            AllocationResult res = h.invokeResultAs(rid, obj().put("text", "ssd"), AllocationResult.class);
            assertEquals(AllocationStatus.FEASIBLE, res.status());
            assertEquals("bin-ssd", res.placements().get(0).destinationId());
        }
    }

    @Test
    void t331_executionTraceExceptionPropagationAcrossNestedCalls() throws Exception {
        try (var h = CoreHarness.start(tempDir)) {
            String rid = h.saveStandaloneRoutine("OkThenFail", SelectionRequest.class, RankedResult.class, """
                    var rank = operations().require("rank.lexical", RankText.class);
                    var ret = operations().require("retrieve.lexical", RetrieveText.class);
                    rank.call(input);
                    ret.call(new RetrievalRequest(input.query(), input.candidates(), -1));
                    return new RankedResult(List.of());
                    """);
            h.restart();

            ObjectNode input = obj().put("query", "a");
            input.set("candidates", arr().add(candidate("c1", "a")));
            ObjectNode insp = h.invokeAndExpectFailure(rid, input);
            ObjectNode root = rootCall(insp);
            assertEquals("failed", root.path("state").asText());
            assertTrue(root.has("exception"));
            List<ObjectNode> children = childCalls(insp, root.path("callId").asText());
            assertEquals(2, children.size());
            assertEquals("rank.lexical", children.get(0).path("operationId").asText());
            assertEquals("returned", children.get(0).path("state").asText());
            assertTrue(children.get(0).path("elapsedNanos").asLong(-1) >= 0L);
            assertEquals("retrieve.lexical", children.get(1).path("operationId").asText());
            assertEquals("failed", children.get(1).path("state").asText());
            assertTrue(children.get(1).has("exception"));
        }
    }

    @Test
    void t332_executionTraceOptionalEmptyVsExceptionDistinction() throws Exception {
        seedRankedLexical(tempDir, null, null);
        try (var h = CoreHarness.start(tempDir)) {
            ObjectNode noMatch = obj().put("query", "missing");
            noMatch.set("candidates", arr().add(candidate("c1", "present")));
            ObjectNode okInsp = h.invokeAndExpectSuccess("choose.alias", noMatch);
            assertEquals("returned", rootCall(okInsp).path("state").asText());
            assertTrue(rootCall(okInsp).path("result").path("selectedId").isNull());

            assertFalse(h.expectInvokeError("choose.ranked.lexical", noMatch).isBlank());
        }
    }

    @Test
    void t333_rankLexicalVsRetrieveLexicalExactPrefixInvariant() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var rank = rt.bindings().operations().require("rank.lexical", RankText.class);
            var retrieve = rt.bindings().operations().require("retrieve.lexical", RetrieveText.class);

            List<TextCandidate> cands = new ArrayList<>();
            for (int i = 0; i < 10; i++) {
                cands.add(new TextCandidate("c" + i, i % 2 == 0 ? "alpha beta " + i : "gamma " + i, List.of()));
            }
            RankedResult ranked = rank.call(new SelectionRequest("alpha", cands));
            for (int limit : List.of(0, 1, 5, 10, 20)) {
                RetrievedResult retrieved = retrieve.call(new RetrievalRequest("alpha", cands, limit));
                assertEquals(ranked.items().subList(0, Math.min(limit, 10)), retrieved.hits(),
                        "Prefix invariant violated for limit=" + limit);
            }
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalE5Assets")
    void t334_rankE5VsRetrieveE5ExactPrefixInvariant() throws Exception {
        seedLocalE5Enabled(tempDir);
        try (var rt = newDirectRuntime(tempDir)) {
            var rank = rt.bindings().operations().require("rank.e5", RankText.class);
            var retrieve = rt.bindings().operations().require("retrieve.e5", RetrieveText.class);

            List<TextCandidate> cands = List.of(
                    new TextCandidate("1", "El tren arriba puntual.", List.of()),
                    new TextCandidate("2", "Recepta de pasta.", List.of()),
                    new TextCandidate("3", "Horari ferroviari.", List.of()),
                    new TextCandidate("4", "Configuraci\u00f3 del sistema.", List.of()),
                    new TextCandidate("5", "Bitllet de tren.", List.of()));
            RankedResult ranked = rank.call(new SelectionRequest("horari de trens", cands));
            RetrievedResult retrieved = retrieve.call(new RetrievalRequest("horari de trens", cands, 3));
            assertEquals(ranked.items().subList(0, 3), retrieved.hits());
        }
    }

    @Test
    void t335_extractLiteralVsJudgeTextConditionUtf16RangeParity() throws Exception {
        try (var rt = newDirectRuntime(tempDir)) {
            var ext = rt.bindings().operations().require("text.extract.literal", ExtractEvidence.class);
            var jdg = rt.bindings().operations().require("judge.text-condition", JudgeRequest.class, Judgment.class);

            String text = "Preu \uD83D\uDE00 CAF\u00c9 dem\u00e0";
            EvidenceResult ev = ext.call(new EvidenceRequest(List.of(new TextPart("s1", text)), "caf\u00e9", 5));
            Judgment j = jdg.call(new JudgeRequest(text,
                    new TextCriterion(TextCriterionMode.CONTAINS_LITERAL, "caf\u00e9", true)));
            assertTrue(j.satisfied());
            assertEquals(ev.spans().get(0).start(), j.match().orElseThrow().startInclusive());
            assertEquals(ev.spans().get(0).end(), j.match().orElseThrow().endExclusive());
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalE5Assets")
    void t336_representE5QueryDotMatchesCompareE5() throws Exception {
        seedLocalE5Enabled(tempDir);
        try (var rt = newDirectRuntime(tempDir)) {
            var rep = rt.bindings().operations().require("represent.e5", EncodeTextRequest.class, DenseText.class);
            var cmp = rt.bindings().operations().require("compare.e5", TextPair.class, Score.class);
            String a = "delivery deadline";
            String b = "termini de lliurament";
            DenseText va = rep.call(new EncodeTextRequest(a, E5Role.QUERY));
            DenseText vb = rep.call(new EncodeTextRequest(b, E5Role.QUERY));
            Score sc = cmp.call(new TextPair(a, b));
            assertEquals(dot(va.values(), vb.values()), sc.value(), 1e-5);
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalE5AndQwenAssets")
    void t337_retrieveE5ToExtractQwenToJudgeSupportQwen() throws Exception {
        seedLocalE5Enabled(tempDir);
        seedLocalQwenEnabled(tempDir);
        try (var rt = newDirectRuntime(tempDir)) {
            var ret = rt.bindings().operations().require("retrieve.e5", RetrieveText.class);
            var ext = rt.bindings().operations().require("text.extract.qwen", ExtractEvidence.class);
            var jdg = rt.bindings().operations().require("judge.support.qwen", EvidenceClaim.class, EvidenceVerdict.class);

            List<TextCandidate> docs = List.of(
                    new TextCandidate("d1", "Service A runs every Sunday from 09:00 to 13:00.", List.of()),
                    new TextCandidate("d2", "Pasta takes ten minutes to boil.", List.of()));
            RetrievedResult hits = ret.call(new RetrievalRequest("When does Service A operate?", docs, 1));
            String hitId = hits.hits().get(0).id();
            String hitText = docs.stream().filter(d -> d.id().equals(hitId)).findFirst().orElseThrow().text();

            EvidenceResult ev = ext.call(new EvidenceRequest(
                    List.of(new TextPart(hitId, hitText)), "operating days", 2));
            for (TextSpan span : ev.spans()) {
                assertEquals(hitText.substring(span.start(), span.end()), span.text());
            }
            String evidenceText = ev.spans().isEmpty() ? hitText : ev.spans().get(0).text();
            EvidenceVerdict verdict = jdg.call(new EvidenceClaim(evidenceText, "Service A runs on Sunday."));
            assertNotNull(verdict);
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalQwenAssets")
    void t338_extractQwenToReformulateQwen() throws Exception {
        seedLocalQwenEnabled(tempDir);
        try (var rt = newDirectRuntime(tempDir)) {
            var ext = rt.bindings().operations().require("text.extract.qwen", ExtractEvidence.class);
            var ref = rt.bindings().operations().require("text.reformulate.qwen", ReformulateText.class);

            String src = "Delivery was postponed to Tuesday. Please notify the client.";
            EvidenceResult ev = ext.call(new EvidenceRequest(
                    List.of(new TextPart("s1", src)), "new delivery day", 2));
            for (TextSpan span : ev.spans()) {
                assertEquals(src.substring(span.start(), span.end()), span.text());
            }
            String combined = ev.spans().isEmpty() ? src : ev.spans().get(0).text();
            ReformulationResult out = ref.call(new ReformulationRequest(combined, "make polite", "en", 120));
            assertTrue(out.text().length() <= 120);
        }
    }

    @Test
    @EnabledIf("escoria.core.e2e.E2ESupport#hasLocalQwenAssets")
    void t339_chooseCriterionQwenFollowedByDeterministicJudgeCheck() throws Exception {
        seedLocalQwenEnabled(tempDir);
        try (var rt = newDirectRuntime(tempDir)) {
            var chs = rt.bindings().operations().require(
                    "choose.criterion.qwen", CriterionChoiceRequest.class, ChoiceResult.class);
            var jdg = rt.bindings().operations().require("judge.text-condition", JudgeRequest.class, Judgment.class);

            List<TextCandidate> cands = List.of(
                    new TextCandidate("trip-17", "08:00 departure", List.of()),
                    new TextCandidate("trip-42", "11:00 departure", List.of()));
            ChoiceResult chosen = chs.call(new CriterionChoiceRequest("Which train departs before 09:00?", cands));
            assertTrue(chosen.selectedId().isEmpty() || Set.of("trip-17", "trip-42").contains(chosen.selectedId().get()));
            if (chosen.selectedId().isPresent()) {
                String text = cands.stream().filter(c -> c.id().equals(chosen.selectedId().get()))
                        .findFirst().orElseThrow().text();
                Judgment verified = jdg.call(new JudgeRequest(text,
                        new TextCriterion(TextCriterionMode.CONTAINS_REGEX, "[0-9]{2}:[0-9]{2}", false)));
                assertTrue(verified.satisfied());
            }
        }
    }

    @Test
    void t340_brokenOptionalSettingsIsolateOptionalOpsWhileBaselineRuns() throws Exception {
        E2ESupport.writeJson(tempDir.resolve("encoder-e5.json"),
                e5Config(true, tempDir.resolve("nonexistent-e5-dir"), 2));
        E2ESupport.writeJson(tempDir.resolve("generator-qwen.json"),
                qwenConfig(true, tempDir.resolve("missing.exe"), tempDir.resolve("missing.gguf"), 4096, 512));
        seedRankedLexical(tempDir, 0.5, 0.2);

        try (var h = CoreHarness.start(tempDir)) {
            assertTrue(h.getSettings("encoder.e5").path("problems").size() > 0);
            assertTrue(h.getSettings("generator.qwen").path("problems").size() > 0);
            assertEquals(0, h.getSettings("choose.ranked.lexical").path("problems").size());

            for (String optionalId : List.of(
                    "compare.e5", "represent.e5", "retrieve.e5", "rank.e5", "choose.ranked.e5",
                    "choose.criterion.qwen", "judge.support.qwen",
                    "text.extract.qwen", "text.summarize.qwen", "text.reformulate.qwen")) {
                assertFalse(h.findOperation(optionalId).path("available").asBoolean(),
                        "Expected optional op unavailable under broken config: " + optionalId);
            }

            List<String> cpuBaselineIds = new ArrayList<>(DEFAULT_AVAILABLE_25_OPERATIONS);
            cpuBaselineIds.add("choose.ranked.lexical");
            assertEquals(26, cpuBaselineIds.size());
            for (String baseId : cpuBaselineIds) {
                assertTrue(h.findOperation(baseId).path("available").asBoolean(),
                        "Baseline op must remain available despite broken optional configs: " + baseId);
            }

            Score s = h.invokeResultAs("compare.tokens",
                    obj().put("left", "a b").put("right", "b c"), Score.class);
            assertEquals(1.0 / 3.0, s.value(), 1e-12);

            DenseRetrievalRequest denseReq = new DenseRetrievalRequest(
                    syntheticDenseText(E5Role.QUERY, 1.0),
                    List.of(new PreparedCandidate<>("d1", syntheticDenseText(E5Role.PASSAGE, 1.0))),
                    1);
            RetrievedResult prepE5 = h.invokeResultAs("retrieve.prepared.e5", toJson(denseReq), RetrievedResult.class);
            assertEquals(1, prepE5.hits().size());
            assertEquals("d1", prepE5.hits().get(0).id());

            ObjectNode rankedChoiceIn = obj().put("query", "firefox browser");
            rankedChoiceIn.set("candidates", arr()
                    .add(candidate("c1", "Firefox web browser"))
                    .add(candidate("c2", "Notes")));
            ChoiceResult chosen = h.invokeResultAs("choose.ranked.lexical", rankedChoiceIn, ChoiceResult.class);
            assertEquals(Optional.of("c1"), chosen.selectedId());
        }
    }
}
