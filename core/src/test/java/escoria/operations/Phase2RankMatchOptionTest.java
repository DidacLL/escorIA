package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.OptionResolve;
import escoria.families.PairAssignment;
import escoria.families.PreparedRank;
import escoria.families.Rank;
import escoria.operations.matching.ExactKeyMatch;
import escoria.operations.matching.GreedyWeightedMatch;
import escoria.operations.matching.WeightedMatch;
import escoria.routines.ranking.FuzzyRankRoutine;
import escoria.operations.ranking.LexicalIndexPrepare;
import escoria.operations.ranking.LexicalRank;
import escoria.operations.ranking.OnnxVectorPrepare;
import escoria.operations.ranking.PreparedLexicalRank;
import escoria.routines.ranking.PreparedVectorRankRoutine;
import escoria.routines.ranking.VectorRankRoutine;
import escoria.operations.reference.ExactAliasResolve;
import escoria.routines.reference.SimilarityOptionResolveRoutine;
import escoria.operations.support.OnnxTextEncoder;
import escoria.protocol.ApplicationPaths;
import escoria.routines.reference.CascadeOptionResolveRoutine;
import escoria.routines.ranking.HybridRankRoutine;
import escoria.routines.ranking.PreparedHybridRankRoutine;
import escoria.routines.matching.SimilarityAssignmentRoutine;
import escoria.routines.matching.VectorSimilarityAssignmentRoutine;
import escoria.toolkit.ComputationalStateStore;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Phase2RankMatchOptionTest {

    private static Path ownedRoot;
    private static Core core;

    private final List<Path> trackedArtifacts = new ArrayList<>();

    @BeforeAll
    static void startCore() throws IOException {
        if (System.getProperty("escoria.root") == null) {
            ownedRoot = Files.createTempDirectory("escoria-phase2-rmo-");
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
    // 1. Rank (inline) substitutability & selectors
    // -------------------------------------------------------------------------

    static Stream<Class<? extends Operation<Rank.Input, Rank.Result>>> rankImpls() {
        var list = new ArrayList<Class<? extends Operation<Rank.Input, Rank.Result>>>();
        list.add(LexicalRank.class);
        list.add(FuzzyRankRoutine.class);
        list.add(Rank.fastest());
        list.add(Rank.best());
        list.add(Rank.adaptive());
        if (OnnxTextEncoder.isConfigured()) {
            list.add(VectorRankRoutine.class);
            list.add(HybridRankRoutine.class);
        }
        return list.stream();
    }

    @ParameterizedTest
    @MethodSource("rankImpls")
    void rankImplementationsAreStrictlySubstitutable(
            Class<? extends Operation<Rank.Input, Rank.Result>> impl) {
        var candidates = List.of(
                "invoice payment terms",
                "quarterly audit checklist",
                "invoice payment schedule",
                "unrelated hardware manual"
        );
        Rank.Result top2 = core.run(impl, new Rank.Input("invoice payment", candidates, 2)).await();
        assertEquals(2, top2.matches().size());
        assertRankInvariants(candidates, top2.matches());

        // Nonpositive topK requests all candidates.
        Rank.Result all = core.run(impl, new Rank.Input("invoice payment", candidates, 0)).await();
        assertEquals(candidates.size(), all.matches().size());
        assertRankInvariants(candidates, all.matches());

        // Duplicate candidates keep distinct original indices and input order on ties.
        var duplicates = List.of("alpha beta", "alpha beta");
        Rank.Result dupResult = core.run(impl, new Rank.Input("alpha", duplicates, 0)).await();
        assertEquals(2, dupResult.matches().size());
        assertEquals(0, dupResult.matches().get(0).index());
        assertEquals(1, dupResult.matches().get(1).index());

        // Empty candidate list produces empty matches.
        Rank.Result empty = core.run(impl, new Rank.Input("query", List.of(), 5)).await();
        assertTrue(empty.matches().isEmpty());
    }

    @Test
    void rankSelectorsAndUnconfiguredDenseStrategies() {
        assertEquals(LexicalRank.class, Rank.fastest());
        if (!OnnxTextEncoder.isConfigured()) {
            assertEquals(LexicalRank.class, Rank.best());
            assertEquals(LexicalRank.class, Rank.adaptive());
            assertEquals(LexicalRank.class, Rank.adaptive(core));
            var input = new Rank.Input("query", List.of("candidate one"), 1);
            assertThrows(IllegalStateException.class, () -> core.run(VectorRankRoutine.class, input).await());
            assertThrows(IllegalStateException.class, () -> core.run(HybridRankRoutine.class, input).await());
        } else {
            assertEquals(HybridRankRoutine.class, Rank.best());
            if (Runtime.getRuntime().availableProcessors() >= 2) {
                assertEquals(HybridRankRoutine.class, Rank.adaptive());
            } else {
                assertEquals(LexicalRank.class, Rank.adaptive());
            }
            assertEquals(
                    OnnxTextEncoder.isAdaptiveCandidate(core, 2)
                            ? HybridRankRoutine.class
                            : LexicalRank.class,
                    Rank.adaptive(core));
        }
    }

    // -------------------------------------------------------------------------
    // 2. PreparedRank substitutability & offline shortlist/zero-reencode checks
    // -------------------------------------------------------------------------

    static Stream<Class<? extends Operation<PreparedRank.Input, PreparedRank.Result>>> preparedRankOfflineImpls() {
        var list = new ArrayList<Class<? extends Operation<PreparedRank.Input, PreparedRank.Result>>>();
        list.add(PreparedLexicalRank.class);
        list.add(PreparedRank.fastest());
        if (!OnnxTextEncoder.isConfigured()) {
            list.add(PreparedRank.best());
            list.add(PreparedRank.adaptive());
        }
        return list.stream();
    }

    @ParameterizedTest
    @MethodSource("preparedRankOfflineImpls")
    void preparedRankLexicalAndDefaultSelectorsAreSubstitutable(
            Class<? extends Operation<PreparedRank.Input, PreparedRank.Result>> impl) {
        String col = uniqueName("prep-rank", LexicalIndexPrepare.KIND);
        var items = List.of("alpha beta", "gamma delta", "alpha gamma beta");
        core.run(LexicalIndexPrepare.class, new LexicalIndexPrepare.Input(col, items)).await();

        PreparedRank.Result top2 = core.run(impl, new PreparedRank.Input("alpha beta", col, 2)).await();
        assertEquals(2, top2.matches().size());
        assertRankInvariants(items, top2.matches());

        PreparedRank.Result all = core.run(impl, new PreparedRank.Input("alpha beta", col, 0)).await();
        assertEquals(3, all.matches().size());
        assertRankInvariants(items, all.matches());
    }

    @Test
    void composedLexicalRankUsesTheSnapshotEvenAfterTheNamedCollectionChanges() throws IOException {
        String collection = uniqueName("prep-snapshot", LexicalIndexPrepare.KIND);
        var originalItems = List.of("project architecture", "technical decisions");
        core.run(LexicalIndexPrepare.class, new LexicalIndexPrepare.Input(collection, originalItems)).await();
        var store = ComputationalStateStore.forApplicationRoot(core.getRoot());
        var snapshot = store.load(LexicalIndexPrepare.KIND, collection,
            LexicalIndexPrepare.METADATA, LexicalIndexPrepare.Index.class);
        var lexical = new PreparedLexicalRank(core, collection, snapshot);

        core.run(LexicalIndexPrepare.class,
            new LexicalIndexPrepare.Input(collection, List.of("new collection"))).await();

        var input = new PreparedRank.Input("architecture", collection, 1);
        PreparedRank.Result retained = core.run(lexical, input).await();
        PreparedRank.Result current = core.run(PreparedLexicalRank.class, input).await();
        assertEquals("project architecture", retained.matches().getFirst().text());
        assertEquals("new collection", current.matches().getFirst().text());
    }

    @Test
    void preparedVectorRankAndHybridRoutineWorkOfflineWithoutReencoding() throws IOException {
        String col = uniqueName("prep-hybrid", LexicalIndexPrepare.KIND);
        trackedArtifacts.add(ApplicationPaths.INFORMATION.resolve("computational")
                .resolve(OnnxVectorPrepare.KIND).resolve(col + ".bin"));

        // 40 items so shortlistSize = min(40, max(32, 4*2)) = 32 excludes the last item when topK=2.
        var items = new ArrayList<String>(40);
        float[][] vectors = new float[40][];
        for (int i = 0; i < 39; i++) {
            items.add("invoice budget item " + i);
            vectors[i] = new float[]{0.0f, 1.0f, 0.0f};
        }
        // Item 39 has zero lexical overlap with "invoice budget", yet exact vector match [1, 0, 0].
        items.add("zzz qqq unmatched");
        vectors[39] = new float[]{1.0f, 0.0f, 0.0f};
        // Item 5 has lexical overlap AND moderate cosine similarity [0.8, 0.6, 0].
        vectors[5] = new float[]{0.8f, 0.6f, 0.0f};

        core.run(LexicalIndexPrepare.class, new LexicalIndexPrepare.Input(col, items)).await();
        String modelId = "offline-model-1";
        var store = new ComputationalStateStore();
        store.save(OnnxVectorPrepare.KIND, col,
                new ComputationalStateStore.Metadata(OnnxVectorPrepare.FORMAT, modelId, 3),
                new OnnxVectorPrepare.Vectors(items, OnnxVectorPrepare.Role.PASSAGE, vectors));

        float[] queryVec = {1.0f, 0.0f, 0.0f};

        // PreparedVectorRankRoutine scans all stored vectors without encoder -> item 39 ranks #1.
        PreparedRank.Result vecTop2 = PreparedVectorRankRoutine.rankWithVector(core, queryVec, modelId, col, 2);
        assertEquals(2, vecTop2.matches().size());
        assertEquals(39, vecTop2.matches().get(0).index());
        assertEquals(1.0, vecTop2.matches().get(0).score(), 1e-6);
        assertEquals(5, vecTop2.matches().get(1).index());

        // null expectedModelId skips modelId equality check while validating dimensions & PASSAGE role.
        PreparedRank.Result vecNullModel = PreparedVectorRankRoutine.rankWithVector(core, queryVec, null, col, 1);
        assertEquals(39, vecNullModel.matches().get(0).index());

        // PreparedHybridRankRoutine shortlists 32 lexical matches -> excludes item 39, so item 5 ranks #1!
        PreparedRank.Result hybridTop2 = PreparedHybridRankRoutine.rankWithVector(
                core, "invoice budget", queryVec, modelId, col, 2);
        assertEquals(2, hybridTop2.matches().size());
        assertEquals(5, hybridTop2.matches().get(0).index());
        assertTrue(hybridTop2.matches().stream().noneMatch(m -> m.index() == 39));

        // topK <= 0 sets shortlist to full corpus (40) -> item 39 is included and ranks #1.
        PreparedRank.Result hybridAll = PreparedHybridRankRoutine.rankWithVector(
                core, "invoice budget", queryVec, modelId, col, 0);
        assertEquals(40, hybridAll.matches().size());
        assertEquals(39, hybridAll.matches().get(0).index());

        // ModelId and dimension mismatch rejections.
        assertThrows(IllegalArgumentException.class, () ->
                PreparedVectorRankRoutine.rankWithVector(core, queryVec, "wrong-model", col, 2));
        assertThrows(IllegalArgumentException.class, () ->
                PreparedHybridRankRoutine.rankWithVector(core, "invoice", new float[]{1f, 0f}, modelId, col, 2));

        // Mismatched lexical vs vector corpus consistency check in PreparedHybridRankRoutine.
        String mismatchedCol = uniqueName("prep-mismatch", LexicalIndexPrepare.KIND);
        trackedArtifacts.add(ApplicationPaths.INFORMATION.resolve("computational")
                .resolve(OnnxVectorPrepare.KIND).resolve(mismatchedCol + ".bin"));
        core.run(LexicalIndexPrepare.class,
                new LexicalIndexPrepare.Input(mismatchedCol, List.of("different text", "another"))).await();
        store.save(OnnxVectorPrepare.KIND, mismatchedCol,
                new ComputationalStateStore.Metadata(OnnxVectorPrepare.FORMAT, modelId, 2),
                new OnnxVectorPrepare.Vectors(
                        List.of("different text", "other"),
                        OnnxVectorPrepare.Role.PASSAGE,
                        new float[][]{{1f, 0f}, {0f, 1f}}));
        assertThrows(IllegalArgumentException.class, () ->
                PreparedHybridRankRoutine.rankWithVector(core, "different", new float[]{1f, 0f}, null, mismatchedCol, 2));

        // QUERY role rejected for passage retrieval.
        String queryRoleCol = uniqueName("prep-query-role", OnnxVectorPrepare.KIND);
        store.save(OnnxVectorPrepare.KIND, queryRoleCol,
                new ComputationalStateStore.Metadata(OnnxVectorPrepare.FORMAT, modelId, 2),
                new OnnxVectorPrepare.Vectors(List.of("a"), OnnxVectorPrepare.Role.QUERY, new float[][]{{1f, 0f}}));
        assertThrows(IllegalArgumentException.class, () ->
                PreparedVectorRankRoutine.rankWithVector(core, new float[]{1f, 0f}, null, queryRoleCol, 1));
    }

    @Test
    void preparedRankLiveOnnxOrUnconfiguredCheck() throws IOException {
        String col = uniqueName("prep-onnx", LexicalIndexPrepare.KIND);
        trackedArtifacts.add(ApplicationPaths.INFORMATION.resolve("computational")
                .resolve(OnnxVectorPrepare.KIND).resolve(col + ".bin"));
        var items = List.of("alpha passage", "beta passage");
        core.run(LexicalIndexPrepare.class, new LexicalIndexPrepare.Input(col, items)).await();

        if (!OnnxTextEncoder.isConfigured()) {
            assertEquals(PreparedLexicalRank.class, PreparedRank.best());
            assertEquals(PreparedLexicalRank.class, PreparedRank.adaptive());
            new ComputationalStateStore().save(OnnxVectorPrepare.KIND, col,
                    new ComputationalStateStore.Metadata(OnnxVectorPrepare.FORMAT, "m1", 2),
                    new OnnxVectorPrepare.Vectors(items, OnnxVectorPrepare.Role.PASSAGE,
                            new float[][]{{1f, 0f}, {0f, 1f}}));
            assertThrows(IllegalStateException.class, () ->
                    core.run(PreparedVectorRankRoutine.class, new PreparedRank.Input("alpha", col, 1)).await());
            assertThrows(IllegalStateException.class, () ->
                    core.run(PreparedHybridRankRoutine.class, new PreparedRank.Input("alpha", col, 1)).await());
        } else {
            assertEquals(PreparedVectorRankRoutine.class, PreparedRank.best());
            assertEquals(PreparedHybridRankRoutine.class, PreparedRank.adaptive());
            core.run(OnnxVectorPrepare.class,
                    new OnnxVectorPrepare.Input(col, items, OnnxVectorPrepare.Role.PASSAGE)).await();
            PreparedRank.Result res = core.run(PreparedRank.best(),
                    new PreparedRank.Input("alpha", col, 2)).await();
            assertEquals(2, res.matches().size());
            assertRankInvariants(items, res.matches());
        }
    }

    // -------------------------------------------------------------------------
    // 3. PairAssignment, WeightedMatch oracle, and Similarity routines
    // -------------------------------------------------------------------------

    static Stream<Class<? extends Operation<PairAssignment.Input, PairAssignment.Result>>> pairAssignmentImpls() {
        return Stream.of(
                GreedyWeightedMatch.class,
                WeightedMatch.class,
                PairAssignment.fastest(),
                PairAssignment.best(),
                PairAssignment.adaptive()
        );
    }

    @ParameterizedTest
    @MethodSource("pairAssignmentImpls")
    void pairAssignmentImplementationsShareStrictLspContract(
            Class<? extends Operation<PairAssignment.Input, PairAssignment.Result>> impl) {
        // Semantically independent opaque IDs (left and right share no names).
        var left = List.of("task-1", "task-2", "task-3");
        var right = List.of("worker-A", "worker-B", "worker-C");
        var weights = List.of(
                new PairAssignment.PairWeight("task-1", "worker-A", 0.9),
                new PairAssignment.PairWeight("task-1", "worker-B", 0.2),
                new PairAssignment.PairWeight("task-2", "worker-B", 0.8),
                new PairAssignment.PairWeight("task-3", "worker-C", 0.7)
        );
        var input = new PairAssignment.Input(left, right, weights);
        PairAssignment.Result result = core.run(impl, input).await();

        assertValidAssignment(left, right, weights, result);
        assertEquals(3, result.matches().size());
        assertTrue(result.matches().stream().anyMatch(m -> m.left().equals("task-1") && m.right().equals("worker-A")));
        assertTrue(result.matches().stream().anyMatch(m -> m.left().equals("task-2") && m.right().equals("worker-B")));
        assertTrue(result.matches().stream().anyMatch(m -> m.left().equals("task-3") && m.right().equals("worker-C")));
    }

    @Test
    void exactKeyMatchPairsNormalizedEqualKeysStandalone() {
        var left = List.of("Same", "Other", "UnmatchedL");
        var right = List.of("same ", "other", "UnmatchedR");
        PairAssignment.Result res = core.run(ExactKeyMatch.class,
                new ExactKeyMatch.Input(left, right)).await();

        assertEquals(2, res.matches().size());
        assertEquals(2.0, res.totalWeight(), 1e-12);
        assertEquals(List.of("UnmatchedL"), res.unmatchedLeft());
        assertEquals(List.of("UnmatchedR"), res.unmatchedRight());
    }

    @Test
    void weightedMatchBeatsGreedyCounterexampleAndMatchesExhaustiveSmallGraphOracle() {
        // Classic greedy counterexample: Greedy picks (L1, R1)=5.0; optimal picks (L1, R2)+(L2, R1)=8.0.
        var counter = new PairAssignment.Input(
                List.of("L1", "L2"),
                List.of("R1", "R2"),
                List.of(
                        new PairAssignment.PairWeight("L1", "R1", 5.0),
                        new PairAssignment.PairWeight("L1", "R2", 4.0),
                        new PairAssignment.PairWeight("L2", "R1", 4.0)
                ));
        PairAssignment.Result greedyCounter = core.run(GreedyWeightedMatch.class, counter).await();
        PairAssignment.Result optimalCounter = core.run(WeightedMatch.class, counter).await();
        assertEquals(5.0, greedyCounter.totalWeight(), 1e-9);
        assertEquals(8.0, optimalCounter.totalWeight(), 1e-9);

        // Exhaustive brute-force oracle on 20 deterministic random 4x4 bipartite graphs.
        var rng = new Random(20261220L);
        var left = List.of("L0", "L1", "L2", "L3");
        var right = List.of("R0", "R1", "R2", "R3");
        for (int trial = 0; trial < 20; trial++) {
            double[][] matrix = new double[4][4];
            var weights = new ArrayList<PairAssignment.PairWeight>();
            for (int i = 0; i < 4; i++) {
                for (int j = 0; j < 4; j++) {
                    if (rng.nextDouble() < 0.75) {
                        double w = 0.1 + Math.round(rng.nextDouble() * 100.0) / 10.0;
                        matrix[i][j] = w;
                        weights.add(new PairAssignment.PairWeight(left.get(i), right.get(j), w));
                    }
                }
            }
            var input = new PairAssignment.Input(left, right, weights);
            PairAssignment.Result greedy = core.run(GreedyWeightedMatch.class, input).await();
            PairAssignment.Result optimal = core.run(WeightedMatch.class, input).await();
            assertValidAssignment(left, right, weights, greedy);
            assertValidAssignment(left, right, weights, optimal);

            double bruteOptimum = bruteForceMaxMatching(matrix, 0, new boolean[4]);
            assertEquals(bruteOptimum, optimal.totalWeight(), 1e-9);
            assertTrue(optimal.totalWeight() + 1e-9 >= greedy.totalWeight());
        }
    }

    @Test
    void similarityAssignmentRoutinesComputeWeightsAndValidateInputs() throws IOException {
        PairAssignment.Result lexicalAssign = core.run(SimilarityAssignmentRoutine.class,
                new SimilarityAssignmentRoutine.Input(
                        List.of("red apple pie", "blue ocean wave"),
                        List.of("ocean blue tide", "apple tart red"),
                        0.2)).await();
        assertEquals(2, lexicalAssign.matches().size());
        assertTrue(lexicalAssign.totalWeight() > 0.4);

        assertThrows(IllegalArgumentException.class, () -> core.run(SimilarityAssignmentRoutine.class,
                new SimilarityAssignmentRoutine.Input(List.of("a"), List.of("b"), 0.0)).await());
        assertThrows(IllegalArgumentException.class, () -> core.run(SimilarityAssignmentRoutine.class,
                new SimilarityAssignmentRoutine.Input(List.of("a"), List.of("b"), Double.NaN)).await());

        // Offline VectorSimilarityAssignmentRoutine without encoder.
        String leftCol = uniqueName("vec-left", OnnxVectorPrepare.KIND);
        String rightCol = uniqueName("vec-right", OnnxVectorPrepare.KIND);
        String otherModelCol = uniqueName("vec-other", OnnxVectorPrepare.KIND);
        var store = new ComputationalStateStore();
        store.save(OnnxVectorPrepare.KIND, leftCol,
                new ComputationalStateStore.Metadata(OnnxVectorPrepare.FORMAT, "m1", 2),
                new OnnxVectorPrepare.Vectors(List.of("L0", "L1"), OnnxVectorPrepare.Role.PASSAGE,
                        new float[][]{{1f, 0f}, {0f, 1f}}));
        store.save(OnnxVectorPrepare.KIND, rightCol,
                new ComputationalStateStore.Metadata(OnnxVectorPrepare.FORMAT, "m1", 2),
                new OnnxVectorPrepare.Vectors(List.of("R0", "R1"), OnnxVectorPrepare.Role.QUERY,
                        new float[][]{{0f, 1f}, {1f, 0f}}));
        store.save(OnnxVectorPrepare.KIND, otherModelCol,
                new ComputationalStateStore.Metadata(OnnxVectorPrepare.FORMAT, "m2", 2),
                new OnnxVectorPrepare.Vectors(List.of("X0"), OnnxVectorPrepare.Role.PASSAGE,
                        new float[][]{{1f, 0f}}));

        PairAssignment.Result vecAssign = core.run(VectorSimilarityAssignmentRoutine.class,
                new VectorSimilarityAssignmentRoutine.Input(leftCol, rightCol, 0.5)).await();
        assertEquals(2.0, vecAssign.totalWeight(), 1e-9);
        assertEquals(2, vecAssign.matches().size());

        assertThrows(IllegalArgumentException.class, () -> core.run(VectorSimilarityAssignmentRoutine.class,
                new VectorSimilarityAssignmentRoutine.Input(leftCol, otherModelCol, 0.5)).await());
        assertThrows(IllegalArgumentException.class, () -> core.run(VectorSimilarityAssignmentRoutine.class,
                new VectorSimilarityAssignmentRoutine.Input(leftCol, rightCol, -0.1)).await());
    }

    // -------------------------------------------------------------------------
    // 4. OptionResolve substitutability, margin ambiguity & cascade short-circuit
    // -------------------------------------------------------------------------

    static Stream<Class<? extends Operation<OptionResolve.Input, OptionResolve.Result>>> optionResolveImpls() {
        return Stream.of(
                ExactAliasResolve.class,
                SimilarityOptionResolveRoutine.class,
                CascadeOptionResolveRoutine.class,
                OptionResolve.fastest(),
                OptionResolve.best(),
                OptionResolve.adaptive()
        );
    }

    @ParameterizedTest
    @MethodSource("optionResolveImpls")
    void optionResolveImplementationsAreSubstitutable(
            Class<? extends Operation<OptionResolve.Input, OptionResolve.Result>> impl) {
        var options = List.of(
                new OptionResolve.Option("opt-a", "Quarterly Report", List.of("QTR", "Quarterly")),
                new OptionResolve.Option("opt-b", "Annual Summary", List.of("Yearly")),
                new OptionResolve.Option("opt-c", "Shared Tag", List.of("Common")),
                new OptionResolve.Option("opt-d", "Other Tag", List.of("Common"))
        );

        OptionResolve.Result selected = core.run(impl, new OptionResolve.Input("  qtr ", options)).await();
        assertEquals(OptionResolve.Status.SELECTED, selected.status());
        assertEquals("opt-a", selected.optionId());

        OptionResolve.Result ambiguous = core.run(impl, new OptionResolve.Input("Common", options)).await();
        assertEquals(OptionResolve.Status.AMBIGUOUS, ambiguous.status());
        assertNull(ambiguous.optionId());
        assertEquals(Set.of("opt-c", "opt-d"), Set.copyOf(ambiguous.ambiguousIds()));

        OptionResolve.Result blank = core.run(impl, new OptionResolve.Input("   ", options)).await();
        assertEquals(OptionResolve.Status.UNRESOLVED, blank.status());

        OptionResolve.Result unknown = core.run(impl,
                new OptionResolve.Input("zzzzzzzzzz unrelated token", options)).await();
        assertEquals(OptionResolve.Status.UNRESOLVED, unknown.status());
    }

    @Test
    void similarityOptionResolveMarginAndCascadeShortCircuiting() {
        // Typo above threshold (0.72) with clear margin (>= 0.05) resolves via Similarity & Cascade, not Exact.
        var typoOptions = List.of(
                new OptionResolve.Option("opt-1", "Quarterly Report", List.of()),
                new OptionResolve.Option("opt-2", "Hardware Manual", List.of())
        );
        var typoInput = new OptionResolve.Input("Quarterly Repotr", typoOptions);
        assertEquals(OptionResolve.Status.UNRESOLVED, core.run(ExactAliasResolve.class, typoInput)
                .<OptionResolve.Result>await().status());

        OptionResolve.Result simRes = core.run(SimilarityOptionResolveRoutine.class, typoInput).await();
        assertEquals(OptionResolve.Status.SELECTED, simRes.status());
        assertEquals("opt-1", simRes.optionId());

        OptionResolve.Result cascadeRes = core.run(CascadeOptionResolveRoutine.class, typoInput).await();
        assertEquals(OptionResolve.Status.SELECTED, cascadeRes.status());
        assertEquals("opt-1", cascadeRes.optionId());

        // Ambiguity margin check: two close options within 0.05 margin yield AMBIGUOUS.
        var closeOptions = List.of(
                new OptionResolve.Option("c1", "Invoice 2025A", List.of()),
                new OptionResolve.Option("c2", "Invoice 2025B", List.of())
        );
        OptionResolve.Result nearTie = core.run(SimilarityOptionResolveRoutine.class,
                new OptionResolve.Input("Invoice 2025C", closeOptions)).await();
        assertEquals(OptionResolve.Status.AMBIGUOUS, nearTie.status());
        assertEquals(Set.of("c1", "c2"), Set.copyOf(nearTie.ambiguousIds()));

        // Cascade short-circuit check: if ExactAliasResolve is AMBIGUOUS, Cascade must return AMBIGUOUS
        // immediately without falling through to SimilarityOptionResolveRoutine.
        var exactAmbigOptions = List.of(
                new OptionResolve.Option("e1", "Target", List.of("alias")),
                new OptionResolve.Option("e2", "Completely Different Name", List.of("alias"))
        );
        OptionResolve.Result exactAmbigCascade = core.run(CascadeOptionResolveRoutine.class,
                new OptionResolve.Input("alias", exactAmbigOptions)).await();
        assertEquals(OptionResolve.Status.AMBIGUOUS, exactAmbigCascade.status());
        assertEquals(Set.of("e1", "e2"), Set.copyOf(exactAmbigCascade.ambiguousIds()));

        // Parameter validation on SimilarityOptionResolveRoutine.
        assertThrows(IllegalArgumentException.class, () -> new SimilarityOptionResolveRoutine(core, -0.1, 0.05));
        assertThrows(IllegalArgumentException.class, () -> new SimilarityOptionResolveRoutine(core, 0.72, 1.1));

        // Optional live ONNX cascade stage when configured.
        if (OnnxTextEncoder.isAdaptiveCandidate(core, 1)) {
            var semanticOptions = List.of(
                    new OptionResolve.Option("sem-1", "automobile", List.of()),
                    new OptionResolve.Option("sem-2", "banana", List.of())
            );
            OptionResolve.Result semantic = core.run(CascadeOptionResolveRoutine.class,
                    new OptionResolve.Input("car", semanticOptions)).await();
            assertNotNullStatus(semantic);
        }
    }

    @Test
    void cascadeOptionResolveSkipsSemanticStageWhenConfiguredEncoderIsNotRunnable(@TempDir Path dir) throws Exception {
        Path configDir = dir.resolve("configuration");
        Files.createDirectories(configDir);
        Path fakeModel = dir.resolve("embedding.onnx");
        Path fakeTokenizer = dir.resolve("tokenizer.json");
        Files.writeString(fakeModel, "not-a-model");
        Files.writeString(fakeTokenizer, "{}");
        var props = new java.util.Properties();
        props.setProperty("embedding.onnx.model", fakeModel.toString());
        props.setProperty("embedding.onnx.tokenizer", fakeTokenizer.toString());
        props.setProperty("onnx.provider", "UNAVAILABLE_BACKEND");
        try (var out = Files.newBufferedWriter(configDir.resolve("escoria.properties"))) {
            props.store(out, null);
        }

        var isolatedCore = new Core(dir);
        isolatedCore.start();
        try {
            assertTrue(OnnxTextEncoder.isConfigured(dir));
            assertFalse(OnnxTextEncoder.isAdaptiveCandidate(isolatedCore, 1));
            var options = List.of(
                    new OptionResolve.Option("sem-1", "automobile", List.of()),
                    new OptionResolve.Option("sem-2", "banana", List.of())
            );
            OptionResolve.Result result = isolatedCore.run(
                    CascadeOptionResolveRoutine.class,
                    new OptionResolve.Input("car", options)
            ).await();
            assertEquals(OptionResolve.Status.UNRESOLVED, result.status());
        } finally {
            isolatedCore.stop();
        }
    }

    private static void assertNotNullStatus(OptionResolve.Result result) {
        assertFalse(result.status() == null);
    }

    private static void assertRankInvariants(List<String> candidates, List<Rank.Match> matches) {
        double prevScore = Double.POSITIVE_INFINITY;
        int prevIndex = -1;
        var seenIndices = new HashSet<Integer>();
        for (Rank.Match match : matches) {
            assertTrue(match.index() >= 0 && match.index() < candidates.size());
            assertEquals(candidates.get(match.index()), match.text());
            assertTrue(Double.isFinite(match.score()));
            assertTrue(seenIndices.add(match.index()));
            if (match.score() == prevScore) {
                assertTrue(match.index() > prevIndex);
            } else {
                assertTrue(match.score() <= prevScore);
            }
            prevScore = match.score();
            prevIndex = match.index();
        }
    }

    private static void assertValidAssignment(
            List<String> left,
            List<String> right,
            List<PairAssignment.PairWeight> eligibleWeights,
            PairAssignment.Result result) {
        var usedLeft = new HashSet<String>();
        var usedRight = new HashSet<String>();
        var eligibleSet = new HashSet<>(eligibleWeights);
        double sum = 0.0;
        for (PairAssignment.PairWeight match : result.matches()) {
            assertTrue(eligibleSet.contains(match), "Invented or ineligible match: " + match);
            assertTrue(usedLeft.add(match.left()));
            assertTrue(usedRight.add(match.right()));
            sum += match.weight();
        }
        assertEquals(sum, result.totalWeight(), 1e-9);
        var allLeft = new HashSet<>(left);
        var allRight = new HashSet<>(right);
        assertEquals(allLeft.size(), usedLeft.size() + result.unmatchedLeft().size());
        assertEquals(allRight.size(), usedRight.size() + result.unmatchedRight().size());
    }

    private static double bruteForceMaxMatching(double[][] matrix, int row, boolean[] usedCols) {
        if (row == matrix.length) {
            return 0.0;
        }
        double best = bruteForceMaxMatching(matrix, row + 1, usedCols);
        for (int col = 0; col < matrix[row].length; col++) {
            if (!usedCols[col] && matrix[row][col] > 0.0) {
                usedCols[col] = true;
                best = Math.max(best, matrix[row][col] + bruteForceMaxMatching(matrix, row + 1, usedCols));
                usedCols[col] = false;
            }
        }
        return best;
    }
}
