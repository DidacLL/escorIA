package escoria.operations;

import escoria.core.Core;
import escoria.core.CoreEndpoints;
import escoria.core.Operation;
import escoria.families.Classify;
import escoria.families.Cluster;
import escoria.families.EvidenceEvaluate;
import escoria.families.Extract;
import escoria.families.OptionResolve;
import escoria.families.PairAssignment;
import escoria.families.PreparedClassify;
import escoria.families.PreparedRank;
import escoria.families.Rank;
import escoria.families.TextSimilarity;
import escoria.routines.classification.CentroidClassifyRoutine;
import escoria.operations.classification.FittedNaiveBayesClassify;
import escoria.operations.classification.InlineNaiveBayesClassify;
import escoria.operations.classification.NaiveBayesFit;
import escoria.routines.classification.NearestExampleClassifyRoutine;
import escoria.operations.classification.RuleClassify;
import escoria.operations.classification.VectorCentroidFit;
import escoria.operations.clustering.ExactGroup;
import escoria.routines.clustering.SimilarityGraphClusterRoutine;
import escoria.operations.clustering.VectorKMeansCluster;
import escoria.operations.comparison.LineDiff;
import escoria.operations.document.DocumentTextExtract;
import escoria.operations.evidence.OnnxNliJudge;
import escoria.operations.evidence.StructuredPredicateEvaluate;
import escoria.operations.evidence.StructuredPredicateEvaluate.Fact;
import escoria.operations.evidence.StructuredPredicateEvaluate.Kind;
import escoria.operations.evidence.StructuredPredicateEvaluate.Operator;
import escoria.operations.evidence.StructuredPredicateEvaluate.PredicateSpec;
import escoria.operations.evidence.StructuredPredicateEvaluate.TypedValue;
import escoria.operations.extraction.OnnxQaExtract;
import escoria.operations.extraction.PatternExtract;
import escoria.operations.matching.ExactKeyMatch;
import escoria.operations.matching.GreedyWeightedMatch;
import escoria.operations.matching.WeightedMatch;
import escoria.operations.numeric.BaselineDeviation;
import escoria.operations.numeric.DescriptiveStats;
import escoria.operations.numeric.LinearTrend;
import escoria.operations.numeric.NumericBaselineFit;
import escoria.operations.ocr.OcrRecognize;
import escoria.routines.ranking.FuzzyRankRoutine;
import escoria.operations.ranking.LexicalIndexPrepare;
import escoria.operations.ranking.LexicalRank;
import escoria.operations.ranking.OnnxVectorPrepare;
import escoria.operations.ranking.PreparedLexicalRank;
import escoria.routines.ranking.PreparedVectorRankRoutine;
import escoria.routines.ranking.VectorRankRoutine;
import escoria.operations.reference.ExactAliasResolve;
import escoria.routines.reference.SimilarityOptionResolveRoutine;
import escoria.operations.similarity.EditDistanceSimilarity;
import escoria.operations.similarity.ExactNormalizedSimilarity;
import escoria.operations.similarity.LexicalSimilarity;
import escoria.operations.similarity.VectorSimilarity;
import escoria.operations.speech.SpeechRecognize;
import escoria.protocol.ApplicationPaths;
import escoria.protocol.CompilationResult;
import escoria.protocol.CoreClient;
import escoria.protocol.FamilyDTO;
import escoria.protocol.OperationDTO;
import escoria.protocol.Request;
import escoria.protocol.Response;
import escoria.protocol.RoutineSource;
import escoria.protocol.RunDTO;
import escoria.protocol.TypeDTO;
import escoria.routines.reference.CascadeOptionResolveRoutine;
import escoria.routines.document.DocumentRecognizeRoutine;
import escoria.routines.similarity.EmbeddingTextSimilarityRoutine;
import escoria.routines.evidence.ExtractAndEvaluateRoutine;
import escoria.routines.ranking.HybridRankRoutine;
import escoria.routines.extraction.LocateAndExtractRoutine;
import escoria.routines.ranking.PreparedHybridRankRoutine;
import escoria.routines.matching.SimilarityAssignmentRoutine;
import escoria.routines.evidence.StructuredThenNliRoutine;
import escoria.routines.matching.VectorSimilarityAssignmentRoutine;
import escoria.toolkit.ComputationalStateStore;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Phase3ExtractEvaluateDiscoveryTest {

    private static final ObjectMapper JSON = JsonMapper.builder().build();
    private static final Set<String> DASHBOARD_SCALARS = Set.of(
            "void", "java.lang.Void",
            "boolean", "java.lang.Boolean",
            "byte", "java.lang.Byte",
            "short", "java.lang.Short",
            "int", "java.lang.Integer",
            "long", "java.lang.Long",
            "float", "java.lang.Float",
            "double", "java.lang.Double",
            "char", "java.lang.Character",
            "java.lang.String",
            "java.math.BigInteger",
            "java.math.BigDecimal",
            "java.nio.file.Path",
            "java.time.Instant",
            "java.util.UUID"
    );

    private static Path ownedRoot;
    private static Core core;

    private final List<Path> trackedArtifacts = new ArrayList<>();

    @BeforeAll
    static void startCore() throws IOException {
        if (System.getProperty("escoria.root") == null) {
            ownedRoot = Files.createTempDirectory("escoria-phase3-test-");
            System.setProperty("escoria.root", ownedRoot.toString());
        }
        core = new Core(ApplicationPaths.ROOT);
        core.start();
    }

    @AfterEach
    void cleanupArtifacts() throws IOException {
        for (Path artifact : trackedArtifacts) {
            Files.deleteIfExists(artifact);
        }
        trackedArtifacts.clear();
    }

    @AfterAll
    static void stopCore() throws IOException {
        if (core != null) {
            core.stop();
        }
        if (ownedRoot != null && Files.exists(ownedRoot)) {
            try (var paths = Files.walk(ownedRoot)) {
                paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException ignored) {
                        // Best-effort cleanup of temp Core directory.
                    }
                });
            }
            System.clearProperty("escoria.root");
        }
    }

    private String uniqueName(String prefix, String kind) {
        String name = prefix + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        trackedArtifacts.add(ApplicationPaths.INFORMATION.resolve("computational")
                .resolve(kind).resolve(name + ".bin"));
        return name;
    }

    // -------------------------------------------------------------------------
    // 1. Extract family: PatternExtract, LocateAndExtractRoutine, OnnxQaExtract
    // -------------------------------------------------------------------------

    static Stream<Class<? extends Operation<Extract.Input, Extract.Result>>> extractImpls() {
        var impls = new ArrayList<Class<? extends Operation<Extract.Input, Extract.Result>>>();
        impls.add(PatternExtract.class);
        impls.add(LocateAndExtractRoutine.class);
        impls.add(Extract.fastest());
        impls.add(Extract.best());
        impls.add(Extract.adaptive());
        if (OnnxQaExtract.isConfigured()) {
            impls.add(OnnxQaExtract.class);
        }
        return impls.stream();
    }

    @ParameterizedTest
    @MethodSource("extractImpls")
    void extractImplementationsAreSubstitutableAndShareUniformEmptyContract(
            Class<? extends Operation<Extract.Input, Extract.Result>> impl) {
        String source = "Header notes. Total Amount: 42.50 EUR on 2026-12-20.";
        var target = new Extract.ExtractionTarget("totalAmount", "Invoice total amount", null);

        Extract.Result found = core.run(impl, new Extract.Input(source, target)).await();
        if (found.found()) {
            assertFalse(found.value().isBlank());
            assertTrue(found.start() >= 0 && found.end() <= source.length() && found.start() < found.end());
            assertEquals(found.value(), source.substring(found.start(), found.end()));
        }

        // Uniform missing/blank/null contract across all Extract implementations.
        for (Extract.Input emptyCase : List.of(
                new Extract.Input(null, target),
                new Extract.Input("   ", target),
                new Extract.Input(source, null))) {
            Extract.Result empty = core.run(impl, emptyCase).await();
            assertFalse(empty.found());
            assertEquals("", empty.value());
            assertEquals(-1, empty.start());
            assertEquals(-1, empty.end());
            assertEquals(0.0, empty.score(), 1e-12);
        }
    }

    @Test
    void patternExtractSupportsHintsLabeledPairsDatesUnitsAndNotFound() {
        // Explicit patternHint with group 1 capture
        String text = "Reference INV-2026-09 issued on 2026-12-20; max load = 125 kg; total amount: 99.5 EUR";
        Extract.Result byHint = core.run(PatternExtract.class, new Extract.Input(
                text, new Extract.ExtractionTarget("invoiceId", "Invoice identifier", "Reference ([A-Z0-9-]+)"))).await();
        assertTrue(byHint.found());
        assertEquals("INV-2026-09", byHint.value());
        assertEquals(byHint.value(), text.substring(byHint.start(), byHint.end()));

        // Labeled field with '=' and camelCase fieldName -> spaced label
        Extract.Result byEquals = core.run(PatternExtract.class, new Extract.Input(
                text, new Extract.ExtractionTarget("maxLoad", "Maximum load", null))).await();
        assertTrue(byEquals.found());
        assertEquals("125 kg", byEquals.value());
        assertEquals(byEquals.value(), text.substring(byEquals.start(), byEquals.end()));

        // Labeled field with ':'
        Extract.Result byColon = core.run(PatternExtract.class, new Extract.Input(
                text, new Extract.ExtractionTarget("total_amount", "Total amount", null))).await();
        assertTrue(byColon.found());
        assertEquals("99.5 EUR", byColon.value());
        assertEquals(byColon.value(), text.substring(byColon.start(), byColon.end()));

        // ISO date fallback
        String dateProse = "The inspection finished on 2026-12-20 without delay.";
        Extract.Result byDate = core.run(PatternExtract.class, new Extract.Input(
                dateProse, new Extract.ExtractionTarget("inspectionDate", "Date of inspection", null))).await();
        assertTrue(byDate.found());
        assertEquals("2026-12-20", byDate.value());
        assertEquals(byDate.value(), dateProse.substring(byDate.start(), byDate.end()));

        // Numeric + unit fallback
        String numProse = "Measured capacity reached 75.5 kg under nominal conditions.";
        Extract.Result byNum = core.run(PatternExtract.class, new Extract.Input(
                numProse, new Extract.ExtractionTarget("capacity", "Measured weight in kg", null))).await();
        assertTrue(byNum.found());
        assertEquals("75.5 kg", byNum.value());
        assertEquals(byNum.value(), numProse.substring(byNum.start(), byNum.end()));

        // No match
        Extract.Result missing = core.run(PatternExtract.class, new Extract.Input(
                "Plain prose without dates or numbers.",
                new Extract.ExtractionTarget("deadline", "Due date", null))).await();
        assertFalse(missing.found());
        assertEquals("", missing.value());
        assertEquals(-1, missing.start());
        assertEquals(-1, missing.end());
    }

    @Test
    void locateAndExtractRoutineMapsLongTextBoundaryOverlapAndSurrogatePairs() {
        // Multi-chunk (> 2000 chars) + surrogate pair emojis before & at chunk boundary (1200)
        String filler = "Alpha neutral background sentence for padding. ";
        var sb = new StringBuilder();
        while (sb.length() < 1199) {
            sb.append(filler);
        }
        sb.setLength(1199);
        // Place a 2-code-unit surrogate pair spanning index 1199..1201 (the 1200-char window boundary),
        // followed by a boundary-spanning target inside the 900..1500 overlap region, plus a distant target > 2200.
        sb.append("\uD83D\uDE80"); // rocket emoji (2 UTF-16 units)
        sb.append(" bridge: 88 km\n");
        while (sb.length() < 2300) {
            sb.append(filler);
        }
        sb.append("\uD83D\uDD27 payload limit: 420 kg\ntrailing text.");
        String longText = sb.toString();

        Extract.Result boundaryRes = core.run(LocateAndExtractRoutine.class, new Extract.Input(
                longText, new Extract.ExtractionTarget("bridge", "Bridge distance", null))).await();
        assertTrue(boundaryRes.found());
        assertEquals("88 km", boundaryRes.value());
        assertEquals(boundaryRes.value(), longText.substring(boundaryRes.start(), boundaryRes.end()));

        Extract.Result distantRes = core.run(LocateAndExtractRoutine.class, new Extract.Input(
                longText, new Extract.ExtractionTarget("payloadLimit", "Maximum payload weight", null))).await();
        assertTrue(distantRes.found());
        assertEquals("420 kg", distantRes.value());
        assertEquals(distantRes.value(), longText.substring(distantRes.start(), distantRes.end()));
    }

    @Test
    void onnxQaExtractChecksConfigurationAndRunsWhenConfigured() {
        var input = new Extract.Input(
                "The warehouse stores 42 pallets in sector B.",
                new Extract.ExtractionTarget("pallets", "How many pallets are in sector B?", null));
        if (!OnnxQaExtract.isConfigured()) {
            assertEquals(LocateAndExtractRoutine.class, Extract.best());
            assertEquals(LocateAndExtractRoutine.class, Extract.adaptive(core));
            assertThrows(IllegalStateException.class, () -> core.run(OnnxQaExtract.class, input).await());
        } else {
            assertEquals(OnnxQaExtract.class, Extract.best());
            assertEquals(
                    OnnxQaExtract.isAdaptiveCandidate(core)
                            ? OnnxQaExtract.class
                            : LocateAndExtractRoutine.class,
                    Extract.adaptive(core));
            Extract.Result res = core.run(OnnxQaExtract.class, input).await();
            if (res.found()) {
                assertEquals(res.value(), input.sourceText().substring(res.start(), res.end()));
            }
        }
    }

    // -------------------------------------------------------------------------
    // 2. StructuredPredicateEvaluate: all Kinds, Operators, units & UNRESOLVED
    // -------------------------------------------------------------------------

    @Test
    void structuredPredicateEvaluateCoversAllKindsOperatorsAndUnitRules() {
        // NUMBER + units + Input.of(Map, ...)
        var numFacts = Map.of(
                "weight", TypedValue.number(50.0, "KG"),
                "count", TypedValue.number(10.0, null)
        );
        assertVerdict(EvidenceEvaluate.Verdict.SUPPORTED,
                StructuredPredicateEvaluate.Input.of(numFacts,
                        new PredicateSpec("weight", Operator.EQ, TypedValue.number(50.0, "kg"), null)));
        assertVerdict(EvidenceEvaluate.Verdict.CONTRADICTED,
                StructuredPredicateEvaluate.Input.of(numFacts,
                        new PredicateSpec("weight", Operator.NE, TypedValue.number(50.0, "kg"), null)));
        assertVerdict(EvidenceEvaluate.Verdict.SUPPORTED,
                StructuredPredicateEvaluate.Input.of(numFacts,
                        new PredicateSpec("weight", Operator.LT, TypedValue.number(60.0, "kg"), null)));
        assertVerdict(EvidenceEvaluate.Verdict.SUPPORTED,
                StructuredPredicateEvaluate.Input.of(numFacts,
                        new PredicateSpec("weight", Operator.LE, TypedValue.number(50.0, "kg"), null)));
        assertVerdict(EvidenceEvaluate.Verdict.SUPPORTED,
                StructuredPredicateEvaluate.Input.of(numFacts,
                        new PredicateSpec("weight", Operator.GT, TypedValue.number(40.0, "kg"), null)));
        assertVerdict(EvidenceEvaluate.Verdict.CONTRADICTED,
                StructuredPredicateEvaluate.Input.of(numFacts,
                        new PredicateSpec("weight", Operator.GE, TypedValue.number(75.0, "kg"), null)));
        assertVerdict(EvidenceEvaluate.Verdict.SUPPORTED,
                StructuredPredicateEvaluate.Input.of(numFacts,
                        new PredicateSpec("weight", Operator.IN, null,
                                List.of(TypedValue.number(25.0, "kg"), TypedValue.number(50.0, "kg")))));

        // Unit mismatches & unsupported NUMBER operator -> UNRESOLVED
        assertVerdict(EvidenceEvaluate.Verdict.UNRESOLVED,
                StructuredPredicateEvaluate.Input.of(numFacts,
                        new PredicateSpec("weight", Operator.LT, TypedValue.number(60.0, "lb"), null)));
        assertVerdict(EvidenceEvaluate.Verdict.UNRESOLVED,
                StructuredPredicateEvaluate.Input.of(numFacts,
                        new PredicateSpec("weight", Operator.LT, TypedValue.number(60.0, null), null)));
        assertVerdict(EvidenceEvaluate.Verdict.UNRESOLVED,
                StructuredPredicateEvaluate.Input.of(numFacts,
                        new PredicateSpec("count", Operator.CONTAINS, TypedValue.number(1.0, null), null)));

        // TEXT: EQ, NE, CONTAINS, IN; LT -> UNRESOLVED
        var textFacts = List.of(new Fact("status", TypedValue.text("Approved   Urgent")));
        assertVerdict(EvidenceEvaluate.Verdict.SUPPORTED, new StructuredPredicateEvaluate.Input(textFacts,
                new PredicateSpec("status", Operator.EQ, TypedValue.text("approved urgent"), null)));
        assertVerdict(EvidenceEvaluate.Verdict.SUPPORTED, new StructuredPredicateEvaluate.Input(textFacts,
                new PredicateSpec("status", Operator.CONTAINS, TypedValue.text("URGENT"), null)));
        assertVerdict(EvidenceEvaluate.Verdict.CONTRADICTED, new StructuredPredicateEvaluate.Input(textFacts,
                new PredicateSpec("status", Operator.NE, TypedValue.text("approved urgent"), null)));
        assertVerdict(EvidenceEvaluate.Verdict.SUPPORTED, new StructuredPredicateEvaluate.Input(textFacts,
                new PredicateSpec("status", Operator.IN, null,
                        List.of(TypedValue.text("rejected"), TypedValue.text("approved urgent")))));
        assertVerdict(EvidenceEvaluate.Verdict.UNRESOLVED, new StructuredPredicateEvaluate.Input(textFacts,
                new PredicateSpec("status", Operator.LT, TypedValue.text("z"), null)));

        // BOOLEAN: EQ, NE, IN; LT & CONTAINS -> UNRESOLVED
        var boolFacts = List.of(new Fact("active", TypedValue.bool(true)));
        assertVerdict(EvidenceEvaluate.Verdict.SUPPORTED, new StructuredPredicateEvaluate.Input(boolFacts,
                new PredicateSpec("active", Operator.EQ, TypedValue.bool(true), null)));
        assertVerdict(EvidenceEvaluate.Verdict.CONTRADICTED, new StructuredPredicateEvaluate.Input(boolFacts,
                new PredicateSpec("active", Operator.NE, TypedValue.bool(true), null)));
        assertVerdict(EvidenceEvaluate.Verdict.SUPPORTED, new StructuredPredicateEvaluate.Input(boolFacts,
                new PredicateSpec("active", Operator.IN, null, List.of(TypedValue.bool(false), TypedValue.bool(true)))));
        assertVerdict(EvidenceEvaluate.Verdict.UNRESOLVED, new StructuredPredicateEvaluate.Input(boolFacts,
                new PredicateSpec("active", Operator.CONTAINS, TypedValue.bool(true), null)));

        // TEMPORAL: LocalDate & Instant, granularity mismatch -> UNRESOLVED
        var timeFacts = List.of(
                new Fact("dueDate", TypedValue.temporal("2026-12-20")),
                new Fact("loggedAt", TypedValue.temporal("2026-12-20T12:00:00Z"))
        );
        assertVerdict(EvidenceEvaluate.Verdict.SUPPORTED, new StructuredPredicateEvaluate.Input(timeFacts,
                new PredicateSpec("dueDate", Operator.LE, TypedValue.temporal("2026-12-25"), null)));
        assertVerdict(EvidenceEvaluate.Verdict.CONTRADICTED, new StructuredPredicateEvaluate.Input(timeFacts,
                new PredicateSpec("dueDate", Operator.GT, TypedValue.temporal("2026-12-25"), null)));
        assertVerdict(EvidenceEvaluate.Verdict.SUPPORTED, new StructuredPredicateEvaluate.Input(timeFacts,
                new PredicateSpec("loggedAt", Operator.GT, TypedValue.temporal("2026-12-20T10:00:00Z"), null)));
        assertVerdict(EvidenceEvaluate.Verdict.UNRESOLVED, new StructuredPredicateEvaluate.Input(timeFacts,
                new PredicateSpec("dueDate", Operator.LT, TypedValue.temporal("2026-12-20T10:00:00Z"), null)));
        assertVerdict(EvidenceEvaluate.Verdict.UNRESOLVED, new StructuredPredicateEvaluate.Input(timeFacts,
                new PredicateSpec("dueDate", Operator.CONTAINS, TypedValue.temporal("2026-12-20"), null)));

        // Missing fact & kind mismatch -> UNRESOLVED
        assertVerdict(EvidenceEvaluate.Verdict.UNRESOLVED, new StructuredPredicateEvaluate.Input(timeFacts,
                new PredicateSpec("missing", Operator.EQ, TypedValue.text("x"), null)));
        assertVerdict(EvidenceEvaluate.Verdict.UNRESOLVED, new StructuredPredicateEvaluate.Input(timeFacts,
                new PredicateSpec("dueDate", Operator.EQ, TypedValue.text("2026-12-20"), null)));

        // TypedValue.parse checks
        assertEquals(TypedValue.number(42.5, "EUR"), TypedValue.parse("42.5 EUR", Kind.NUMBER, "USD"));
        assertEquals(TypedValue.number(42.5, "USD"), TypedValue.parse("42.5", Kind.NUMBER, "USD"));
        assertEquals(TypedValue.bool(true), TypedValue.parse("yes", Kind.BOOLEAN, null));
        assertEquals(TypedValue.temporal("2026-12-20"), TypedValue.parse("2026-12-20", Kind.TEMPORAL, null));
    }

    // -------------------------------------------------------------------------
    // 3. EvidenceEvaluate: ExtractAndEvaluateRoutine, OnnxNliJudge, StructuredThenNliRoutine
    // -------------------------------------------------------------------------

    @Test
    void evidenceEvaluateStructuredAndNliRoutingBehavior() {
        assertEquals(ExtractAndEvaluateRoutine.class, EvidenceEvaluate.fastest());
        assertEquals(ExtractAndEvaluateRoutine.class, EvidenceEvaluate.adaptive());

        String report = "Inspection log. maxLoad: 55 kg. Verified in bay 4.";
        var target = new Extract.ExtractionTarget("maxLoad", "Maximum load limit", null);

        var supportedClaim = new EvidenceEvaluate.Claim(
                "Max load is at most 60 kg.",
                new PredicateSpec("maxLoad", Operator.LE, TypedValue.number(60.0, "kg"), null),
                target);
        EvidenceEvaluate.Result supported = core.run(ExtractAndEvaluateRoutine.class,
                new EvidenceEvaluate.Input(report, supportedClaim)).await();
        assertEquals(EvidenceEvaluate.Verdict.SUPPORTED, supported.verdict());

        var contradictedClaim = new EvidenceEvaluate.Claim(
                "Max load is at least 70 kg.",
                new PredicateSpec("maxLoad", Operator.GE, TypedValue.number(70.0, "kg"), null),
                target);
        EvidenceEvaluate.Result contradicted = core.run(ExtractAndEvaluateRoutine.class,
                new EvidenceEvaluate.Input(report, contradictedClaim)).await();
        assertEquals(EvidenceEvaluate.Verdict.CONTRADICTED, contradicted.verdict());

        // Blank factKey / fieldName Dashboard trap -> UNRESOLVED
        var blankFactKeyClaim = new EvidenceEvaluate.Claim(
                "The bay is verified.",
                new PredicateSpec("   ", Operator.EQ, TypedValue.number(0.0, null), null),
                target);
        EvidenceEvaluate.Result blankKeyRes = core.run(ExtractAndEvaluateRoutine.class,
                new EvidenceEvaluate.Input(report, blankFactKeyClaim)).await();
        assertEquals(EvidenceEvaluate.Verdict.UNRESOLVED, blankKeyRes.verdict());

        var blankFieldClaim = new EvidenceEvaluate.Claim(
                "Max load is at most 60 kg.",
                new PredicateSpec("maxLoad", Operator.LE, TypedValue.number(60.0, "kg"), null),
                new Extract.ExtractionTarget("  ", "Maximum load limit", null));
        EvidenceEvaluate.Result blankFieldRes = core.run(ExtractAndEvaluateRoutine.class,
                new EvidenceEvaluate.Input(report, blankFieldClaim)).await();
        assertEquals(EvidenceEvaluate.Verdict.UNRESOLVED, blankFieldRes.verdict());

        // StructuredThenNliRoutine NEVER overrides ExtractAndEvaluateRoutine CONTRADICTED or UNRESOLVED
        // (even when OnnxNliJudge is unconfigured, it must return deterministic results without invoking NLI).
        assertEquals(EvidenceEvaluate.Verdict.SUPPORTED, core.run(StructuredThenNliRoutine.class,
                new EvidenceEvaluate.Input(report, supportedClaim)).<EvidenceEvaluate.Result>await().verdict());
        assertEquals(EvidenceEvaluate.Verdict.CONTRADICTED, core.run(StructuredThenNliRoutine.class,
                new EvidenceEvaluate.Input(report, contradictedClaim)).<EvidenceEvaluate.Result>await().verdict());
        assertEquals(EvidenceEvaluate.Verdict.UNRESOLVED, core.run(StructuredThenNliRoutine.class,
                new EvidenceEvaluate.Input(report, blankFieldClaim)).<EvidenceEvaluate.Result>await().verdict());

        // Unstructured claims (null structuredPredicate or blank factKey) route to OnnxNliJudge.
        var unstructuredNullPred = new EvidenceEvaluate.Claim("Inspection occurred in bay 4.", null, null);
        if (!OnnxNliJudge.isConfigured()) {
            assertEquals(ExtractAndEvaluateRoutine.class, EvidenceEvaluate.best());
            assertEquals(ExtractAndEvaluateRoutine.class, EvidenceEvaluate.adaptive(core));
            assertThrows(IllegalStateException.class, () -> core.run(OnnxNliJudge.class,
                    new EvidenceEvaluate.Input(report, unstructuredNullPred)).await());
            assertThrows(IllegalStateException.class, () -> core.run(StructuredThenNliRoutine.class,
                    new EvidenceEvaluate.Input(report, unstructuredNullPred)).await());
            assertThrows(IllegalStateException.class, () -> core.run(StructuredThenNliRoutine.class,
                    new EvidenceEvaluate.Input(report, blankFactKeyClaim)).await());
        } else {
            assertEquals(StructuredThenNliRoutine.class, EvidenceEvaluate.best());
            assertEquals(
                    OnnxNliJudge.isAdaptiveCandidate(core)
                            ? StructuredThenNliRoutine.class
                            : ExtractAndEvaluateRoutine.class,
                    EvidenceEvaluate.adaptive(core));
            EvidenceEvaluate.Result nliRes = core.run(StructuredThenNliRoutine.class,
                    new EvidenceEvaluate.Input(report, unstructuredNullPred)).await();
            assertNotNull(nliRes.verdict());
        }
    }

    // -------------------------------------------------------------------------
    // 4. Discovery, Wire Protocol, RoutineCompiler & Playground Comparisons
    // -------------------------------------------------------------------------

    @Test
    void coreDiscoveryIncludesAllRedirectedTypesAndExcludesLegacyTypes() {
        var families = core.getFamilies();
        var ops = core.getOperations();

        for (Class<?> family : List.of(
                TextSimilarity.class,
                Rank.class, PreparedRank.class, OptionResolve.class,
                Classify.class, PreparedClassify.class,
                Cluster.class, PairAssignment.class,
                Extract.class, EvidenceEvaluate.class)) {
            assertTrue(families.containsKey(family.getName()), "Missing family: " + family.getName());
        }

        for (Class<?> op : List.of(
                LexicalIndexPrepare.class, OnnxVectorPrepare.class, NaiveBayesFit.class,
                VectorCentroidFit.class, NumericBaselineFit.class,
                ExactNormalizedSimilarity.class, EditDistanceSimilarity.class, LexicalSimilarity.class,
                EmbeddingTextSimilarityRoutine.class, VectorSimilarity.class,
                DescriptiveStats.class, BaselineDeviation.class, LinearTrend.class, LineDiff.class,
                DocumentTextExtract.class, OcrRecognize.class, SpeechRecognize.class, DocumentRecognizeRoutine.class,
                LexicalRank.class, FuzzyRankRoutine.class, VectorRankRoutine.class, HybridRankRoutine.class,
                PreparedLexicalRank.class, PreparedVectorRankRoutine.class, PreparedHybridRankRoutine.class,
                ExactAliasResolve.class, SimilarityOptionResolveRoutine.class, CascadeOptionResolveRoutine.class,
                NearestExampleClassifyRoutine.class, InlineNaiveBayesClassify.class,
                RuleClassify.class, FittedNaiveBayesClassify.class, CentroidClassifyRoutine.class,
                ExactGroup.class, SimilarityGraphClusterRoutine.class, VectorKMeansCluster.class,
                ExactKeyMatch.class, GreedyWeightedMatch.class, WeightedMatch.class,
                SimilarityAssignmentRoutine.class, VectorSimilarityAssignmentRoutine.class,
                PatternExtract.class, LocateAndExtractRoutine.class, OnnxQaExtract.class,
                StructuredPredicateEvaluate.class, ExtractAndEvaluateRoutine.class,
                OnnxNliJudge.class, StructuredThenNliRoutine.class)) {
            assertTrue(ops.containsKey(op.getName()), "Missing operation: " + op.getName());
        }

        for (String legacy : List.of(
                "escoria.families.TextMatch",
                "escoria.families.TextRank",
                "escoria.families.TextClassify",
                "escoria.families.TextExtract",
                "escoria.families.EvidenceJudge",
                "escoria.families.TextSummarize",
                "escoria.operations.evidence.ExplicitEvidenceJudge",
                "escoria.operations.extraction.LabeledFieldExtract",
                "escoria.operations.storage.NoteStore",
                "escoria.operations.reference.ExactOptionResolve",
                "escoria.operations.reference.OneEditOptionResolve")) {
            assertFalse(families.containsKey(legacy), "Legacy family still discovered: " + legacy);
            assertFalse(ops.containsKey(legacy), "Legacy operation still discovered: " + legacy);
        }
    }

    @Test
    void coreEndpointsAndCoreClientRoundTripRedirectedPayloads() throws Exception {
        var endpoints = new CoreEndpoints(core);
        Response opsResp = endpoints.handle(new Request("getOperations", null));
        assertNull(opsResp.error());
        OperationDTO[] discoveredOps = JSON.treeToValue(opsResp.result(), OperationDTO[].class);
        assertTrue(discoveredOps.length >= 40);
        for (OperationDTO op : discoveredOps) {
            assertTrue(isDashboardSupported(op.inputType()),
                    "Unsupported Dashboard input type for " + op.className() + ": " + op.inputType());
        }

        Response famResp = endpoints.handle(new Request("getFamilies", null));
        assertNull(famResp.error());
        FamilyDTO[] discoveredFamilies = JSON.treeToValue(famResp.result(), FamilyDTO[].class);
        assertTrue(discoveredFamilies.length >= 10);

        // Live CoreClient loopback TCP round-trip for float[], TypedValue/PredicateSpec, Extract, EvidenceEvaluate
        var client = new CoreClient();
        client.connect(core.getSocketPath());
        try {
            UUID vecRunId = client.run(VectorSimilarity.class.getName(),
                    new VectorSimilarity.Input(new float[]{1f, 0f}, new float[]{0f, 1f}), "test");
            RunDTO vecDto = awaitRun(client, vecRunId);
            assertNull(vecDto.exception());
            VectorSimilarity.Result vecOut = JSON.treeToValue(vecDto.output(), VectorSimilarity.Result.class);
            assertEquals(0.0, vecOut.score(), 1e-9);

            UUID predRunId = client.run(StructuredPredicateEvaluate.class.getName(),
                    StructuredPredicateEvaluate.Input.of(
                            Map.of("load", TypedValue.number(55.0, "kg")),
                            new PredicateSpec("load", Operator.LE, TypedValue.number(60.0, "kg"), null)),
                    "test");
            RunDTO predDto = awaitRun(client, predRunId);
            assertNull(predDto.exception());
            StructuredPredicateEvaluate.Result predOut = JSON.treeToValue(
                    predDto.output(), StructuredPredicateEvaluate.Result.class);
            assertEquals(EvidenceEvaluate.Verdict.SUPPORTED, predOut.verdict());

            UUID extRunId = client.run(LocateAndExtractRoutine.class.getName(),
                    new Extract.Input("maxLoad: 55 kg",
                            new Extract.ExtractionTarget("maxLoad", "Load", null)),
                    "test");
            RunDTO extDto = awaitRun(client, extRunId);
            assertNull(extDto.exception());
            Extract.Result extOut = JSON.treeToValue(extDto.output(), Extract.Result.class);
            assertTrue(extOut.found());
            assertEquals("55 kg", extOut.value());

            UUID evalRunId = client.run(ExtractAndEvaluateRoutine.class.getName(),
                    new EvidenceEvaluate.Input("maxLoad: 55 kg",
                            new EvidenceEvaluate.Claim("Load <= 60 kg",
                                    new PredicateSpec("maxLoad", Operator.LE, TypedValue.number(60.0, "kg"), null),
                                    new Extract.ExtractionTarget("maxLoad", "Load", null))),
                    "test");
            RunDTO evalDto = awaitRun(client, evalRunId);
            assertNull(evalDto.exception());
            EvidenceEvaluate.Result evalOut = JSON.treeToValue(evalDto.output(), EvidenceEvaluate.Result.class);
            assertEquals(EvidenceEvaluate.Verdict.SUPPORTED, evalOut.verdict());
        } finally {
            client.disconnect();
        }
    }

    @Test
    void routineCompilerCompilesAndDiscoversCustomRoutineImplementingRedirectedFamily() throws Exception {
        String className = "escoria.custom.CustomExtractTestRoutine_"
                + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        Path classFile = ApplicationPaths.CLASSES.resolve(className.replace('.', '/') + ".class");
        try {
            var source = new RoutineSource(
                    className,
                    "Custom Extract Test",
                    "Delegates extraction to PatternExtract using a shared instance.",
                    Extract.class.getName(),
                    null,
                    null,
                    false,
                    List.of(
                            "escoria.families.Extract",
                            "escoria.operations.extraction.PatternExtract"
                    ),
                    List.of("PatternExtract extractor"),
                    "return core.run(extractor, input).await();"
            );
            core.getDatabase().saveRoutine(source).join();
            RoutineSource persisted = core.getDatabase().getRoutine(className);
            assertNotNull(persisted);
            assertEquals("Custom Extract Test", persisted.title());
            assertEquals("Delegates extraction to PatternExtract using a shared instance.", persisted.description());
            assertEquals(List.of("PatternExtract extractor"), persisted.sharedOperations());
            CompilationResult compiled = core.getRoutineCompiler().compile(source);
            assertTrue(compiled.successful(), "Compilation failed: " + compiled.diagnostics());
            assertTrue(Files.isRegularFile(classFile));

            // Restart Core so startup discovery loads the compiled Routine from ApplicationPaths.CLASSES.
            core.stop();
            core = new Core(ApplicationPaths.ROOT);
            core.start();

            assertTrue(core.getOperations().containsKey(className));
            var client = new CoreClient();
            client.connect(core.getSocketPath());
            try {
                var discovered = client.getOperations().stream()
                        .filter(op -> op.className().equals(className))
                        .findFirst().orElseThrow();
                assertTrue(discovered.families().contains(Extract.class.getName()));

                UUID runId = client.run(className,
                        new Extract.Input("deadline: 2026-12-31",
                                new Extract.ExtractionTarget("deadline", "Due date", null)),
                        "test");
                RunDTO dto = awaitRun(client, runId);
                assertNull(dto.exception());
                Extract.Result result = JSON.treeToValue(dto.output(), Extract.Result.class);
                assertTrue(result.found());
                assertEquals("2026-12-31", result.value());
            } finally {
                client.disconnect();
            }
        } finally {
            Files.deleteIfExists(classFile);
            core.stop();
            core = new Core(ApplicationPaths.ROOT);
            core.start();
        }
    }

    @Test
    void readsSystemResourcesThroughTheCoreProtocol() throws IOException {
        var client = new CoreClient();
        try {
            client.connect(core.getSocketPath());
            var resources = client.getSystemResources();
            assertEquals(core.getSystemResources().installed(), resources.installed());
            assertTrue(resources.installed().logicalProcessors() > 0);
            assertEquals(ApplicationPaths.ROOT.toAbsolutePath().normalize().toString(),
                resources.available().disk().path());
            assertNotNull(resources.available().disk().usableBytes());
            assertNotNull(resources.gpus());
        } finally {
            client.disconnect();
        }
    }

    @Test
    void shutdownCancelsOwnerQuestionsAndClosesAdmission() throws Exception {
        var runningCore = core;
        var client = new CoreClient();
        var answered = new FutureTask<>(() -> runningCore.askOwner("Reconnect check"));
        var waiter = Thread.ofVirtual().start(answered);
        Thread pending = null;
        Thread late = null;
        boolean stopped = false;
        try {
            client.connect(core.getSocketPath());
            UUID reconnectQuestion = awaitQuestion(client, "Reconnect check");
            client.disconnect();
            client.connect(core.getSocketPath());
            client.respondNotification(reconnectQuestion, "answer");
            assertEquals("answer", answered.get(3, TimeUnit.SECONDS));

            var duringStop = new FutureTask<>(() -> runningCore.askOwner("Pending at shutdown"));
            pending = Thread.ofVirtual().start(duringStop);
            awaitQuestion(client, "Pending at shutdown");
            client.disconnect();
            core.stop();
            stopped = true;
            var cancelled = assertThrows(ExecutionException.class, () -> duringStop.get(3, TimeUnit.SECONDS));
            assertInstanceOf(CancellationException.class, cancelled.getCause());

            var afterStop = new FutureTask<>(() -> runningCore.askOwner("Late question"));
            late = Thread.ofVirtual().start(afterStop);
            var rejected = assertThrows(ExecutionException.class, () -> afterStop.get(3, TimeUnit.SECONDS));
            assertInstanceOf(CancellationException.class, rejected.getCause());
        } finally {
            client.disconnect();
            waiter.interrupt();
            if (pending != null) pending.interrupt();
            if (late != null) late.interrupt();
            if (stopped) {
                core = new Core(ApplicationPaths.ROOT);
                core.start();
            }
        }
    }

    private static UUID awaitQuestion(CoreClient client, String message) throws IOException, InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (System.nanoTime() < deadline) {
            for (var notification : client.getNotifications()) {
                if (notification.message().equals(message)) return notification.id();
            }
            Thread.sleep(25);
        }
        throw new AssertionError("Owner question did not appear: " + message);
    }

    @Test
    void routineEditsActivateOnRestartAndDeletionPreservesRuns() throws Exception {
        String className = "escoria.custom.DeleteTestRoutine_" + UUID.randomUUID().toString().replace("-", "");
        String neighbor = className + "$Separate";
        String stringType = String.class.getName();
        var source = new RoutineSource(className, "Delete test", "", null, stringType, stringType,
            false, List.of(), List.of(), """
                class OldBase {}
                class OldHelper extends OldBase {}
                class Helper {
                    String format() { return "[" + input + "]"; }
                }
                return new Helper().format();
                """);
        var replacement = new RoutineSource(className, "Delete test", "", null, stringType, stringType,
            false, List.of(), List.of(), """
                class Helper {
                    String revisedFormat() { return "{" + input + "}"; }
                }
                return new Helper().revisedFormat();
                """);
        var invalidDraft = new RoutineSource(className, "Delete test", "", null, stringType, stringType,
            false, List.of(), List.of(), "return missingName;");
        var separate = new RoutineSource(neighbor, "Separate Routine", "", null, stringType, stringType,
            false, List.of(), List.of(), "return input;");
        Path classFile = ApplicationPaths.CLASSES.resolve(className.replace('.', '/') + ".class");
        Path helperFile = classFile.resolveSibling(classFile.getFileName().toString().replace(".class", "$1Helper.class"));
        Path separateFile = ApplicationPaths.CLASSES.resolve(neighbor.replace('.', '/') + ".class");
        Path oldBaseFile = classFile.resolveSibling(classFile.getFileName().toString().replace(".class", "$1OldBase.class"));
        Path oldHelperFile = classFile.resolveSibling(classFile.getFileName().toString().replace(".class", "$1OldHelper.class"));
        trackedArtifacts.addAll(List.of(classFile, helperFile, oldBaseFile, oldHelperFile, separateFile));

        var client = new CoreClient();
        try {
            client.connect(core.getSocketPath());
            assertTrue(client.compileRoutine(source).successful());
            assertTrue(client.compileRoutine(separate).successful());
            assertTrue(Files.isRegularFile(helperFile));
        } finally {
            client.disconnect();
        }

        core.stop();
        core = new Core(ApplicationPaths.ROOT);
        core.start();
        UUID originalRunId;
        try {
            client.connect(core.getSocketPath());
            assertTrue(core.getOperations().containsKey(className));
            assertTrue(client.compileRoutine(replacement).successful());

            // The original outer class has been discovered, but its local helper has not been used.
            originalRunId = client.run(className, "test", "test");
            var originalRun = awaitRun(client, originalRunId);
            assertNull(originalRun.exception());
            assertEquals("[test]", originalRun.output().asString());

            assertFalse(client.compileRoutine(invalidDraft).successful());
            assertEquals(invalidDraft, client.getRoutines().stream()
                .filter(routine -> routine.className().equals(className)).findFirst().orElseThrow());
        } finally {
            client.disconnect();
        }

        core.stop();
        core = new Core(ApplicationPaths.ROOT);
        core.start();
        // A leftover class from the superseded revision no longer has all of its dependencies.
        assertTrue(Files.isRegularFile(oldHelperFile));
        Files.delete(oldBaseFile);
        UUID runId;
        try {
            client.connect(core.getSocketPath());
            assertTrue(core.getOperations().containsKey(className));
            assertEquals(invalidDraft, client.getRoutines().stream()
                .filter(routine -> routine.className().equals(className)).findFirst().orElseThrow());
            client.deleteRoutine(className);
            client.deleteRoutine(className);
            assertTrue(client.getRoutines().stream().noneMatch(routine -> routine.className().equals(className)));
            assertFalse(Files.exists(classFile));
            assertFalse(Files.exists(helperFile));
            assertFalse(Files.exists(oldHelperFile));
            assertTrue(Files.isRegularFile(separateFile));

            // A previously loaded Routine can still use its nested code in the current Core.
            runId = client.run(className, "test", "test");
            var revisedRun = awaitRun(client, runId);
            assertNull(revisedRun.exception());
            assertEquals("{test}", revisedRun.output().asString());
        } finally {
            client.disconnect();
        }

        core.stop();
        core = new Core(ApplicationPaths.ROOT);
        core.start();
        try {
            client.connect(core.getSocketPath());
            assertFalse(core.getOperations().containsKey(className));
            assertTrue(core.getOperations().containsKey(neighbor));
            assertEquals("[test]", client.getRun(originalRunId).output().asString());
            assertEquals("{test}", client.getRun(runId).output().asString());
            client.deleteRoutine(neighbor);
        } finally {
            client.disconnect();
        }
    }

    @Test
    void playgroundWorkflowsColdVsPreparedAndFourConsumerRepresentationReuse() throws IOException {
        // (a) Cold inline vs prepared once + queried N times (Rank vs PreparedRank, Classify vs PreparedClassify)
        var docs = List.of("invoice overdue notice", "kernel panic log", "quarterly budget summary");
        String lexCol = uniqueName("pg-lex", LexicalIndexPrepare.KIND);
        core.run(LexicalIndexPrepare.class, new LexicalIndexPrepare.Input(lexCol, docs)).await();
        Rank.Result coldRank = core.run(LexicalRank.class, new Rank.Input("invoice overdue", docs, 2)).await();
        PreparedRank.Result prepRank = core.run(PreparedLexicalRank.class,
                new PreparedRank.Input("invoice overdue", lexCol, 2)).await();
        assertEquals(coldRank.matches(), prepRank.matches());

        var examples = List.of(
                new NaiveBayesFit.LabeledText("invoice overdue", "finance"),
                new NaiveBayesFit.LabeledText("kernel panic", "engineering")
        );
        String nbModel = uniqueName("pg-nb", NaiveBayesFit.KIND);
        core.run(NaiveBayesFit.class, new NaiveBayesFit.Input(nbModel, examples)).await();
        Classify.Result coldCls = core.run(InlineNaiveBayesClassify.class,
                new Classify.Input("invoice", examples)).await();
        PreparedClassify.Result prepCls = core.run(FittedNaiveBayesClassify.class,
                new PreparedClassify.Input("invoice", nbModel)).await();
        assertEquals(coldCls.label(), prepCls.label());
        assertEquals(coldCls.score(), prepCls.score(), 1e-12);

        // (b) Single OnnxVectorPrepare.Vectors artifact reused across all 4 downstream consumers
        String vecCol = uniqueName("pg-vec", OnnxVectorPrepare.KIND);
        String queryCol = uniqueName("pg-qvec", OnnxVectorPrepare.KIND);
        String centroidModel = uniqueName("pg-cent", VectorCentroidFit.KIND);
        String modelId = "shared-rep-model";
        var store = new ComputationalStateStore();
        var items = List.of("fin-1", "fin-2", "eng-1", "eng-2");
        float[][] vectors = {
                {1.0f, 0.0f, 0.0f},
                {0.96f, 0.28f, 0.0f},
                {0.0f, 1.0f, 0.0f},
                {0.28f, 0.96f, 0.0f}
        };
        store.save(OnnxVectorPrepare.KIND, vecCol,
                new ComputationalStateStore.Metadata(OnnxVectorPrepare.FORMAT, modelId, 3),
                new OnnxVectorPrepare.Vectors(items, OnnxVectorPrepare.Role.PASSAGE, vectors));
        store.save(OnnxVectorPrepare.KIND, queryCol,
                new ComputationalStateStore.Metadata(OnnxVectorPrepare.FORMAT, modelId, 3),
                new OnnxVectorPrepare.Vectors(List.of("q-fin", "q-eng"), OnnxVectorPrepare.Role.QUERY,
                        new float[][]{{1.0f, 0.0f, 0.0f}, {0.0f, 1.0f, 0.0f}}));

        // Consumer 1: PreparedVectorRankRoutine
        PreparedRank.Result rankOut = PreparedVectorRankRoutine.rankWithVector(
                core, new float[]{1.0f, 0.0f, 0.0f}, modelId, vecCol, 2);
        assertEquals(0, rankOut.matches().get(0).index());

        // Consumer 2: VectorCentroidFit + CentroidClassifyRoutine
        core.run(VectorCentroidFit.class,
                new VectorCentroidFit.Input(centroidModel, vecCol, List.of("finance", "finance", "engineering", "engineering")))
                .await();
        PreparedClassify.Result centOut = CentroidClassifyRoutine.classifyWithVector(
                core, new float[]{0.0f, 1.0f, 0.0f}, modelId, centroidModel);
        assertEquals("engineering", centOut.label());

        // Consumer 3: VectorKMeansCluster
        Cluster.Result clusterOut = core.run(VectorKMeansCluster.class,
                new VectorKMeansCluster.Input(vecCol, 2)).await();
        assertEquals(2, clusterOut.groups().size());

        // Consumer 4: VectorSimilarityAssignmentRoutine
        PairAssignment.Result assignOut = core.run(VectorSimilarityAssignmentRoutine.class,
                new VectorSimilarityAssignmentRoutine.Input(vecCol, queryCol, 0.5)).await();
        assertEquals(2, assignOut.matches().size());
    }

    @Test
    void playgroundEngineeredRoutinesVsOptionalOnnxModels() {
        Assumptions.assumeTrue(OnnxQaExtract.isConfigured() && OnnxNliJudge.isConfigured());
        String text = "Delivery date: 2026-12-20. The package arrived intact.";
        var target = new Extract.ExtractionTarget("deliveryDate", "When is the delivery date?", null);

        Extract.Result routineExt = core.run(LocateAndExtractRoutine.class, new Extract.Input(text, target)).await();
        Extract.Result modelExt = core.run(OnnxQaExtract.class, new Extract.Input(text, target)).await();
        assertTrue(routineExt.found());
        assertTrue(modelExt.found());

        var claim = new EvidenceEvaluate.Claim(
                "The delivery date is 2026-12-20.",
                new PredicateSpec("deliveryDate", Operator.EQ, TypedValue.temporal("2026-12-20"), null),
                target);
        EvidenceEvaluate.Result routineEval = core.run(ExtractAndEvaluateRoutine.class,
                new EvidenceEvaluate.Input(text, claim)).await();
        EvidenceEvaluate.Result modelEval = core.run(OnnxNliJudge.class,
                new EvidenceEvaluate.Input(text, claim)).await();
        assertEquals(EvidenceEvaluate.Verdict.SUPPORTED, routineEval.verdict());
        assertNotNull(modelEval.verdict());
    }

    private static void assertVerdict(EvidenceEvaluate.Verdict expected, StructuredPredicateEvaluate.Input input) {
        StructuredPredicateEvaluate.Result res = core.run(StructuredPredicateEvaluate.class, input).await();
        assertEquals(expected, res.verdict(), () -> "Explanation: " + res.explanation());
    }

    private static boolean isDashboardSupported(TypeDTO type) {
        if (type == null) {
            return false;
        }
        if (type.fields() != null) {
            return type.fields().stream().allMatch(f -> isDashboardSupported(f.type()));
        }
        if (type.elementType() != null) {
            return isDashboardSupported(type.elementType());
        }
        if (type.enumValues() != null) {
            return true;
        }
        return DASHBOARD_SCALARS.contains(type.name());
    }

    private static RunDTO awaitRun(CoreClient client, UUID runId) throws IOException, InterruptedException {
        for (int i = 0; i < 100; i++) {
            RunDTO dto = client.getRun(runId);
            if (dto != null && dto.finishedAt() != null) {
                return dto;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("Run did not finish in time: " + runId);
    }
}
