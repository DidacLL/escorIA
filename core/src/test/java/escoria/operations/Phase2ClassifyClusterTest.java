package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.Classify;
import escoria.families.Cluster;
import escoria.families.PreparedClassify;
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
import escoria.operations.ranking.OnnxVectorPrepare;
import escoria.operations.support.OnnxTextEncoder;
import escoria.protocol.ApplicationPaths;
import escoria.toolkit.ComputationalStateStore;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Phase2ClassifyClusterTest {

    private static Path ownedRoot;
    private static Core core;

    private final List<Path> trackedArtifacts = new ArrayList<>();

    @BeforeAll
    static void startCore() throws IOException {
        if (System.getProperty("escoria.root") == null) {
            ownedRoot = Files.createTempDirectory("escoria-phase2-cc-");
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

    private void track(String name, String kind) {
        trackedArtifacts.add(ApplicationPaths.INFORMATION.resolve("computational")
                .resolve(kind).resolve(name + ".bin"));
    }

    // -------------------------------------------------------------------------
    // 1. Classify (inline) substitutability & abstention checks
    // -------------------------------------------------------------------------

    static Stream<Class<? extends Operation<Classify.Input, Classify.Result>>> classifyImpls() {
        return Stream.of(
                NearestExampleClassifyRoutine.class,
                InlineNaiveBayesClassify.class,
                Classify.fastest(),
                Classify.best(),
                Classify.adaptive()
        );
    }

    @ParameterizedTest
    @MethodSource("classifyImpls")
    void classifyImplementationsAreSubstitutableAndAbstainCleanly(
            Class<? extends Operation<Classify.Input, Classify.Result>> impl) {
        var examples = List.of(
                new NaiveBayesFit.LabeledText("invoice payment overdue", "finance"),
                new NaiveBayesFit.LabeledText("quarterly budget balance", "finance"),
                new NaiveBayesFit.LabeledText("compiler memory deadlock", "engineering"),
                new NaiveBayesFit.LabeledText("kernel thread scheduling", "engineering")
        );

        Classify.Result finance = core.run(impl, new Classify.Input("invoice balance", examples)).await();
        assertFalse(finance.abstained());
        assertEquals("finance", finance.label());
        assertTrue(finance.score() > 0.0 && finance.score() <= 1.0);

        Classify.Result eng = core.run(impl, new Classify.Input("kernel deadlock", examples)).await();
        assertFalse(eng.abstained());
        assertEquals("engineering", eng.label());
        assertTrue(eng.score() > 0.0 && eng.score() <= 1.0);

        // Abstention on empty examples, blank text, null text, OOV text, and exact symmetric tie.
        assertAbstained(core.run(impl, new Classify.Input("invoice", List.of())).await());
        assertAbstained(core.run(impl, new Classify.Input("   ", examples)).await());
        assertAbstained(core.run(impl, new Classify.Input(null, examples)).await());
        assertAbstained(core.run(impl, new Classify.Input("xylophone platypus", examples)).await());

        var tiedExamples = List.of(
                new NaiveBayesFit.LabeledText("alpha shared", "classA"),
                new NaiveBayesFit.LabeledText("alpha shared", "classB")
        );
        assertAbstained(core.run(impl, new Classify.Input("alpha", tiedExamples)).await());

        assertThrows(IllegalArgumentException.class, () -> core.run(impl,
                new Classify.Input("test", List.of(new NaiveBayesFit.LabeledText("text", "  ")))).await());
    }

    // -------------------------------------------------------------------------
    // 2. PreparedClassify substitutability, RuleClassify, zero-refit NB & offline Centroid
    // -------------------------------------------------------------------------

    @Test
    void ruleClassifySupportsLiteralRegexMultiLabelConflictAndAbstention() {
        String modelName = uniqueName("rules", RuleClassify.KIND);
        RuleClassify.saveRules(modelName, List.of(
                new RuleClassify.Rule("finance", "invoice", false),
                new RuleClassify.Rule("engineering", "\\bERR-[0-9]{3}\\b", true)
        ));

        RuleClassify.Result litMatch = core.run(RuleClassify.class,
                new RuleClassify.Input("Unpaid INVOICE due today", modelName)).await();
        assertFalse(litMatch.abstained());
        assertEquals("finance", litMatch.label());
        assertEquals(1.0, litMatch.score(), 1e-9);

        RuleClassify.Result regexMatch = core.run(RuleClassify.class,
                new RuleClassify.Input("Failure code ERR-404 observed", modelName)).await();
        assertFalse(regexMatch.abstained());
        assertEquals("engineering", regexMatch.label());
        assertEquals(1.0, regexMatch.score(), 1e-9);

        // Multi-label match abstains rather than guessing.
        RuleClassify.Result conflict = core.run(RuleClassify.class,
                new RuleClassify.Input("invoice failed with ERR-500", modelName)).await();
        assertTrue(conflict.abstained());
        assertEquals("", conflict.label());
        assertEquals(0.0, conflict.score(), 1e-12);
        // No match or blank text abstains.
        assertTrue(core.run(RuleClassify.class,
                new RuleClassify.Input("unrelated note", modelName)).<RuleClassify.Result>await().abstained());
        assertTrue(core.run(RuleClassify.class,
                new RuleClassify.Input(" ", modelName)).<RuleClassify.Result>await().abstained());

        assertThrows(IllegalArgumentException.class, () ->
                RuleClassify.saveRules(modelName, List.of(new RuleClassify.Rule("x", "[unclosed", true))));
        assertThrows(IllegalArgumentException.class, () ->
                RuleClassify.saveRules(modelName, List.of(new RuleClassify.Rule(" ", "pattern", false))));
    }

    @Test
    void fittedNaiveBayesClassifyReusesRetainedModelWithoutRefitting() {
        String modelName = uniqueName("fitted-nb", NaiveBayesFit.KIND);
        var examples = List.of(
                new NaiveBayesFit.LabeledText("invoice payment overdue", "finance"),
                new NaiveBayesFit.LabeledText("quarterly budget balance", "finance"),
                new NaiveBayesFit.LabeledText("compiler memory deadlock", "engineering"),
                new NaiveBayesFit.LabeledText("kernel thread scheduling", "engineering")
        );
        core.run(NaiveBayesFit.class, new NaiveBayesFit.Input(modelName, examples)).await();

        for (String text : List.of("invoice balance", "kernel deadlock", "oov unknown", "  ")) {
            Classify.Result inline = core.run(InlineNaiveBayesClassify.class,
                    new Classify.Input(text, examples)).await();
            PreparedClassify.Result fitted = core.run(FittedNaiveBayesClassify.class,
                    new PreparedClassify.Input(text, modelName)).await();
            assertEquals(inline.abstained(), fitted.abstained());
            assertEquals(inline.label(), fitted.label());
            assertEquals(inline.score(), fitted.score(), 1e-12);
        }

        String tiedModel = uniqueName("tied-nb", NaiveBayesFit.KIND);
        core.run(NaiveBayesFit.class, new NaiveBayesFit.Input(tiedModel, List.of(
                new NaiveBayesFit.LabeledText("alpha", "A"),
                new NaiveBayesFit.LabeledText("alpha", "B")))).await();
        assertPreparedAbstained(core.run(FittedNaiveBayesClassify.class,
                new PreparedClassify.Input("alpha", tiedModel)).await());
    }

    @Test
    void centroidClassifyWorksOfflineAgainstRetainedVectorsAndValidatesCompatibility() throws IOException {
        String vecName = uniqueName("centroid-vecs", OnnxVectorPrepare.KIND);
        String modelName = uniqueName("centroid-model", VectorCentroidFit.KIND);
        String modelId = "offline-centroid-model";

        var store = new ComputationalStateStore();
        store.save(OnnxVectorPrepare.KIND, vecName,
                new ComputationalStateStore.Metadata(OnnxVectorPrepare.FORMAT, modelId, 3),
                new OnnxVectorPrepare.Vectors(
                        List.of("fin1", "eng1"),
                        OnnxVectorPrepare.Role.PASSAGE,
                        new float[][]{{1f, 0f, 0f}, {0f, 1f, 0f}}));
        core.run(VectorCentroidFit.class,
                new VectorCentroidFit.Input(modelName, vecName, List.of("finance", "engineering"))).await();

        PreparedClassify.Result finance = CentroidClassifyRoutine.classifyWithVector(
                core, new float[]{0.9f, 0.1f, 0f}, modelId, modelName);
        assertFalse(finance.abstained());
        assertEquals("finance", finance.label());
        assertTrue(finance.score() > 0.9 && finance.score() <= 1.0);

        // null expectedModelId skips modelId check.
        PreparedClassify.Result eng = CentroidClassifyRoutine.classifyWithVector(
                core, new float[]{0.0f, 1.0f, 0.0f}, null, modelName);
        assertFalse(eng.abstained());
        assertEquals("engineering", eng.label());

        // Orthogonal / negative cosine (<= 0.0) and exact tie abstain.
        assertPreparedAbstained(CentroidClassifyRoutine.classifyWithVector(
                core, new float[]{0.0f, 0.0f, 1.0f}, modelId, modelName));
        assertPreparedAbstained(CentroidClassifyRoutine.classifyWithVector(
                core, new float[]{-1.0f, -1.0f, 0.0f}, modelId, modelName));
        float invSqrt2 = (float) (1.0 / Math.sqrt(2.0));
        assertPreparedAbstained(CentroidClassifyRoutine.classifyWithVector(
                core, new float[]{invSqrt2, invSqrt2, 0.0f}, modelId, modelName));

        assertThrows(IllegalArgumentException.class, () ->
                CentroidClassifyRoutine.classifyWithVector(core, new float[]{1f, 0f, 0f}, "other-model", modelName));
        assertThrows(IllegalArgumentException.class, () ->
                CentroidClassifyRoutine.classifyWithVector(core, new float[]{1f, 0f}, modelId, modelName));
    }

    @Test
    void preparedClassifySelectorsAndSubstitutability() {
        assertEquals(FittedNaiveBayesClassify.class, PreparedClassify.fastest());
        assertEquals(FittedNaiveBayesClassify.class, PreparedClassify.adaptive());
        if (!OnnxTextEncoder.isConfigured()) {
            assertEquals(FittedNaiveBayesClassify.class, PreparedClassify.best());
        } else {
            assertEquals(CentroidClassifyRoutine.class, PreparedClassify.best());
        }

        String nbName = uniqueName("shared-prep-cls", NaiveBayesFit.KIND);
        core.run(NaiveBayesFit.class, new NaiveBayesFit.Input(nbName, List.of(
                new NaiveBayesFit.LabeledText("invoice payment", "finance"),
                new NaiveBayesFit.LabeledText("kernel thread", "engineering")
        ))).await();

        assertEquals(FittedNaiveBayesClassify.class, PreparedClassify.forModel(nbName));
        assertThrows(IllegalArgumentException.class, () -> PreparedClassify.forModel("no-such-model-" + nbName));

        for (var impl : List.of(FittedNaiveBayesClassify.class,
                PreparedClassify.fastest(), PreparedClassify.adaptive(), PreparedClassify.forModel(nbName))) {
            PreparedClassify.Result r1 = core.run(impl, new PreparedClassify.Input("invoice", nbName)).await();
            assertFalse(r1.abstained());
            assertEquals("finance", r1.label());
            assertPreparedAbstained(core.run(impl, new PreparedClassify.Input(" ", nbName)).await());
        }

        if (!OnnxTextEncoder.isConfigured()) {
            String centName = uniqueName("cent-unconf", VectorCentroidFit.KIND);
            String vecName = uniqueName("cent-unconf-v", OnnxVectorPrepare.KIND);
            try {
                new ComputationalStateStore().save(OnnxVectorPrepare.KIND, vecName,
                        new ComputationalStateStore.Metadata(OnnxVectorPrepare.FORMAT, "m1", 2),
                        new OnnxVectorPrepare.Vectors(List.of("a"), OnnxVectorPrepare.Role.PASSAGE,
                                new float[][]{{1f, 0f}}));
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
            core.run(VectorCentroidFit.class, new VectorCentroidFit.Input(centName, vecName, List.of("L"))).await();
            assertThrows(IllegalStateException.class, () -> PreparedClassify.forModel(centName));
            assertThrows(IllegalStateException.class, () ->
                    core.run(CentroidClassifyRoutine.class, new PreparedClassify.Input("a", centName)).await());
        }
    }

    // -------------------------------------------------------------------------
    // 3. Cluster & VectorCluster substitutability, merging & deterministic k-means
    // -------------------------------------------------------------------------

    static Stream<Class<? extends Operation<Cluster.Input, Cluster.Result>>> clusterImpls() {
        return Stream.of(
                ExactGroup.class,
                SimilarityGraphClusterRoutine.class,
                Cluster.fastest(),
                Cluster.best(),
                Cluster.adaptive()
        );
    }

    @ParameterizedTest
    @MethodSource("clusterImpls")
    void clusterImplementationsAreSubstitutableAndMaintainOrderingInvariants(
            Class<? extends Operation<Cluster.Input, Cluster.Result>> impl) {
        assertEquals(ExactGroup.class, Cluster.fastest());
        assertEquals(SimilarityGraphClusterRoutine.class, Cluster.best());
        assertEquals(SimilarityGraphClusterRoutine.class, Cluster.adaptive());

        // Empty items -> empty groups.
        Cluster.Result empty = core.run(impl, new Cluster.Input(List.of(), 0, 0.5)).await();
        assertTrue(empty.groups().isEmpty());

        // Uncapped clustering (maxClusters == 0) groups exact normalized duplicates cleanly.
        var items = List.of("Alpha Beta", "alpha   beta", "Gamma Delta", "Epsilon Zeta");
        Cluster.Result uncapped = core.run(impl, new Cluster.Input(items, 0, 0.8)).await();
        assertClusterInvariants(items.size(), uncapped.groups());
        assertEquals(3, uncapped.groups().size());
        assertEquals(List.of(0, 1), uncapped.groups().get(0).itemIndices());

        // Capped clustering (maxClusters > 0) merges down to <= maxClusters.
        Cluster.Result capped = core.run(impl, new Cluster.Input(items, 2, 0.8)).await();
        assertClusterInvariants(items.size(), capped.groups());
        assertTrue(capped.groups().size() <= 2);

        // Input validation rejections.
        assertThrows(IllegalArgumentException.class, () -> core.run(impl, null).await());
        assertThrows(IllegalArgumentException.class, () ->
                core.run(impl, new Cluster.Input(null, 0, 0.5)).await());
        var withNull = new ArrayList<String>();
        withNull.add("a");
        withNull.add(null);
        assertThrows(IllegalArgumentException.class, () ->
                core.run(impl, new Cluster.Input(withNull, 0, 0.5)).await());
        assertThrows(IllegalArgumentException.class, () ->
                core.run(impl, new Cluster.Input(items, -1, 0.5)).await());
        assertThrows(IllegalArgumentException.class, () ->
                core.run(impl, new Cluster.Input(items, 0, -0.01)).await());
        assertThrows(IllegalArgumentException.class, () ->
                core.run(impl, new Cluster.Input(items, 0, 1.01)).await());
        assertThrows(IllegalArgumentException.class, () ->
                core.run(impl, new Cluster.Input(items, 0, Double.NaN)).await());
    }

    @Test
    void similarityGraphClusterGroupsLexicallyAdjacentItemsBeforeExactGroup() {
        var items = List.of("red apple pie", "red apple tart", "blue ocean wave");
        Cluster.Result sim = core.run(SimilarityGraphClusterRoutine.class,
                new Cluster.Input(items, 0, 0.5)).await();
        assertClusterInvariants(items.size(), sim.groups());
        assertEquals(2, sim.groups().size());
        assertEquals(List.of(0, 1), sim.groups().get(0).itemIndices());
        assertEquals(List.of(2), sim.groups().get(1).itemIndices());
    }

    @Test
    void vectorKMeansClusterRunsDeterministicallyOfflineOverPreparedVectors() throws IOException {
        String colPassage = uniqueName("kmeans-p", OnnxVectorPrepare.KIND);
        String colQuery = uniqueName("kmeans-q", OnnxVectorPrepare.KIND);
        var store = new ComputationalStateStore();

        float[][] vectors = {
                {1.0f, 0.0f, 0.0f},
                {0.98f, 0.199f, 0.0f},
                {0.0f, 1.0f, 0.0f},
                {0.199f, 0.98f, 0.0f}
        };
        var items = List.of("a1", "a2", "b1", "b2");
        store.save(OnnxVectorPrepare.KIND, colPassage,
                new ComputationalStateStore.Metadata(OnnxVectorPrepare.FORMAT, "m1", 3),
                new OnnxVectorPrepare.Vectors(items, OnnxVectorPrepare.Role.PASSAGE, vectors));
        store.save(OnnxVectorPrepare.KIND, colQuery,
                new ComputationalStateStore.Metadata(OnnxVectorPrepare.FORMAT, "m1", 3),
                new OnnxVectorPrepare.Vectors(items, OnnxVectorPrepare.Role.QUERY, vectors));

        Cluster.Result res1 = core.run(VectorKMeansCluster.class,
                new VectorKMeansCluster.Input(colPassage, 2)).await();
        Cluster.Result res2 = core.run(VectorKMeansCluster.class,
                new VectorKMeansCluster.Input(colPassage, 2)).await();
        assertClusterInvariants(4, res1.groups());
        assertEquals(2, res1.groups().size());
        assertEquals(List.of(0, 1), res1.groups().get(0).itemIndices());
        assertEquals(List.of(2, 3), res1.groups().get(1).itemIndices());
        assertEquals(res1, res2);

        // QUERY role also accepted without re-encoding.
        Cluster.Result queryRes = core.run(VectorKMeansCluster.class,
                new VectorKMeansCluster.Input(colQuery, 2)).await();
        assertEquals(res1, queryRes);

        // k validation: k < 1 or k > itemCount rejected.
        assertThrows(IllegalArgumentException.class, () ->
                core.run(VectorKMeansCluster.class, new VectorKMeansCluster.Input(colPassage, 0)).await());
        assertThrows(IllegalArgumentException.class, () ->
                core.run(VectorKMeansCluster.class, new VectorKMeansCluster.Input(colPassage, 5)).await());
    }

    private static void assertAbstained(Classify.Result result) {
        assertTrue(result.abstained());
        assertEquals("", result.label());
        assertEquals(0.0, result.score(), 1e-12);
    }

    private static void assertPreparedAbstained(PreparedClassify.Result result) {
        assertTrue(result.abstained());
        assertEquals("", result.label());
        assertEquals(0.0, result.score(), 1e-12);
    }

    private static void assertClusterInvariants(int itemCount, List<Cluster.Group> groups) {
        var seen = new HashSet<Integer>();
        int prevSmallest = -1;
        for (int expectedId = 0; expectedId < groups.size(); expectedId++) {
            Cluster.Group g = groups.get(expectedId);
            assertEquals(expectedId, g.groupId());
            assertFalse(g.itemIndices().isEmpty());
            int prevIdx = -1;
            for (int idx : g.itemIndices()) {
                assertTrue(idx >= 0 && idx < itemCount);
                assertTrue(idx > prevIdx);
                assertTrue(seen.add(idx));
                prevIdx = idx;
            }
            assertTrue(g.itemIndices().get(0) > prevSmallest);
            prevSmallest = g.itemIndices().get(0);
        }
        assertEquals(Set.of(), missingIndices(itemCount, seen));
    }

    private static Set<Integer> missingIndices(int n, Set<Integer> seen) {
        var missing = new HashSet<Integer>();
        for (int i = 0; i < n; i++) {
            if (!seen.contains(i)) {
                missing.add(i);
            }
        }
        return missing;
    }
}
