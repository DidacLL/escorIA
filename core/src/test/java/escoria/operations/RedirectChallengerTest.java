package escoria.operations;

import escoria.core.Core;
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
import escoria.operations.evidence.OnnxNliJudge;
import escoria.operations.evidence.StructuredPredicateEvaluate;
import escoria.operations.extraction.PatternExtract;
import escoria.operations.matching.ExactKeyMatch;
import escoria.operations.matching.GreedyWeightedMatch;
import escoria.operations.matching.WeightedMatch;
import escoria.routines.ranking.FuzzyRankRoutine;
import escoria.operations.ranking.LexicalIndexPrepare;
import escoria.operations.ranking.LexicalRank;
import escoria.operations.ranking.OnnxVectorPrepare;
import escoria.operations.ranking.PreparedLexicalRank;
import escoria.routines.ranking.PreparedVectorRankRoutine;
import escoria.operations.reference.ExactAliasResolve;
import escoria.routines.reference.SimilarityOptionResolveRoutine;
import escoria.operations.similarity.EditDistanceSimilarity;
import escoria.operations.similarity.ExactNormalizedSimilarity;
import escoria.operations.similarity.LexicalSimilarity;
import escoria.protocol.ApplicationPaths;
import escoria.routines.reference.CascadeOptionResolveRoutine;
import escoria.routines.document.DocumentRecognizeRoutine;
import escoria.routines.evidence.ExtractAndEvaluateRoutine;
import escoria.routines.extraction.LocateAndExtractRoutine;
import escoria.routines.ranking.PreparedHybridRankRoutine;
import escoria.routines.matching.SimilarityAssignmentRoutine;
import escoria.routines.evidence.StructuredThenNliRoutine;
import escoria.routines.matching.VectorSimilarityAssignmentRoutine;
import escoria.toolkit.ComputationalStateStore;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.regex.PatternSyntaxException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RedirectChallengerTest {

    private static Path ownedRoot;
    private static Core core;

    private final List<Path> trackedArtifacts = new ArrayList<>();

    @BeforeAll
    static void startCore() throws IOException {
        if (System.getProperty("escoria.root") == null) {
            ownedRoot = Files.createTempDirectory("escoria-challenger-test-");
            System.setProperty("escoria.root", ownedRoot.toString());
        }
        core = new Core(ApplicationPaths.ROOT, 0);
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
        if (ownedRoot != null && Files.exists(ownedRoot) && ApplicationPaths.ROOT.equals(ownedRoot)) {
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

    private void saveVectors(String collectionName, List<String> items, OnnxVectorPrepare.Role role,
                             String modelId, float[][] vectors) throws IOException {
        new ComputationalStateStore().save(
            OnnxVectorPrepare.KIND,
            collectionName,
            new ComputationalStateStore.Metadata(OnnxVectorPrepare.FORMAT, modelId, vectors[0].length),
            new OnnxVectorPrepare.Vectors(items, role, vectors)
        );
    }

    // -------------------------------------------------------------------------
    // 1. Boundary & Adversarial Inputs
    // -------------------------------------------------------------------------

    @Test
    void textSimilarityBoundaryUnicodeAndSurrogates() {
        List<Class<? extends Operation<TextSimilarity.Input, TextSimilarity.Result>>> impls = List.of(
            ExactNormalizedSimilarity.class,
            EditDistanceSimilarity.class,
            LexicalSimilarity.class
        );

        for (var impl : impls) {
            // Null, empty, blank, NBSP/tab/newline whitespace
            double nullNull = core.run(impl, new TextSimilarity.Input(null, null)).<TextSimilarity.Result>await().score();
            double blankEmpty = core.run(impl, new TextSimilarity.Input(" \t\n\u00A0 ", "")).<TextSimilarity.Result>await().score();
            double nullText = core.run(impl, new TextSimilarity.Input(null, "alpha")).<TextSimilarity.Result>await().score();
            assertEquals(1.0, nullNull, 1e-12, impl.getSimpleName());
            assertEquals(1.0, blankEmpty, 1e-12, impl.getSimpleName());
            assertEquals(0.0, nullText, 1e-12, impl.getSimpleName());

            // Unicode NFC vs NFD diacritics
            double diacriticScore = core.run(impl, new TextSimilarity.Input("café", "cafe\u0301")).<TextSimilarity.Result>await().score();
            assertEquals(1.0, diacriticScore, 1e-12, impl.getSimpleName());

            // Surrogate-pair emoji strings
            double sameEmoji = core.run(impl, new TextSimilarity.Input("😀🎉", "😀🎉")).<TextSimilarity.Result>await().score();
            double diffEmoji = core.run(impl, new TextSimilarity.Input("😀🎉", "😀🎊")).<TextSimilarity.Result>await().score();
            assertEquals(1.0, sameEmoji, 1e-12, impl.getSimpleName());
            assertTrue(Double.isFinite(diffEmoji) && diffEmoji >= 0.0 && diffEmoji <= 1.0,
                impl.getSimpleName() + " diffEmoji=" + diffEmoji);
        }

        // Punctuation-only distinct texts: LexicalSimilarity has empty token sets -> 0.0
        assertEquals(0.0, core.run(LexicalSimilarity.class,
            new TextSimilarity.Input("!!!", "???")).<TextSimilarity.Result>await().score(), 1e-12);
        assertEquals(0.0, core.run(ExactNormalizedSimilarity.class,
            new TextSimilarity.Input("!!!", "???")).<TextSimilarity.Result>await().score(), 1e-12);
    }

    @Test
    void rankAndPreparedRankBoundaryInputs() throws IOException {
        for (var impl : List.of(LexicalRank.class, FuzzyRankRoutine.class)) {
            assertTrue(core.run(impl, new Rank.Input("query", List.of(), 5)).<Rank.Result>await().matches().isEmpty());

            var candidates = List.of("   ", "café", "cafe\u0301", "😀 alpha", "🎊 beta");
            Rank.Result all = core.run(impl, new Rank.Input("cafe", candidates, 0)).await();
            assertEquals(candidates.size(), all.matches().size());
            Rank.Result negTopK = core.run(impl, new Rank.Input("cafe", candidates, -3)).await();
            assertEquals(candidates.size(), negTopK.matches().size());
            Rank.Result overTopK = core.run(impl, new Rank.Input("cafe", candidates, 99)).await();
            assertEquals(candidates.size(), overTopK.matches().size());

            // Blank query still returns finite scores without throwing
            Rank.Result blankQuery = core.run(impl, new Rank.Input(" \t\n", candidates, 2)).await();
            assertEquals(2, blankQuery.matches().size());
            for (var m : blankQuery.matches()) {
                assertTrue(Double.isFinite(m.score()));
            }
        }

        // Null query / null candidates rejected
        assertThrows(NullPointerException.class, () -> new Rank.Input(null, List.of("a"), 1));
        assertThrows(NullPointerException.class, () -> new Rank.Input("q", null, 1));

        // PreparedLexicalRank on empty collection
        String emptyCol = uniqueName("empty-lex", LexicalIndexPrepare.KIND);
        core.run(LexicalIndexPrepare.class, new LexicalIndexPrepare.Input(emptyCol, List.of())).await();
        assertTrue(core.run(PreparedLexicalRank.class,
            new PreparedRank.Input("q", emptyCol, 5)).<PreparedRank.Result>await().matches().isEmpty());

        // PreparedVectorRankRoutine & PreparedHybridRankRoutine reject zero-dim queryVector and QUERY-role collection
        String queryCol = uniqueName("query-vec", OnnxVectorPrepare.KIND);
        saveVectors(queryCol, List.of("a"), OnnxVectorPrepare.Role.QUERY, "test-model", new float[][] {{1f, 0f}});
        assertThrows(IllegalArgumentException.class, () ->
            PreparedVectorRankRoutine.rankWithVector(core, new float[0], null, queryCol, 1));
        assertThrows(IllegalArgumentException.class, () ->
            PreparedVectorRankRoutine.rankWithVector(core, new float[] {1f, 0f}, null, queryCol, 1));
    }

    @Test
    void optionResolveBoundaryAndUnicode() {
        List<Class<? extends Operation<OptionResolve.Input, OptionResolve.Result>>> impls = List.of(
            ExactAliasResolve.class,
            SimilarityOptionResolveRoutine.class,
            CascadeOptionResolveRoutine.class
        );

        var options = List.of(
            new OptionResolve.Option("id1", "Café Crème", List.of("espresso 😀", "")),
            new OptionResolve.Option("id2", "Matcha Tea", null),
            new OptionResolve.Option("id3", "   ", List.of("green tea"))
        );

        for (var impl : impls) {
            assertThrows(NullPointerException.class, () -> core.run(impl, null).await());
            assertEquals(OptionResolve.Status.UNRESOLVED,
                core.run(impl, new OptionResolve.Input(null, options)).<OptionResolve.Result>await().status());
            assertEquals(OptionResolve.Status.UNRESOLVED,
                core.run(impl, new OptionResolve.Input("   \t\n", options)).<OptionResolve.Result>await().status());
            assertEquals(OptionResolve.Status.UNRESOLVED,
                core.run(impl, new OptionResolve.Input("Café Crème", null)).<OptionResolve.Result>await().status());
            assertEquals(OptionResolve.Status.UNRESOLVED,
                core.run(impl, new OptionResolve.Input("Café Crème", List.of())).<OptionResolve.Result>await().status());

            // Emoji alias exact match
            OptionResolve.Result emojiRes = core.run(impl, new OptionResolve.Input("  ESPRESSO  😀 ", options)).await();
            assertEquals(OptionResolve.Status.SELECTED, emojiRes.status());
            assertEquals("id1", emojiRes.optionId());
        }

        // Diacritic stripped match: ExactAliasResolve uses NFC (UNRESOLVED), CascadeOptionResolveRoutine resolves via SimilarityOptionResolveRoutine
        assertEquals(OptionResolve.Status.UNRESOLVED,
            core.run(ExactAliasResolve.class, new OptionResolve.Input("Cafe Creme", options))
                .<OptionResolve.Result>await().status());
        OptionResolve.Result cascaded = core.run(CascadeOptionResolveRoutine.class,
            new OptionResolve.Input("Cafe Creme", options)).await();
        assertEquals(OptionResolve.Status.SELECTED, cascaded.status());
        assertEquals("id1", cascaded.optionId());

        // Ambiguous exact match short-circuits in CascadeOptionResolveRoutine
        var tiedOptions = List.of(
            new OptionResolve.Option("a", "Alpha", List.of()),
            new OptionResolve.Option("b", "alpha", List.of())
        );
        OptionResolve.Result ambig = core.run(CascadeOptionResolveRoutine.class,
            new OptionResolve.Input("ALPHA", tiedOptions)).await();
        assertEquals(OptionResolve.Status.AMBIGUOUS, ambig.status());
        assertEquals(List.of("a", "b"), ambig.ambiguousIds());
    }

    @Test
    void classifyAndPreparedClassifyBoundaries() throws IOException {
        for (var impl : List.of(NearestExampleClassifyRoutine.class, InlineNaiveBayesClassify.class)) {
            assertTrue(core.run(impl, new Classify.Input("hello", List.of())).<Classify.Result>await().abstained());
            assertTrue(core.run(impl, new Classify.Input("hello", null)).<Classify.Result>await().abstained());

            var validExamples = List.of(
                new NaiveBayesFit.LabeledText("café espresso 😀", "drink"),
                new NaiveBayesFit.LabeledText("hammer wrench", "tool")
            );
            assertTrue(core.run(impl, new Classify.Input(null, validExamples)).<Classify.Result>await().abstained());
            assertTrue(core.run(impl, new Classify.Input("  \t ", validExamples)).<Classify.Result>await().abstained());
            // All-OOV text abstains
            assertTrue(core.run(impl, new Classify.Input("zzzzz qqqqq", validExamples)).<Classify.Result>await().abstained());
            // Unicode diacritics match
            Classify.Result res = core.run(impl, new Classify.Input("cafe\u0301", validExamples)).await();
            assertFalse(res.abstained());
            assertEquals("drink", res.label());
            assertTrue(res.score() > 0.0 && res.score() <= 1.0);
        }

        // Punctuation-only corpus (vocabularySize == 0): InlineNaiveBayesClassify always abstains;
        // NearestExampleClassifyRoutine matches identical normalized punctuation ("!!!") via LexicalSimilarity=1.0, abstains on non-matching ("...")
        var punctExamples = List.of(
            new NaiveBayesFit.LabeledText("!!!", "a"),
            new NaiveBayesFit.LabeledText("???", "b")
        );
        assertTrue(core.run(InlineNaiveBayesClassify.class,
            new Classify.Input("hello", punctExamples)).<Classify.Result>await().abstained());
        Classify.Result nearestExactPunct = core.run(NearestExampleClassifyRoutine.class,
            new Classify.Input("!!!", punctExamples)).await();
        assertFalse(nearestExactPunct.abstained());
        assertEquals("a", nearestExactPunct.label());
        assertEquals(1.0, nearestExactPunct.score(), 1e-12);
        assertTrue(core.run(NearestExampleClassifyRoutine.class,
            new Classify.Input("...", punctExamples)).<Classify.Result>await().abstained());

        // RuleClassify literal regex metacharacters + multi-label tie abstention
        String rulesModel = uniqueName("rules-meta", RuleClassify.KIND);
        assertThrows(PatternSyntaxException.class, () ->
            RuleClassify.saveRules(rulesModel, List.of(new RuleClassify.Rule("bad", "[unclosed", true))));
        RuleClassify.saveRules(rulesModel, List.of(
            new RuleClassify.Rule("bracket", "[A+B].*", false),
            new RuleClassify.Rule("emoji", "😀", false)
        ));
        RuleClassify.Result litMatch = core.run(RuleClassify.class,
            new RuleClassify.Input("Use [a+b].* now", rulesModel)).await();
        assertFalse(litMatch.abstained());
        assertEquals("bracket", litMatch.label());
        assertEquals(1.0, litMatch.score(), 1e-12);

        RuleClassify.Result conflict = core.run(RuleClassify.class,
            new RuleClassify.Input("[a+b].* 😀", rulesModel)).await();
        assertTrue(conflict.abstained());
        assertEquals("", conflict.label());
        assertEquals(0.0, conflict.score(), 1e-12);

        // CentroidClassifyRoutine offline vector edge cases
        String vecCol = uniqueName("cent-vec", OnnxVectorPrepare.KIND);
        saveVectors(vecCol, List.of("a", "b"), OnnxVectorPrepare.Role.PASSAGE, "m1",
            new float[][] {{1f, 0f}, {0f, 1f}});
        String centModel = uniqueName("cent-model", VectorCentroidFit.KIND);
        core.run(VectorCentroidFit.class, new VectorCentroidFit.Input(centModel, vecCol, List.of("A", "B"))).await();

        // Zero-norm vector abstains; tied vector within 1e-12 abstains; negative dot abstains
        assertTrue(CentroidClassifyRoutine.classifyWithVector(core, new float[] {0f, 0f}, "m1", centModel).abstained());
        assertTrue(CentroidClassifyRoutine.classifyWithVector(core, new float[] {-1f, -1f}, "m1", centModel).abstained());
        assertTrue(CentroidClassifyRoutine.classifyWithVector(core, new float[] {0.70710678f, 0.70710678f}, "m1", centModel).abstained());
        assertThrows(IllegalArgumentException.class, () ->
            CentroidClassifyRoutine.classifyWithVector(core, new float[] {1f, 0f}, "wrong-model", centModel));
        assertThrows(IllegalArgumentException.class, () ->
            CentroidClassifyRoutine.classifyWithVector(core, new float[] {1f, 0f, 0f}, "m1", centModel));
    }

    @Test
    void clusterAndVectorClusterBoundaries() throws IOException {
        for (var impl : List.of(ExactGroup.class, SimilarityGraphClusterRoutine.class)) {
            assertTrue(core.run(impl, new Cluster.Input(List.of(), 0, 0.5)).<Cluster.Result>await().groups().isEmpty());
            assertThrows(IllegalArgumentException.class, () -> core.run(impl, null).await());
            assertThrows(IllegalArgumentException.class, () -> core.run(impl, new Cluster.Input(null, 0, 0.5)).await());
            var withNull = new ArrayList<String>();
            withNull.add("a");
            withNull.add(null);
            assertThrows(IllegalArgumentException.class, () -> core.run(impl, new Cluster.Input(withNull, 0, 0.5)).await());
            assertThrows(IllegalArgumentException.class, () -> core.run(impl, new Cluster.Input(List.of("a"), -1, 0.5)).await());
            assertThrows(IllegalArgumentException.class, () -> core.run(impl, new Cluster.Input(List.of("a"), 0, Double.NaN)).await());
            assertThrows(IllegalArgumentException.class, () -> core.run(impl, new Cluster.Input(List.of("a"), 0, Double.POSITIVE_INFINITY)).await());
            assertThrows(IllegalArgumentException.class, () -> core.run(impl, new Cluster.Input(List.of("a"), 0, -0.01)).await());
            assertThrows(IllegalArgumentException.class, () -> core.run(impl, new Cluster.Input(List.of("a"), 0, 1.01)).await());

            // maxClusters == 1 merges everything into group 0 with sorted indices
            Cluster.Result single = core.run(impl,
                new Cluster.Input(List.of("café", "😀", "beta", "cafe\u0301"), 1, 0.9)).await();
            assertEquals(1, single.groups().size());
            assertEquals(0, single.groups().getFirst().groupId());
            assertEquals(List.of(0, 1, 2, 3), single.groups().getFirst().itemIndices());

            // Verify ordering invariants for maxClusters == 0 and threshold == 1.0
            Cluster.Result uncapped = core.run(impl,
                new Cluster.Input(List.of("x", "y", "x", "z"), 0, 1.0)).await();
            for (int g = 0; g < uncapped.groups().size(); g++) {
                var group = uncapped.groups().get(g);
                assertEquals(g, group.groupId());
                for (int k = 1; k < group.itemIndices().size(); k++) {
                    assertTrue(group.itemIndices().get(k - 1) < group.itemIndices().get(k));
                }
                if (g > 0) {
                    assertTrue(uncapped.groups().get(g - 1).itemIndices().getFirst() < group.itemIndices().getFirst());
                }
            }
        }

        // VectorKMeansCluster boundaries: duplicate vectors with k=2, Role.QUERY accepted, k out of range rejected
        String dupVecCol = uniqueName("kmeans-dup", OnnxVectorPrepare.KIND);
        saveVectors(dupVecCol, List.of("a", "b", "c"), OnnxVectorPrepare.Role.QUERY, "m1",
            new float[][] {{1f, 0f}, {1f, 0f}, {1f, 0f}});
        assertThrows(IllegalArgumentException.class, () ->
            core.run(VectorKMeansCluster.class, new VectorKMeansCluster.Input(dupVecCol, 0)).await());
        assertThrows(IllegalArgumentException.class, () ->
            core.run(VectorKMeansCluster.class, new VectorKMeansCluster.Input(dupVecCol, 4)).await());

        Cluster.Result dupResult = core.run(VectorKMeansCluster.class, new VectorKMeansCluster.Input(dupVecCol, 2)).await();
        assertFalse(dupResult.groups().isEmpty());
        for (int g = 0; g < dupResult.groups().size(); g++) {
            assertEquals(g, dupResult.groups().get(g).groupId());
            assertFalse(dupResult.groups().get(g).itemIndices().isEmpty());
        }

        // Zero-magnitude vectors rejected
        String zeroCol = uniqueName("kmeans-zero", OnnxVectorPrepare.KIND);
        saveVectors(zeroCol, List.of("z"), OnnxVectorPrepare.Role.PASSAGE, "m1", new float[][] {{0f, 0f}});
        assertThrows(IllegalArgumentException.class, () ->
            core.run(VectorKMeansCluster.class, new VectorKMeansCluster.Input(zeroCol, 1)).await());
    }

    @Test
    void structuredPredicateEvaluateBoundaryCases() {
        // Units: case-insensitive vs mismatched vs absent
        var kmFact = List.of(new StructuredPredicateEvaluate.Fact("dist",
            StructuredPredicateEvaluate.TypedValue.number(10.0, "KM")));
        assertEquals(EvidenceEvaluate.Verdict.SUPPORTED, core.run(StructuredPredicateEvaluate.class,
            new StructuredPredicateEvaluate.Input(kmFact,
                new StructuredPredicateEvaluate.PredicateSpec("dist", StructuredPredicateEvaluate.Operator.EQ,
                    StructuredPredicateEvaluate.TypedValue.number(10.0, "km"), null)))
            .<StructuredPredicateEvaluate.Result>await().verdict());
        assertEquals(EvidenceEvaluate.Verdict.UNRESOLVED, core.run(StructuredPredicateEvaluate.class,
            new StructuredPredicateEvaluate.Input(kmFact,
                new StructuredPredicateEvaluate.PredicateSpec("dist", StructuredPredicateEvaluate.Operator.EQ,
                    StructuredPredicateEvaluate.TypedValue.number(10.0, null), null)))
            .<StructuredPredicateEvaluate.Result>await().verdict());
        assertEquals(EvidenceEvaluate.Verdict.UNRESOLVED, core.run(StructuredPredicateEvaluate.class,
            new StructuredPredicateEvaluate.Input(kmFact,
                new StructuredPredicateEvaluate.PredicateSpec("dist", StructuredPredicateEvaluate.Operator.EQ,
                    StructuredPredicateEvaluate.TypedValue.number(10.0, "m"), null)))
            .<StructuredPredicateEvaluate.Result>await().verdict());

        // Currency prefix parsing
        var usd = StructuredPredicateEvaluate.TypedValue.parse("$1,250.50", StructuredPredicateEvaluate.Kind.NUMBER, null);
        assertEquals(1250.50, usd.numberValue(), 1e-12);
        assertEquals("$", usd.unit());

        // TEMPORAL: Instant vs OffsetDateTime (equal), Instant vs LocalDate (UNRESOLVED granularity mismatch)
        var instantFact = List.of(new StructuredPredicateEvaluate.Fact("ts",
            StructuredPredicateEvaluate.TypedValue.temporal("2025-05-01T10:00:00Z")));
        assertEquals(EvidenceEvaluate.Verdict.SUPPORTED, core.run(StructuredPredicateEvaluate.class,
            new StructuredPredicateEvaluate.Input(instantFact,
                new StructuredPredicateEvaluate.PredicateSpec("ts", StructuredPredicateEvaluate.Operator.EQ,
                    StructuredPredicateEvaluate.TypedValue.temporal("2025-05-01T12:00:00+02:00"), null)))
            .<StructuredPredicateEvaluate.Result>await().verdict());
        assertEquals(EvidenceEvaluate.Verdict.UNRESOLVED, core.run(StructuredPredicateEvaluate.class,
            new StructuredPredicateEvaluate.Input(instantFact,
                new StructuredPredicateEvaluate.PredicateSpec("ts", StructuredPredicateEvaluate.Operator.LT,
                    StructuredPredicateEvaluate.TypedValue.temporal("2025-05-02"), null)))
            .<StructuredPredicateEvaluate.Result>await().verdict());

        // -0.0 vs 0.0 across EQ, NE, LT, LE, IN
        var negZeroFact = List.of(new StructuredPredicateEvaluate.Fact("z",
            StructuredPredicateEvaluate.TypedValue.number(-0.0, null)));
        var posZero = StructuredPredicateEvaluate.TypedValue.number(0.0, null);
        assertEquals(EvidenceEvaluate.Verdict.SUPPORTED, core.run(StructuredPredicateEvaluate.class,
            new StructuredPredicateEvaluate.Input(negZeroFact,
                new StructuredPredicateEvaluate.PredicateSpec("z", StructuredPredicateEvaluate.Operator.EQ, posZero, null)))
            .<StructuredPredicateEvaluate.Result>await().verdict());
        assertEquals(EvidenceEvaluate.Verdict.CONTRADICTED, core.run(StructuredPredicateEvaluate.class,
            new StructuredPredicateEvaluate.Input(negZeroFact,
                new StructuredPredicateEvaluate.PredicateSpec("z", StructuredPredicateEvaluate.Operator.NE, posZero, null)))
            .<StructuredPredicateEvaluate.Result>await().verdict());
        assertEquals(EvidenceEvaluate.Verdict.CONTRADICTED, core.run(StructuredPredicateEvaluate.class,
            new StructuredPredicateEvaluate.Input(negZeroFact,
                new StructuredPredicateEvaluate.PredicateSpec("z", StructuredPredicateEvaluate.Operator.LT, posZero, null)))
            .<StructuredPredicateEvaluate.Result>await().verdict());
        assertEquals(EvidenceEvaluate.Verdict.SUPPORTED, core.run(StructuredPredicateEvaluate.class,
            new StructuredPredicateEvaluate.Input(negZeroFact,
                new StructuredPredicateEvaluate.PredicateSpec("z", StructuredPredicateEvaluate.Operator.LE, posZero, null)))
            .<StructuredPredicateEvaluate.Result>await().verdict());
        assertEquals(EvidenceEvaluate.Verdict.SUPPORTED, core.run(StructuredPredicateEvaluate.class,
            new StructuredPredicateEvaluate.Input(negZeroFact,
                new StructuredPredicateEvaluate.PredicateSpec("z", StructuredPredicateEvaluate.Operator.IN, null, List.of(posZero))))
            .<StructuredPredicateEvaluate.Result>await().verdict());

        // NaN / Infinity rejected by factory and UNRESOLVED if directly constructed in TypedValue
        assertThrows(IllegalArgumentException.class, () -> StructuredPredicateEvaluate.TypedValue.number(Double.NaN, null));
        assertThrows(IllegalArgumentException.class, () -> StructuredPredicateEvaluate.TypedValue.number(Double.POSITIVE_INFINITY, null));
        var nanFact = List.of(new StructuredPredicateEvaluate.Fact("x",
            new StructuredPredicateEvaluate.TypedValue(StructuredPredicateEvaluate.Kind.NUMBER, Double.NaN, null, null, null, null)));
        assertEquals(EvidenceEvaluate.Verdict.UNRESOLVED, core.run(StructuredPredicateEvaluate.class,
            new StructuredPredicateEvaluate.Input(nanFact,
                new StructuredPredicateEvaluate.PredicateSpec("x", StructuredPredicateEvaluate.Operator.EQ, posZero, null)))
            .<StructuredPredicateEvaluate.Result>await().verdict());

        // IN with null / empty list / null element / incompatible kind
        assertEquals(EvidenceEvaluate.Verdict.UNRESOLVED, core.run(StructuredPredicateEvaluate.class,
            new StructuredPredicateEvaluate.Input(negZeroFact,
                new StructuredPredicateEvaluate.PredicateSpec("z", StructuredPredicateEvaluate.Operator.IN, null, null)))
            .<StructuredPredicateEvaluate.Result>await().verdict());
        assertEquals(EvidenceEvaluate.Verdict.UNRESOLVED, core.run(StructuredPredicateEvaluate.class,
            new StructuredPredicateEvaluate.Input(negZeroFact,
                new StructuredPredicateEvaluate.PredicateSpec("z", StructuredPredicateEvaluate.Operator.IN, null, List.of())))
            .<StructuredPredicateEvaluate.Result>await().verdict());
        var listWithNull = new ArrayList<StructuredPredicateEvaluate.TypedValue>();
        listWithNull.add(posZero);
        listWithNull.add(null);
        assertEquals(EvidenceEvaluate.Verdict.UNRESOLVED, core.run(StructuredPredicateEvaluate.class,
            new StructuredPredicateEvaluate.Input(negZeroFact,
                new StructuredPredicateEvaluate.PredicateSpec("z", StructuredPredicateEvaluate.Operator.IN, null, listWithNull)))
            .<StructuredPredicateEvaluate.Result>await().verdict());
        assertEquals(EvidenceEvaluate.Verdict.UNRESOLVED, core.run(StructuredPredicateEvaluate.class,
            new StructuredPredicateEvaluate.Input(negZeroFact,
                new StructuredPredicateEvaluate.PredicateSpec("z", StructuredPredicateEvaluate.Operator.IN, null,
                    List.of(StructuredPredicateEvaluate.TypedValue.text("0")))))
            .<StructuredPredicateEvaluate.Result>await().verdict());

        // CONTAINS on NUMBER -> UNRESOLVED; blank CONTAINS on TEXT -> UNRESOLVED
        assertEquals(EvidenceEvaluate.Verdict.UNRESOLVED, core.run(StructuredPredicateEvaluate.class,
            new StructuredPredicateEvaluate.Input(negZeroFact,
                new StructuredPredicateEvaluate.PredicateSpec("z", StructuredPredicateEvaluate.Operator.CONTAINS, posZero, null)))
            .<StructuredPredicateEvaluate.Result>await().verdict());
        var textFact = List.of(new StructuredPredicateEvaluate.Fact("t",
            StructuredPredicateEvaluate.TypedValue.text("Café Latte")));
        assertEquals(EvidenceEvaluate.Verdict.UNRESOLVED, core.run(StructuredPredicateEvaluate.class,
            new StructuredPredicateEvaluate.Input(textFact,
                new StructuredPredicateEvaluate.PredicateSpec("t", StructuredPredicateEvaluate.Operator.CONTAINS,
                    StructuredPredicateEvaluate.TypedValue.text("   "), null)))
            .<StructuredPredicateEvaluate.Result>await().verdict());
        assertEquals(EvidenceEvaluate.Verdict.SUPPORTED, core.run(StructuredPredicateEvaluate.class,
            new StructuredPredicateEvaluate.Input(textFact,
                new StructuredPredicateEvaluate.PredicateSpec("t", StructuredPredicateEvaluate.Operator.CONTAINS,
                    StructuredPredicateEvaluate.TypedValue.text("cafe"), null)))
            .<StructuredPredicateEvaluate.Result>await().verdict());
    }

    @Test
    void evidenceEvaluateBlankTrapAndStructuredRouting() {
        // Dashboard blank-nested-record trap: blank factKey or blank fieldName treated as absent -> UNRESOLVED
        var blankFactKeyClaim = new EvidenceEvaluate.Claim(
            "Temperature is 20 C",
            new StructuredPredicateEvaluate.PredicateSpec("   ", StructuredPredicateEvaluate.Operator.EQ,
                StructuredPredicateEvaluate.TypedValue.number(0.0, null), null),
            new Extract.ExtractionTarget("temperature", "temperature", null)
        );
        var blankFieldNameClaim = new EvidenceEvaluate.Claim(
            "Temperature is 20 C",
            new StructuredPredicateEvaluate.PredicateSpec("temperature", StructuredPredicateEvaluate.Operator.EQ,
                StructuredPredicateEvaluate.TypedValue.number(20.0, "C"), null),
            new Extract.ExtractionTarget("  ", "temperature", null)
        );

        assertEquals(EvidenceEvaluate.Verdict.UNRESOLVED, core.run(ExtractAndEvaluateRoutine.class,
            new EvidenceEvaluate.Input("temperature: 20 C", blankFactKeyClaim))
            .<EvidenceEvaluate.Result>await().verdict());
        assertEquals(EvidenceEvaluate.Verdict.UNRESOLVED, core.run(ExtractAndEvaluateRoutine.class,
            new EvidenceEvaluate.Input("temperature: 20 C", blankFieldNameClaim))
            .<EvidenceEvaluate.Result>await().verdict());

        // StructuredThenNliRoutine never overrides structured CONTRADICTED (even when OnnxNliJudge is unconfigured)
        var contradictedClaim = new EvidenceEvaluate.Claim(
            "Temperature is 25 C",
            new StructuredPredicateEvaluate.PredicateSpec("temperature", StructuredPredicateEvaluate.Operator.EQ,
                StructuredPredicateEvaluate.TypedValue.number(25.0, "C"), null),
            new Extract.ExtractionTarget("temperature", "temperature", null)
        );
        EvidenceEvaluate.Result contradicted = core.run(StructuredThenNliRoutine.class,
            new EvidenceEvaluate.Input("temperature: 20 C", contradictedClaim)).await();
        assertEquals(EvidenceEvaluate.Verdict.CONTRADICTED, contradicted.verdict());

        // IN predicate with null target and non-empty values works end-to-end
        var inClaim = new EvidenceEvaluate.Claim(
            "Status is approved or pending",
            new StructuredPredicateEvaluate.PredicateSpec("status", StructuredPredicateEvaluate.Operator.IN, null,
                List.of(StructuredPredicateEvaluate.TypedValue.text("approved"),
                    StructuredPredicateEvaluate.TypedValue.text("pending"))),
            new Extract.ExtractionTarget("status", "status", null)
        );
        EvidenceEvaluate.Result inRes = core.run(ExtractAndEvaluateRoutine.class,
            new EvidenceEvaluate.Input("status: APPROVED", inClaim)).await();
        assertEquals(EvidenceEvaluate.Verdict.SUPPORTED, inRes.verdict());

        // When factKey is blank and NLI is unconfigured, StructuredThenNliRoutine delegates to OnnxNliJudge
        if (!OnnxNliJudge.isConfigured()) {
            assertThrows(IllegalStateException.class, () ->
                core.run(StructuredThenNliRoutine.class,
                    new EvidenceEvaluate.Input("temperature: 20 C", blankFactKeyClaim)).await());
        }
    }

    @Test
    void documentRecognizeRoutineNullAndMissingPath(@TempDir Path tempDir) throws IOException {
        // Missing path -> IllegalArgumentException from DocumentTextExtract
        Path missing = tempDir.resolve("does-not-exist.pdf");
        assertThrows(IllegalArgumentException.class, () ->
            core.run(DocumentRecognizeRoutine.class, new DocumentRecognizeRoutine.Input(missing.toString(), "eng")).await());

        // Unsupported file extension -> IllegalArgumentException
        Path txtFile = Files.writeString(tempDir.resolve("notes.txt"), "hello");
        assertThrows(IllegalArgumentException.class, () ->
            core.run(DocumentRecognizeRoutine.class, new DocumentRecognizeRoutine.Input(txtFile.toString(), "eng")).await());

        // Blank filePath -> IllegalArgumentException
        assertThrows(IllegalArgumentException.class, () ->
            core.run(DocumentRecognizeRoutine.class, new DocumentRecognizeRoutine.Input("  ", "eng")).await());

        // Null input -> should fail cleanly (check NPE vs IAE behavior)
        assertThrows(IllegalArgumentException.class, () ->
            core.run(DocumentRecognizeRoutine.class, null).await());
    }

    // -------------------------------------------------------------------------
    // 2. Differential & Invariant Checks
    // -------------------------------------------------------------------------

    @Test
    void weightedMatchVsBruteForceAndDuplicateItems() {
        Random rng = new Random(20261220L);
        for (int trial = 0; trial < 50; trial++) {
            int leftCount = 1 + rng.nextInt(5);
            int rightCount = 1 + rng.nextInt(5);
            var leftItems = new ArrayList<String>();
            var rightItems = new ArrayList<String>();
            for (int i = 0; i < leftCount; i++) {
                // Intentionally inject occasional duplicate item strings & overlapping left/right strings
                leftItems.add(rng.nextInt(5) == 0 && !leftItems.isEmpty()
                    ? leftItems.get(rng.nextInt(leftItems.size()))
                    : "item-" + i);
            }
            for (int j = 0; j < rightCount; j++) {
                rightItems.add(rng.nextInt(5) == 0 && !rightItems.isEmpty()
                    ? rightItems.get(rng.nextInt(rightItems.size()))
                    : (rng.nextBoolean() ? "item-" + j : "R" + j));
            }

            var weights = new ArrayList<PairAssignment.PairWeight>();
            int edgeCount = rng.nextInt(leftCount * rightCount + 6);
            for (int e = 0; e < edgeCount; e++) {
                String l = leftItems.get(rng.nextInt(leftCount));
                String r = rightItems.get(rng.nextInt(rightCount));
                // Include ties (quantized to 0.25), zero, and negative weights
                double w = (rng.nextInt(13) - 3) * 0.25;
                weights.add(new PairAssignment.PairWeight(l, r, w));
            }

            var input = new PairAssignment.Input(leftItems, rightItems, weights);
            PairAssignment.Result optimal = core.run(WeightedMatch.class, input).await();
            PairAssignment.Result greedy = core.run(GreedyWeightedMatch.class, input).await();

            double bruteOptimal = bruteForceMaxWeight(input);
            assertEquals(bruteOptimal, optimal.totalWeight(), 1e-9, "Trial " + trial + " optimal mismatch");
            assertValidMatching(input, optimal);
            assertValidMatching(input, greedy);
            assertTrue(greedy.totalWeight() <= bruteOptimal + 1e-9);
        }

        // Non-finite weights must throw IllegalArgumentException across all PairAssignment implementations
        for (var impl : List.of(GreedyWeightedMatch.class, WeightedMatch.class)) {
            assertThrows(IllegalArgumentException.class, () ->
                core.run(impl, new PairAssignment.Input(List.of("a"), List.of("a"),
                    List.of(new PairAssignment.PairWeight("a", "a", Double.NaN)))).await());
            assertThrows(IllegalArgumentException.class, () ->
                core.run(impl, new PairAssignment.Input(List.of("a"), List.of("a"),
                    List.of(new PairAssignment.PairWeight("a", "a", Double.POSITIVE_INFINITY)))).await());
        }

        // SimilarityAssignmentRoutine & VectorSimilarityAssignmentRoutine boundary validation
        assertThrows(IllegalArgumentException.class, () ->
            core.run(SimilarityAssignmentRoutine.class,
                new SimilarityAssignmentRoutine.Input(List.of("a"), List.of("a"), 0.0)).await());
        assertThrows(IllegalArgumentException.class, () ->
            core.run(SimilarityAssignmentRoutine.class,
                new SimilarityAssignmentRoutine.Input(List.of("a"), List.of("a"), Double.NaN)).await());
        PairAssignment.Result simAssign = core.run(SimilarityAssignmentRoutine.class,
            new SimilarityAssignmentRoutine.Input(List.of("red apple", "red apple"), List.of("apple pie"), 0.2)).await();
        assertEquals(1, simAssign.matches().size());

        assertThrows(IllegalArgumentException.class, () ->
            core.run(VectorSimilarityAssignmentRoutine.class,
                new VectorSimilarityAssignmentRoutine.Input("a", "b", 0.0)).await());
    }

    private static double bruteForceMaxWeight(PairAssignment.Input input) {
        var distinctLeft = input.leftItems().stream().distinct().toList();
        var distinctRight = input.rightItems().stream().distinct().toList();
        Map<String, Integer> leftIndex = new HashMap<>();
        for (int i = 0; i < distinctLeft.size(); i++) {
            leftIndex.put(distinctLeft.get(i), i);
        }
        Map<String, Integer> rightIndex = new HashMap<>();
        for (int j = 0; j < distinctRight.size(); j++) {
            rightIndex.put(distinctRight.get(j), j);
        }
        double[][] matrix = new double[distinctLeft.size()][distinctRight.size()];
        for (var pw : input.weights()) {
            Integer li = leftIndex.get(pw.left());
            Integer ri = rightIndex.get(pw.right());
            if (li != null && ri != null && pw.weight() > 0.0) {
                matrix[li][ri] = Math.max(matrix[li][ri], pw.weight());
            }
        }
        return dfsMatch(0, new boolean[distinctRight.size()], matrix);
    }

    private static double dfsMatch(int leftPos, boolean[] usedRight, double[][] matrix) {
        if (leftPos == matrix.length) {
            return 0.0;
        }
        double best = dfsMatch(leftPos + 1, usedRight, matrix);
        for (int r = 0; r < usedRight.length; r++) {
            if (!usedRight[r] && matrix[leftPos][r] > 0.0) {
                usedRight[r] = true;
                best = Math.max(best, matrix[leftPos][r] + dfsMatch(leftPos + 1, usedRight, matrix));
                usedRight[r] = false;
            }
        }
        return best;
    }

    private static void assertValidMatching(PairAssignment.Input input, PairAssignment.Result result) {
        Set<String> distinctLeft = new HashSet<>(input.leftItems());
        Set<String> distinctRight = new HashSet<>(input.rightItems());
        Set<String> matchedLeft = new HashSet<>();
        Set<String> matchedRight = new HashSet<>();
        double sum = 0.0;
        for (var m : result.matches()) {
            assertTrue(m.weight() > 0.0);
            assertTrue(distinctLeft.contains(m.left()));
            assertTrue(distinctRight.contains(m.right()));
            assertTrue(matchedLeft.add(m.left()), "Duplicate left match: " + m.left());
            assertTrue(matchedRight.add(m.right()), "Duplicate right match: " + m.right());
            sum += m.weight();
        }
        assertEquals(sum, result.totalWeight(), 1e-12);
        assertEquals(distinctLeft.size() - matchedLeft.size(), result.unmatchedLeft().size());
        assertEquals(distinctRight.size() - matchedRight.size(), result.unmatchedRight().size());
    }

    @Test
    void inlineVsFittedNaiveBayesParity() {
        var examples = new ArrayList<NaiveBayesFit.LabeledText>();
        // Imbalanced 3-class corpus: 12 finance, 4 legal, 1 urgent
        for (int i = 0; i < 12; i++) {
            examples.add(new NaiveBayesFit.LabeledText("invoice payment ledger balance tax " + i, "finance"));
        }
        for (int i = 0; i < 4; i++) {
            examples.add(new NaiveBayesFit.LabeledText("contract clause indemnification court " + i, "legal"));
        }
        examples.add(new NaiveBayesFit.LabeledText("outage critical alert failover", "urgent"));

        String modelName = uniqueName("nb-parity", NaiveBayesFit.KIND);
        core.run(NaiveBayesFit.class, new NaiveBayesFit.Input(modelName, examples)).await();

        List<String> probes = List.of(
            "invoice tax payment unknownword",
            "court contract unknown123",
            "outage failover",
            "completely unknown vocabulary xyz",
            "   ",
            "café invoice"
        );

        for (String probe : probes) {
            Classify.Result inline = core.run(InlineNaiveBayesClassify.class, new Classify.Input(probe, examples)).await();
            PreparedClassify.Result fitted = core.run(FittedNaiveBayesClassify.class, new PreparedClassify.Input(probe, modelName)).await();
            assertEquals(inline.abstained(), fitted.abstained(), "Abstained mismatch for: " + probe);
            assertEquals(inline.label(), fitted.label(), "Label mismatch for: " + probe);
            assertEquals(inline.score(), fitted.score(), 1e-12, "Score mismatch for: " + probe);
        }
    }

    @Test
    void extractOffsetInvariantAcrossEmojiAndWindowBoundaries() {
        // Place surrogate pair straddling 900 (1200 - 300) and 1200 boundaries, and extract beyond SHORTLIST_PASSAGES
        StringBuilder sb = new StringBuilder();
        while (sb.length() < 899) {
            sb.append('a');
        }
        sb.append("😀"); // occupies UTF-16 indices 899 and 900 (straddles 900!)
        while (sb.length() < 1199) {
            sb.append('b');
        }
        sb.append("🚀"); // occupies UTF-16 indices 1199 and 1200 (straddles 1200!)
        sb.append(" amount: 42.5 kg\n");
        while (sb.length() < 6500) {
            sb.append(" filler passage text ");
        }
        sb.append("deadline: 2026-07-15\n");
        sb.append("badge: 🎉-999\n");

        String longText = sb.toString();

        var targets = List.of(
            new Extract.ExtractionTarget("amount", "total weight", null),
            new Extract.ExtractionTarget("deadline", "submission deadline", null),
            new Extract.ExtractionTarget("badge", "emoji badge", "badge:\\s*(🎉-\\d+)"),
            new Extract.ExtractionTarget("missing", "absent", "(nevermatches)|notfound")
        );

        for (var impl : List.of(PatternExtract.class, LocateAndExtractRoutine.class)) {
            for (var target : targets) {
                Extract.Result res = core.run(impl, new Extract.Input(longText, target)).await();
                if (res.found()) {
                    assertTrue(res.start() >= 0 && res.end() <= longText.length() && res.start() < res.end());
                    assertEquals(res.value(), longText.substring(res.start(), res.end()),
                        impl.getSimpleName() + " offset invariant failed for " + target.fieldName());
                } else {
                    assertEquals("", res.value());
                    assertEquals(-1, res.start());
                    assertEquals(-1, res.end());
                    assertEquals(0.0, res.score(), 1e-12);
                }
            }
        }
    }

    @Test
    void preparedHybridRankShortlistAndMismatchChecks() throws IOException {
        int n = 50;
        var items = new ArrayList<String>(n);
        float[][] vectors = new float[n][4];
        for (int i = 0; i < n; i++) {
            if (i < 40) {
                // Strong lexical overlap with query "solar battery"
                items.add("solar battery storage module " + i);
                vectors[i] = new float[] {0f, 1f, 0f, 0f};
            } else if (i == 45) {
                // Zero lexical overlap, but exact dense vector match!
                items.add("photovoltaic accumulator cell");
                vectors[i] = new float[] {1f, 0f, 0f, 0f};
            } else {
                items.add("unrelated wind turbine " + i);
                vectors[i] = new float[] {0f, 0f, 1f, 0f};
            }
        }

        String col = uniqueName("hybrid-50", LexicalIndexPrepare.KIND);
        trackedArtifacts.add(ApplicationPaths.INFORMATION.resolve("computational")
            .resolve(OnnxVectorPrepare.KIND).resolve(col + ".bin"));

        core.run(LexicalIndexPrepare.class, new LexicalIndexPrepare.Input(col, items)).await();
        saveVectors(col, items, OnnxVectorPrepare.Role.PASSAGE, "m1", vectors);

        float[] queryVec = new float[] {1f, 0f, 0f, 0f};

        // Case 1: topK = 3 -> PreparedVectorRankRoutine finds index 45; PreparedHybridRankRoutine shortlists 32 lexical items, so skips 45!
        PreparedRank.Result fullDense = PreparedVectorRankRoutine.rankWithVector(core, queryVec, "m1", col, 3);
        PreparedRank.Result hybridShortlist = PreparedHybridRankRoutine.rankWithVector(core, "solar battery", queryVec, "m1", col, 3);
        assertEquals(45, fullDense.matches().getFirst().index());
        assertFalse(hybridShortlist.matches().stream().anyMatch(m -> m.index() == 45),
            "Hybrid shortlist of 32 must not score index 45 when 40 earlier items have higher BM25");

        // Case 2: query matches item 45 lexically ("photovoltaic") -> hybrid shortlist includes 45 and matches fullDense top-1!
        PreparedRank.Result hybridMatch = PreparedHybridRankRoutine.rankWithVector(core, "photovoltaic", queryVec, "m1", col, 3);
        assertEquals(45, hybridMatch.matches().getFirst().index());
        assertEquals(fullDense.matches().getFirst().score(), hybridMatch.matches().getFirst().score(), 1e-12);

        // Mismatch detection: mismatched item count
        String badCountCol = uniqueName("bad-count", LexicalIndexPrepare.KIND);
        trackedArtifacts.add(ApplicationPaths.INFORMATION.resolve("computational")
            .resolve(OnnxVectorPrepare.KIND).resolve(badCountCol + ".bin"));
        core.run(LexicalIndexPrepare.class, new LexicalIndexPrepare.Input(badCountCol, items.subList(0, 10))).await();
        saveVectors(badCountCol, items, OnnxVectorPrepare.Role.PASSAGE, "m1", vectors);
        assertThrows(IllegalArgumentException.class, () ->
            PreparedHybridRankRoutine.rankWithVector(core, "solar", queryVec, "m1", badCountCol, 3));

        // Mismatch detection: same count, different text at index 0
        String badTextCol = uniqueName("bad-text", LexicalIndexPrepare.KIND);
        trackedArtifacts.add(ApplicationPaths.INFORMATION.resolve("computational")
            .resolve(OnnxVectorPrepare.KIND).resolve(badTextCol + ".bin"));
        var alteredItems = new ArrayList<>(items);
        alteredItems.set(0, "changed text");
        core.run(LexicalIndexPrepare.class, new LexicalIndexPrepare.Input(badTextCol, alteredItems)).await();
        saveVectors(badTextCol, items, OnnxVectorPrepare.Role.PASSAGE, "m1", vectors);
        assertThrows(IllegalArgumentException.class, () ->
            PreparedHybridRankRoutine.rankWithVector(core, "solar", queryVec, "m1", badTextCol, 3));
    }

    // -------------------------------------------------------------------------
    // 3. Concurrency & Resource Probes
    // -------------------------------------------------------------------------

    public static final class CountingAutoCloseableOperation extends Operation<String, String> implements AutoCloseable {
        static final AtomicInteger OPEN_COUNT = new AtomicInteger();
        static final AtomicInteger CLOSE_COUNT = new AtomicInteger();

        public CountingAutoCloseableOperation(Core core) {
            super(core);
            OPEN_COUNT.incrementAndGet();
        }

        @Override
        public String execute(String input, Consumer<String> output) {
            if ("fail".equals(input)) {
                throw new IllegalStateException("intentional failure");
            }
            return input == null ? "" : input;
        }

        @Override
        public void close() {
            CLOSE_COUNT.incrementAndGet();
        }
    }

    record StateSample(int worker, int step, String payload) implements java.io.Serializable {}

    @Test
    void concurrentComputationalStateStoreDistinctAndSharedNames(@TempDir Path tempDir) throws Exception {
        var store = new ComputationalStateStore(tempDir);
        var meta = new ComputationalStateStore.Metadata("challenger-v1", null, null);
        int threads = 8;
        int iterations = 25;

        // Distinct names per thread: 100% lossless round-trip
        var pool = Executors.newFixedThreadPool(threads);
        try {
            var distinctTasks = new ArrayList<Callable<Void>>();
            for (int t = 0; t < threads; t++) {
                int tid = t;
                distinctTasks.add(() -> {
                    String name = "worker-" + tid;
                    for (int i = 0; i < iterations; i++) {
                        var sample = new StateSample(tid, i, "data-" + tid + "-" + i);
                        store.save("conc", name, meta, sample);
                        var loaded = store.load("conc", name, meta, StateSample.class);
                        assertEquals(sample, loaded);
                    }
                    return null;
                });
            }
            for (Future<Void> f : pool.invokeAll(distinctTasks)) {
                f.get();
            }

            // Shared name contention: 4 writers + 4 readers racing atomic replacement
            store.save("conc", "shared", meta, new StateSample(0, 0, "init"));
            var gate = new CountDownLatch(1);
            var sharedTasks = new ArrayList<Callable<Void>>();
            for (int t = 0; t < threads; t++) {
                int tid = t;
                sharedTasks.add(() -> {
                    gate.await();
                    for (int i = 0; i < iterations; i++) {
                        if (tid % 2 == 0) {
                            store.save("conc", "shared", meta, new StateSample(tid, i, "shared-" + tid + "-" + i));
                        } else {
                            var read = store.read("conc", "shared", StateSample.class);
                            assertNotNull(read.payload());
                            assertNotNull(read.payload().payload());
                        }
                    }
                    return null;
                });
            }
            gate.countDown();
            for (Future<Void> f : pool.invokeAll(sharedTasks)) {
                f.get();
            }
        } finally {
            pool.shutdownNow();
            pool.awaitTermination(10, TimeUnit.SECONDS);
        }
    }

    @Test
    void repeatedCoreRunsCloseAutoCloseablesAndDoNotLeakRunThreads() throws InterruptedException {
        CountingAutoCloseableOperation.OPEN_COUNT.set(0);
        CountingAutoCloseableOperation.CLOSE_COUNT.set(0);

        int runs = 40;
        for (int i = 0; i < runs; i++) {
            String ok = core.run(CountingAutoCloseableOperation.class, "v" + i).await();
            assertEquals("v" + i, ok);
        }
        for (int i = 0; i < 5; i++) {
            assertThrows(IllegalStateException.class, () ->
                core.run(CountingAutoCloseableOperation.class, "fail").await());
        }

        // Wait briefly for Run thread finally block to finish close() after Run.finishRun()
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (CountingAutoCloseableOperation.CLOSE_COUNT.get() < runs + 5 && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertEquals(runs + 5, CountingAutoCloseableOperation.OPEN_COUNT.get());
        assertEquals(runs + 5, CountingAutoCloseableOperation.CLOSE_COUNT.get());

        // Repeated family runs should leave zero live run-* threads after await()
        for (int i = 0; i < 30; i++) {
            assertEquals(1.0, core.run(TextSimilarity.fastest(),
                new TextSimilarity.Input("alpha", "ALPHA")).<TextSimilarity.Result>await().score(), 1e-12);
            Rank.Result rank = core.run(Rank.fastest(),
                new Rank.Input("alpha", List.of("alpha beta", "gamma"), 1)).await();
            assertEquals(0, rank.matches().getFirst().index());
        }

        // Give exiting platform threads a brief moment to terminate completely
        Thread.sleep(50);
        long liveRunThreads = Thread.getAllStackTraces().keySet().stream()
            .filter(t -> t.isAlive() && t.getName().startsWith("run-"))
            .count();
        assertEquals(0L, liveRunThreads, "No run-* threads should remain alive after all Runs awaited");
    }
}
