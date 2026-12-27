package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextSimilarity;
import escoria.operations.classification.NaiveBayesFit;
import escoria.operations.classification.VectorCentroidFit;
import escoria.operations.comparison.LineDiff;
import escoria.operations.document.DocumentTextExtract;
import escoria.operations.numeric.BaselineDeviation;
import escoria.operations.numeric.DescriptiveStats;
import escoria.operations.numeric.LinearTrend;
import escoria.operations.numeric.NumericBaselineFit;
import escoria.operations.ocr.OcrRecognize;
import escoria.operations.ranking.LexicalIndexPrepare;
import escoria.operations.ranking.OnnxVectorPrepare;
import escoria.operations.similarity.EditDistanceSimilarity;
import escoria.operations.similarity.ExactNormalizedSimilarity;
import escoria.operations.similarity.LexicalSimilarity;
import escoria.operations.similarity.VectorSimilarity;
import escoria.operations.speech.SpeechRecognize;
import escoria.operations.support.ModelConfig;
import escoria.operations.support.OnnxTextEncoder;
import escoria.protocol.ApplicationPaths;
import escoria.routines.document.DocumentRecognizeRoutine;
import escoria.routines.similarity.EmbeddingTextSimilarityRoutine;
import escoria.toolkit.ComputationalStateStore;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import javax.imageio.ImageIO;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Phase1RedirectTest {

    private static Path ownedRoot;
    private static Core core;

    private final List<Path> trackedArtifacts = new ArrayList<>();

    @BeforeAll
    static void startCore() throws IOException {
        if (System.getProperty("escoria.root") == null) {
            ownedRoot = Files.createTempDirectory("escoria-phase1-test-");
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
    // 1. ComputationalStateStore restart persistence & metadata validation
    // -------------------------------------------------------------------------

    record SamplePayload(String label, List<Double> weights) implements java.io.Serializable {}

    @Test
    void computationalStateStorePersistsAcrossInstancesAndRejectsIncompatibleMetadata(@TempDir Path storeDir)
            throws IOException {
        var writer = new ComputationalStateStore(storeDir);
        var metaV1 = new ComputationalStateStore.Metadata("sample-v1", null, null);
        var payload = new SamplePayload("alpha", List.of(0.25, 0.75));
        writer.save("sample", "artifact_1", metaV1, payload);

        // Fresh ComputationalStateStore instance simulates restart.
        var reader = new ComputationalStateStore(storeDir);
        var loaded = reader.load("sample", "artifact_1", metaV1, SamplePayload.class);
        assertEquals(payload, loaded);
        var rawRead = reader.read("sample", "artifact_1", SamplePayload.class);
        assertEquals(metaV1, rawRead.metadata());
        assertEquals(payload, rawRead.payload());

        // Incompatible format, modelId, or dimensions must fail.
        assertThrows(IOException.class, () -> reader.load("sample", "artifact_1",
                new ComputationalStateStore.Metadata("sample-v2", null, null), SamplePayload.class));
        assertThrows(IOException.class, () -> reader.load("sample", "artifact_1",
                new ComputationalStateStore.Metadata("sample-v1", "model-a", 3), SamplePayload.class));

        // Vector metadata compatibility checks across restarts.
        var vecMeta = new ComputationalStateStore.Metadata("vec-v1", "encoder-sha-1", 3);
        var vecPayload = new OnnxVectorPrepare.Vectors(
                List.of("a"), OnnxVectorPrepare.Role.PASSAGE, new float[][]{{1f, 0f, 0f}});
        writer.save("vec", "v_1", vecMeta, vecPayload);

        var reader2 = new ComputationalStateStore(storeDir);
        var loadedVec = reader2.load("vec", "v_1", vecMeta, OnnxVectorPrepare.Vectors.class);
        assertArrayEquals(new float[]{1f, 0f, 0f}, loadedVec.vectors()[0], 1e-6f);
        assertThrows(IOException.class, () -> reader2.load("vec", "v_1",
                new ComputationalStateStore.Metadata("vec-v1", "encoder-sha-2", 3), OnnxVectorPrepare.Vectors.class));
        assertThrows(IOException.class, () -> reader2.load("vec", "v_1",
                new ComputationalStateStore.Metadata("vec-v1", "encoder-sha-1", 4), OnnxVectorPrepare.Vectors.class));

        // Missing file and invalid names/metadata are errors.
        assertThrows(IOException.class, () -> reader2.load("sample", "missing", metaV1, SamplePayload.class));
        assertThrows(IllegalArgumentException.class, () -> new ComputationalStateStore.Metadata("v1", "m", null));
        assertThrows(IllegalArgumentException.class, () -> new ComputationalStateStore.Metadata("v1", null, 3));
        assertThrows(IllegalArgumentException.class, () -> new ComputationalStateStore.Metadata("v1", " ", 3));
        assertThrows(IllegalArgumentException.class, () -> new ComputationalStateStore.Metadata("v1", "m", 0));
        assertThrows(IllegalArgumentException.class, () -> reader2.read("sample", "../escape", SamplePayload.class));
        assertThrows(IllegalArgumentException.class, () -> reader2.read("sample", "a/b", SamplePayload.class));
    }

    // -------------------------------------------------------------------------
    // 2. Preparation Operations
    // -------------------------------------------------------------------------

    @Test
    void lexicalIndexPreparePersistsCorpusStatisticsAndRejectsInvalidInput() throws IOException {
        String name = uniqueName("lex", LexicalIndexPrepare.KIND);
        var items = List.of("Alpha beta alpha", "Beta gamma");

        LexicalIndexPrepare.PreparedState state = core.run(LexicalIndexPrepare.class,
                new LexicalIndexPrepare.Input(name, items)).await();

        assertEquals(name, state.name());
        assertEquals(2, state.itemCount());
        assertEquals(LexicalIndexPrepare.KIND, state.kind());

        var persisted = new ComputationalStateStore().load(
                LexicalIndexPrepare.KIND, name, LexicalIndexPrepare.METADATA, LexicalIndexPrepare.Index.class);
        assertEquals(2, persisted.documents().size());
        assertEquals(2.5, persisted.averageLength(), 1e-9);
        assertEquals(2, persisted.documentFrequencies().get("beta"));
        assertEquals(1, persisted.documentFrequencies().get("alpha"));
        assertEquals(2, persisted.documents().get(0).termFrequencies().get("alpha"));

        assertThrows(IllegalArgumentException.class, () ->
                core.run(LexicalIndexPrepare.class, new LexicalIndexPrepare.Input(name, null)).await());
        List<String> withNull = new ArrayList<>();
        withNull.add("valid");
        withNull.add(null);
        assertThrows(IllegalArgumentException.class, () ->
                core.run(LexicalIndexPrepare.class, new LexicalIndexPrepare.Input(name, withNull)).await());
    }

    @Test
    void naiveBayesFitPersistsSufficientStatisticsAndRejectsInvalidExamples() throws IOException {
        String name = uniqueName("nb", NaiveBayesFit.KIND);
        var examples = List.of(
                new NaiveBayesFit.LabeledText("invoice payment overdue", "finance"),
                new NaiveBayesFit.LabeledText("quarterly budget report", "finance"),
                new NaiveBayesFit.LabeledText("kernel thread deadlock", "engineering")
        );

        NaiveBayesFit.FittedModel fitted = core.run(NaiveBayesFit.class,
                new NaiveBayesFit.Input(name, examples)).await();

        assertEquals(name, fitted.name());
        assertEquals(3, fitted.exampleCount());
        assertEquals(List.of("engineering", "finance"), fitted.labels());

        var model = new ComputationalStateStore().load(
                NaiveBayesFit.KIND, name, NaiveBayesFit.METADATA, NaiveBayesFit.Model.class);
        assertEquals(3, model.exampleCount());
        assertTrue(model.vocabularySize() >= 8);
        assertEquals(2, model.classes().get("finance").exampleCount());
        assertEquals(2.0 / 3.0, model.classes().get("finance").prior(), 1e-9);
        assertEquals(1L, model.classes().get("engineering").termCounts().get("deadlock"));

        assertThrows(IllegalArgumentException.class, () ->
                core.run(NaiveBayesFit.class, new NaiveBayesFit.Input(name, List.of())).await());
        assertThrows(IllegalArgumentException.class, () ->
                core.run(NaiveBayesFit.class, new NaiveBayesFit.Input(
                        name, List.of(new NaiveBayesFit.LabeledText("text", "   ")))).await());
    }

    @Test
    void preparedBaselineBelongsToTheCoreRootAndSurvivesRestart(@TempDir Path root) throws IOException {
        String name = "Review baseline " + UUID.randomUUID();
        Path firstRoot = root.resolve("first");
        Path secondRoot = root.resolve("second");
        var first = new Core(firstRoot, 0);
        first.start();
        try {
            first.run(NumericBaselineFit.class,
                new NumericBaselineFit.Input(name, List.of(10.0, 20.0, 30.0), false)).await();
        } finally {
            first.stop();
        }

        var second = new Core(secondRoot, 0);
        second.start();
        try {
            assertThrows(UncheckedIOException.class, () -> second.run(BaselineDeviation.class,
                new BaselineDeviation.Input(name, 20.0)).await());
            second.run(NumericBaselineFit.class,
                new NumericBaselineFit.Input(name, List.of(100.0, 200.0, 300.0), false)).await();
            BaselineDeviation.Result result = second.run(BaselineDeviation.class,
                new BaselineDeviation.Input(name, 200.0)).await();
            assertEquals(200.0, result.baselineMean());
        } finally {
            second.stop();
        }

        var restarted = new Core(firstRoot, 0);
        restarted.start();
        try {
            BaselineDeviation.Result result = restarted.run(BaselineDeviation.class,
                new BaselineDeviation.Input(name, 20.0)).await();
            assertEquals(20.0, result.baselineMean());
        } finally {
            restarted.stop();
        }
    }

    @Test
    void numericBaselineFitSupportsNonAppendOverwriteAndAppendAccumulation() throws IOException {
        // First append on a nonexistent baseline must initialize cleanly.
        String appendInitName = uniqueName("num-init", NumericBaselineFit.KIND);
        NumericBaselineFit.BaselineSummary appendInit = core.run(NumericBaselineFit.class,
                new NumericBaselineFit.Input(appendInitName, List.of(5.0, 15.0), true)).await();
        assertEquals(2L, appendInit.count());
        assertEquals(10.0, appendInit.mean(), 1e-9);

        String name = uniqueName("num", NumericBaselineFit.KIND);

        NumericBaselineFit.BaselineSummary initial = core.run(NumericBaselineFit.class,
                new NumericBaselineFit.Input(name, List.of(10.0, 20.0, 30.0), false)).await();
        assertEquals(name, initial.name());
        assertEquals(3L, initial.count());
        assertEquals(20.0, initial.mean(), 1e-9);
        assertEquals(20.0, initial.median(), 1e-9);

        // Append adds observations to the retained baseline.
        NumericBaselineFit.BaselineSummary appended = core.run(NumericBaselineFit.class,
                new NumericBaselineFit.Input(name, List.of(40.0), true)).await();
        assertEquals(4L, appended.count());
        assertEquals(25.0, appended.mean(), 1e-9);
        assertEquals(25.0, appended.median(), 1e-9);

        var retained = new ComputationalStateStore().load(
                NumericBaselineFit.KIND, name, NumericBaselineFit.METADATA, NumericBaselineFit.Baseline.class);
        assertEquals(List.of(10.0, 20.0, 30.0, 40.0), retained.values());

        // Non-append replaces retained observations.
        NumericBaselineFit.BaselineSummary replaced = core.run(NumericBaselineFit.class,
                new NumericBaselineFit.Input(name, List.of(2.0, 4.0), false)).await();
        assertEquals(2L, replaced.count());
        assertEquals(3.0, replaced.mean(), 1e-9);
        assertEquals(1.0, replaced.stdDev(), 1e-9);
    }

    @Test
    void vectorCentroidFitRunsOfflineAgainstSyntheticPreparedVectors() throws IOException {
        String vecName = uniqueName("syn-vec", OnnxVectorPrepare.KIND);
        String modelName = uniqueName("centroid", VectorCentroidFit.KIND);
        String syntheticModelId = "synthetic-encoder-v1";

        float invSqrt2 = (float) (1.0 / Math.sqrt(2.0));
        float[][] unitVectors = {
                {1.0f, 0.0f, 0.0f},
                {invSqrt2, invSqrt2, 0.0f},
                {0.0f, 0.0f, 1.0f},
                {0.0f, invSqrt2, invSqrt2}
        };
        var store = new ComputationalStateStore();
        store.save(OnnxVectorPrepare.KIND, vecName,
                new ComputationalStateStore.Metadata(OnnxVectorPrepare.FORMAT, syntheticModelId, 3),
                new OnnxVectorPrepare.Vectors(
                        List.of("a1", "a2", "b1", "b2"),
                        OnnxVectorPrepare.Role.PASSAGE,
                        unitVectors));

        VectorCentroidFit.FittedModel fitted = core.run(VectorCentroidFit.class,
                new VectorCentroidFit.Input(modelName, vecName, List.of("alpha", "alpha", "beta", "beta"))).await();

        assertEquals(modelName, fitted.name());
        assertEquals(4, fitted.exampleCount());
        assertEquals(List.of("alpha", "beta"), fitted.labels());

        var loaded = store.load(VectorCentroidFit.KIND, modelName,
                new ComputationalStateStore.Metadata(VectorCentroidFit.FORMAT, syntheticModelId, 3),
                VectorCentroidFit.Model.class);
        assertEquals(OnnxVectorPrepare.Role.PASSAGE, loaded.role());
        assertEquals(4, loaded.exampleCount());
        for (float[] centroid : loaded.centroids().values()) {
            double normSq = 0.0;
            for (float v : centroid) {
                normSq += (double) v * v;
            }
            assertEquals(1.0, Math.sqrt(normSq), 1e-5);
        }

        // Mismatched label count must fail cleanly.
        assertThrows(IllegalArgumentException.class, () -> core.run(VectorCentroidFit.class,
                new VectorCentroidFit.Input(modelName, vecName, List.of("alpha"))).await());
    }

    @Test
    void onnxVectorPrepareRejectsUnconfiguredEncoder() {
        Assumptions.assumeFalse(OnnxTextEncoder.isConfigured());
        String name = uniqueName("onnx-unconf", OnnxVectorPrepare.KIND);
        assertThrows(IllegalStateException.class, () -> core.run(OnnxVectorPrepare.class,
                new OnnxVectorPrepare.Input(name, List.of("hello world"), OnnxVectorPrepare.Role.PASSAGE)).await());
    }

    @Test
    void onnxVectorPreparePersistsVectorsWhenConfigured() throws IOException {
        Assumptions.assumeTrue(OnnxTextEncoder.isConfigured());
        String name = uniqueName("onnx-live", OnnxVectorPrepare.KIND);
        var items = List.of("first passage", "second passage");

        OnnxVectorPrepare.PreparedState state = core.run(OnnxVectorPrepare.class,
                new OnnxVectorPrepare.Input(name, items, OnnxVectorPrepare.Role.PASSAGE)).await();

        assertEquals(name, state.name());
        assertEquals(2, state.itemCount());
        assertTrue(state.dimensions() > 0);
        assertNotNull(state.modelId());
        assertFalse(state.modelId().isBlank());

        var loaded = new ComputationalStateStore().load(OnnxVectorPrepare.KIND, name,
                new ComputationalStateStore.Metadata(OnnxVectorPrepare.FORMAT, state.modelId(), state.dimensions()),
                OnnxVectorPrepare.Vectors.class);
        assertEquals(items, loaded.items());
        assertEquals(OnnxVectorPrepare.Role.PASSAGE, loaded.role());
        assertEquals(2, loaded.vectors().length);
    }

    // -------------------------------------------------------------------------
    // 3. TextSimilarity strict substitutability & selector behavior
    // -------------------------------------------------------------------------

    static Stream<Class<? extends Operation<TextSimilarity.Input, TextSimilarity.Result>>> textSimilarityImpls() {
        return Stream.of(
                ExactNormalizedSimilarity.class,
                EditDistanceSimilarity.class,
                LexicalSimilarity.class,
                TextSimilarity.fastest(),
                TextSimilarity.best(),
                TextSimilarity.adaptive()
        );
    }

    @ParameterizedTest
    @MethodSource("textSimilarityImpls")
    void textSimilarityImplementationsShareSubstitutableContract(
            Class<? extends Operation<TextSimilarity.Input, TextSimilarity.Result>> impl) {
        double same = core.run(impl, new TextSimilarity.Input("escorIA Core", "escorIA Core"))
                .<TextSimilarity.Result>await().score();
        assertEquals(1.0, same, 1e-9);

        double normalizedSame = core.run(impl, new TextSimilarity.Input("Café   Menu", "cafe menu"))
                .<TextSimilarity.Result>await().score();
        assertTrue(Double.isFinite(normalizedSame) && normalizedSame >= 0.0 && normalizedSame <= 1.0);
        if (!EmbeddingTextSimilarityRoutine.class.equals(impl)) {
            assertEquals(1.0, normalizedSame, 1e-9);
        }

        double bothNull = core.run(impl, new TextSimilarity.Input(null, null))
                .<TextSimilarity.Result>await().score();
        assertEquals(1.0, bothNull, 1e-9);

        double oneNull = core.run(impl, new TextSimilarity.Input(null, "nonempty"))
                .<TextSimilarity.Result>await().score();
        assertTrue(Double.isFinite(oneNull) && oneNull >= 0.0 && oneNull <= 1.0);

        double disjoint = core.run(impl, new TextSimilarity.Input("abc", "xyz"))
                .<TextSimilarity.Result>await().score();
        assertTrue(Double.isFinite(disjoint) && disjoint >= 0.0 && disjoint <= 1.0);
        if (!EmbeddingTextSimilarityRoutine.class.equals(impl)) {
            assertEquals(0.0, disjoint, 1e-9);
        }

        double partial = core.run(impl, new TextSimilarity.Input("quick brown fox", "quick red fox"))
                .<TextSimilarity.Result>await().score();
        assertTrue(Double.isFinite(partial) && partial >= 0.0 && partial <= 1.0);
    }

    @Test
    void embeddingTextSimilarityRoutineRejectsUnconfiguredEncoder() {
        Assumptions.assumeFalse(OnnxTextEncoder.isConfigured());
        assertEquals(LexicalSimilarity.class, TextSimilarity.best());
        assertEquals(LexicalSimilarity.class, TextSimilarity.adaptive());
        assertEquals(LexicalSimilarity.class, TextSimilarity.adaptive(core));
        assertThrows(IllegalStateException.class, () -> core.run(EmbeddingTextSimilarityRoutine.class,
                new TextSimilarity.Input("alpha", "beta")).await());
        assertThrows(NullPointerException.class, () -> core.run(EmbeddingTextSimilarityRoutine.class, null).await());
    }

    @Test
    void embeddingTextSimilarityRoutineScoresSemanticsWhenConfigured() {
        Assumptions.assumeTrue(OnnxTextEncoder.isConfigured());
        assertEquals(EmbeddingTextSimilarityRoutine.class, TextSimilarity.best());
        assertEquals(EmbeddingTextSimilarityRoutine.class, TextSimilarity.adaptive());
        assertEquals(
                OnnxTextEncoder.isAdaptiveCandidate(core, 1)
                        ? EmbeddingTextSimilarityRoutine.class
                        : LexicalSimilarity.class,
                TextSimilarity.adaptive(core));
        double related = core.run(EmbeddingTextSimilarityRoutine.class,
                new TextSimilarity.Input("happy person", "joyful human"))
                .<TextSimilarity.Result>await().score();
        double unrelated = core.run(EmbeddingTextSimilarityRoutine.class,
                new TextSimilarity.Input("happy person", "carburetor gasket"))
                .<TextSimilarity.Result>await().score();
        assertTrue(related >= 0.0 && related <= 1.0);
        assertTrue(unrelated >= 0.0 && unrelated <= 1.0);
        assertTrue(related > unrelated);
    }

    // -------------------------------------------------------------------------
    // 4. VectorSimilarity offline cosine computation & validation
    // -------------------------------------------------------------------------

    @Test
    void vectorSimilarityComputesCosineWithoutEncoderAndRejectsInvalidInputs() {
        // Zero encoder invocation: runs unconditionally even without ONNX configured.
        assertEquals(1.0, core.run(VectorSimilarity.class,
                new VectorSimilarity.Input(new float[]{3f, 4f}, new float[]{6f, 8f}))
                .<VectorSimilarity.Result>await().score(), 1e-9);
        assertEquals(0.0, core.run(VectorSimilarity.class,
                new VectorSimilarity.Input(new float[]{1f, 0f}, new float[]{0f, 1f}))
                .<VectorSimilarity.Result>await().score(), 1e-9);
        assertEquals(-1.0, core.run(VectorSimilarity.class,
                new VectorSimilarity.Input(new float[]{1f, -2f}, new float[]{-2f, 4f}))
                .<VectorSimilarity.Result>await().score(), 1e-9);
        assertEquals(0.0, core.run(VectorSimilarity.class,
                new VectorSimilarity.Input(new float[]{0f, 0f}, new float[]{1f, 2f}))
                .<VectorSimilarity.Result>await().score(), 1e-9);

        // Extreme magnitudes must remain finite in [-1, 1] without overflow/underflow.
        double largeScore = core.run(VectorSimilarity.class,
                new VectorSimilarity.Input(new float[]{1e20f, 0f}, new float[]{1e20f, 1e20f}))
                .<VectorSimilarity.Result>await().score();
        assertEquals(1.0 / Math.sqrt(2.0), largeScore, 1e-6);

        double tinyScore = core.run(VectorSimilarity.class,
                new VectorSimilarity.Input(new float[]{1e-25f, 0f}, new float[]{-1e-25f, 0f}))
                .<VectorSimilarity.Result>await().score();
        assertEquals(-1.0, tinyScore, 1e-6);

        // Invalid inputs rejected.
        assertThrows(IllegalArgumentException.class, () -> core.run(VectorSimilarity.class, null).await());
        assertThrows(IllegalArgumentException.class, () ->
                core.run(VectorSimilarity.class, new VectorSimilarity.Input(null, new float[]{1f})).await());
        assertThrows(IllegalArgumentException.class, () ->
                core.run(VectorSimilarity.class, new VectorSimilarity.Input(new float[]{}, new float[]{})).await());
        assertThrows(IllegalArgumentException.class, () ->
                core.run(VectorSimilarity.class, new VectorSimilarity.Input(new float[]{1f}, new float[]{1f, 2f})).await());
        assertThrows(IllegalArgumentException.class, () ->
                core.run(VectorSimilarity.class, new VectorSimilarity.Input(new float[]{Float.NaN}, new float[]{1f})).await());
        assertThrows(IllegalArgumentException.class, () ->
                core.run(VectorSimilarity.class, new VectorSimilarity.Input(new float[]{1f}, new float[]{Float.POSITIVE_INFINITY})).await());
    }

    // -------------------------------------------------------------------------
    // 5. NumericAnalysis (DescriptiveStats, BaselineDeviation, LinearTrend)
    // -------------------------------------------------------------------------

    @Test
    void numericAnalysisOperationsComputeExactStatisticsAndRejectInvalidInputs() {
        DescriptiveStats.Result stats = core.run(DescriptiveStats.class,
                new DescriptiveStats.Input(List.of(2.0, 4.0, 4.0, 4.0, 5.0, 5.0, 7.0, 9.0))).await();
        assertEquals(8L, stats.count());
        assertEquals(2.0, stats.min(), 1e-9);
        assertEquals(9.0, stats.max(), 1e-9);
        assertEquals(5.0, stats.mean(), 1e-9);
        assertEquals(4.0, stats.variance(), 1e-9);
        assertEquals(2.0, stats.stdDev(), 1e-9);
        assertEquals(4.5, stats.median(), 1e-9);
        assertEquals(4.0, stats.q1(), 1e-9);
        assertEquals(5.5, stats.q3(), 1e-9);
        assertEquals(0.5, stats.mad(), 1e-9);

        assertThrows(IllegalArgumentException.class, () ->
                core.run(DescriptiveStats.class, new DescriptiveStats.Input(List.of())).await());
        assertThrows(IllegalArgumentException.class, () ->
                core.run(DescriptiveStats.class, new DescriptiveStats.Input(List.of(1.0, Double.NaN))).await());

        // BaselineDeviation against retained NumericBaselineFit state
        String baselineName = uniqueName("dev", NumericBaselineFit.KIND);
        core.run(NumericBaselineFit.class,
                new NumericBaselineFit.Input(baselineName, List.of(2.0, 4.0, 4.0, 4.0, 5.0, 5.0, 7.0, 9.0), false)).await();

        BaselineDeviation.Result inRange = core.run(BaselineDeviation.class,
                new BaselineDeviation.Input(baselineName, 5.0)).await();
        assertEquals(0.0, inRange.zScore(), 1e-9);
        assertFalse(inRange.outsideIqr());
        assertEquals(5.0, inRange.baselineMean(), 1e-9);
        assertEquals(4.5, inRange.baselineMedian(), 1e-9);

        BaselineDeviation.Result outlier = core.run(BaselineDeviation.class,
                new BaselineDeviation.Input(baselineName, 11.0)).await();
        assertEquals(3.0, outlier.zScore(), 1e-9);
        assertEquals(0.6744897501960817 * (11.0 - 4.5) / 0.5, outlier.modifiedZScore(), 1e-9);
        assertTrue(outlier.outsideIqr());

        assertThrows(UncheckedIOException.class, () ->
                core.run(BaselineDeviation.class, new BaselineDeviation.Input("missing-baseline", 1.0)).await());
        assertThrows(IllegalArgumentException.class, () ->
                core.run(BaselineDeviation.class, new BaselineDeviation.Input(baselineName, Double.POSITIVE_INFINITY)).await());

        // LinearTrend
        LinearTrend.Result exact = core.run(LinearTrend.class,
                new LinearTrend.Input(List.of(1.0, 2.0, 3.0, 4.0), List.of(5.0, 7.0, 9.0, 11.0))).await();
        assertEquals(2.0, exact.slope(), 1e-9);
        assertEquals(3.0, exact.intercept(), 1e-9);
        assertEquals(1.0, exact.rSquared(), 1e-9);

        LinearTrend.Result constantY = core.run(LinearTrend.class,
                new LinearTrend.Input(List.of(1.0, 2.0, 3.0), List.of(5.0, 5.0, 5.0))).await();
        assertEquals(0.0, constantY.slope(), 1e-9);
        assertEquals(5.0, constantY.intercept(), 1e-9);
        assertEquals(1.0, constantY.rSquared(), 1e-9);

        assertThrows(IllegalArgumentException.class, () ->
                core.run(LinearTrend.class, new LinearTrend.Input(List.of(1.0, 1.0), List.of(2.0, 3.0))).await());
        assertThrows(IllegalArgumentException.class, () ->
                core.run(LinearTrend.class, new LinearTrend.Input(List.of(1.0), List.of(2.0))).await());
        assertThrows(IllegalArgumentException.class, () ->
                core.run(LinearTrend.class, new LinearTrend.Input(List.of(1.0, 2.0), List.of(2.0))).await());
    }

    // -------------------------------------------------------------------------
    // 6. LineDiff reconstruction oracle & null rejection
    // -------------------------------------------------------------------------

    static Stream<Map.Entry<String, String>> lineDiffCases() {
        return Stream.of(
                Map.entry("alpha\nbeta\ngamma", "alpha\nbeta\ngamma"),
                Map.entry("line1\nline2\nline3\nline4", "line1\nline2-edited\nline3\nline4\nline5"),
                Map.entry("a\nb\nc", "x\ny"),
                Map.entry("", "first\nsecond"),
                Map.entry("only", "")
        );
    }

    @ParameterizedTest
    @MethodSource("lineDiffCases")
    void lineDiffSatisfiesReconstructionOracle(Map.Entry<String, String> pair) {
        String original = pair.getKey();
        String revised = pair.getValue();
        LineDiff.Result diff = core.run(LineDiff.class, new LineDiff.Input(original, revised)).await();

        List<String> origLines = original.lines().toList();
        List<String> revLines = revised.lines().toList();
        var reconstructedOriginal = new ArrayList<String>();
        var reconstructedRevised = new ArrayList<String>();

        for (LineDiff.Edit edit : diff.edits()) {
            switch (edit.kind()) {
                case EQUAL -> {
                    assertEquals(origLines.get(edit.originalLine() - 1), edit.text());
                    assertEquals(revLines.get(edit.revisedLine() - 1), edit.text());
                    reconstructedOriginal.add(edit.text());
                    reconstructedRevised.add(edit.text());
                }
                case DELETE -> {
                    assertEquals(-1, edit.revisedLine());
                    assertEquals(origLines.get(edit.originalLine() - 1), edit.text());
                    reconstructedOriginal.add(edit.text());
                }
                case INSERT -> {
                    assertEquals(-1, edit.originalLine());
                    assertEquals(revLines.get(edit.revisedLine() - 1), edit.text());
                    reconstructedRevised.add(edit.text());
                }
            }
        }

        assertEquals(origLines, reconstructedOriginal);
        assertEquals(revLines, reconstructedRevised);
        assertEquals(origLines.size(), diff.unchanged() + diff.deleted());
        assertEquals(revLines.size(), diff.unchanged() + diff.inserted());
    }

    @Test
    void lineDiffHandlesNullFieldsAndRejectsNullInput() {
        LineDiff.Result fromNullOriginal = core.run(LineDiff.class, new LineDiff.Input(null, "a\nb")).await();
        assertEquals(0, fromNullOriginal.unchanged());
        assertEquals(2, fromNullOriginal.inserted());
        assertEquals(0, fromNullOriginal.deleted());

        assertThrows(NullPointerException.class, () -> core.run(LineDiff.class, null).await());
    }

    // -------------------------------------------------------------------------
    // 7. DocumentTextExtract, DocumentRecognizeRoutine, OcrRecognize, SpeechRecognize
    // -------------------------------------------------------------------------

    @Test
    void nativePdfExtractionAndRecognitionDoNotInvokeOcr(@TempDir Path tempDir) throws IOException {
        Path pdf = tempDir.resolve("native-doc.pdf");
        try (var doc = new PDDocument()) {
            for (String line : List.of("First native page alpha", "Second native page beta")) {
                var page = new PDPage();
                doc.addPage(page);
                try (var stream = new PDPageContentStream(doc, page)) {
                    stream.beginText();
                    stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    stream.newLineAtOffset(72, 700);
                    stream.showText(line);
                    stream.endText();
                }
            }
            doc.save(pdf.toFile());
        }

        DocumentTextExtract.Result extracted = core.run(DocumentTextExtract.class,
                new DocumentTextExtract.Input(pdf.toString())).await();
        assertEquals(2, extracted.pages().size());
        assertTrue(extracted.pages().get(0).hasNativeText());
        assertTrue(extracted.pages().get(0).text().contains("First native page alpha"));
        assertTrue(extracted.pages().get(1).hasNativeText());
        assertTrue(extracted.pages().get(1).text().contains("Second native page beta"));

        // Must succeed even when Tesseract tessdata is unconfigured, proving OCR was not invoked.
        DocumentRecognizeRoutine.Result recognized = core.run(DocumentRecognizeRoutine.class,
                new DocumentRecognizeRoutine.Input(pdf.toString(), "eng")).await();
        assertEquals(2, recognized.pages().size());
        for (var page : recognized.pages()) {
            assertTrue(page.hasNativeText());
            assertTrue(page.boxes().isEmpty());
        }
        assertTrue(recognized.pages().get(0).text().contains("First native page alpha"));
        assertTrue(recognized.pages().get(1).text().contains("Second native page beta"));

        assertThrows(IllegalArgumentException.class, () -> core.run(DocumentTextExtract.class,
                new DocumentTextExtract.Input(tempDir.resolve("missing.pdf").toString())).await());
        Path txt = Files.writeString(tempDir.resolve("plain.txt"), "text");
        assertThrows(IllegalArgumentException.class, () -> core.run(DocumentTextExtract.class,
                new DocumentTextExtract.Input(txt.toString())).await());
    }

    @Test
    void ocrRecognizeRejectsUnconfiguredTessdata(@TempDir Path tempDir) throws IOException {
        Assumptions.assumeFalse(isTessdataConfigured());
        Path imagePath = tempDir.resolve("sample.png");
        ImageIO.write(renderTextImage("ESCORIA 123"), "png", imagePath.toFile());
        assertThrows(IllegalStateException.class, () -> core.run(OcrRecognize.class,
                new OcrRecognize.Input(imagePath.toString(), "eng")).await());
    }

    @Test
    void ocrRecognizeExtractsBoundingBoxesAndFallsBackOnScannedPdfWhenConfigured(@TempDir Path tempDir)
            throws IOException {
        Assumptions.assumeTrue(isTessdataConfigured());
        Path imagePath = tempDir.resolve("sample.png");
        BufferedImage rendered = renderTextImage("ESCORIA 123");
        ImageIO.write(rendered, "png", imagePath.toFile());

        OcrRecognize.Result imageResult = core.run(OcrRecognize.class,
                new OcrRecognize.Input(imagePath.toString(), "eng")).await();
        assertTrue(imageResult.text().toUpperCase().contains("ESCORIA"));
        assertFalse(imageResult.boxes().isEmpty());
        for (OcrRecognize.TextBox box : imageResult.boxes()) {
            assertEquals(1, box.page());
            assertTrue(box.width() > 0 && box.height() > 0);
        }

        // Mixed PDF: page 1 native text, page 2 image-only (requires OCR fallback).
        Path mixedPdf = tempDir.resolve("mixed.pdf");
        try (var doc = new PDDocument()) {
            var p1 = new PDPage();
            doc.addPage(p1);
            try (var stream = new PDPageContentStream(doc, p1)) {
                stream.beginText();
                stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                stream.newLineAtOffset(72, 700);
                stream.showText("Native page one");
                stream.endText();
            }

            var p2 = new PDPage();
            doc.addPage(p2);
            var pdImage = LosslessFactory.createFromImage(doc, rendered);
            try (var stream = new PDPageContentStream(doc, p2)) {
                stream.drawImage(pdImage, 72, 500, 320, 100);
            }
            doc.save(mixedPdf.toFile());
        }

        DocumentRecognizeRoutine.Result mixed = core.run(DocumentRecognizeRoutine.class,
                new DocumentRecognizeRoutine.Input(mixedPdf.toString(), "eng")).await();
        assertEquals(2, mixed.pages().size());
        assertTrue(mixed.pages().get(0).hasNativeText());
        assertTrue(mixed.pages().get(0).boxes().isEmpty());
        assertFalse(mixed.pages().get(1).hasNativeText());
        assertTrue(mixed.pages().get(1).text().toUpperCase().contains("ESCORIA"));
        assertFalse(mixed.pages().get(1).boxes().isEmpty());
        assertTrue(mixed.pages().get(1).boxes().stream().allMatch(b -> b.page() == 2));
    }

    @Test
    void speechRecognizeRejectsUnconfiguredVoskModel(@TempDir Path tempDir) throws IOException {
        Assumptions.assumeFalse(isVoskConfigured());
        Path wavPath = writeSilentWav(tempDir.resolve("silence.wav"));
        assertThrows(IllegalStateException.class, () -> core.run(SpeechRecognize.class,
                new SpeechRecognize.Input(wavPath.toString(), null)).await());
    }

    @Test
    void speechRecognizeTranscribesWhenVoskModelConfigured(@TempDir Path tempDir) throws IOException {
        Assumptions.assumeTrue(isVoskConfigured());
        Path wavPath = writeSilentWav(tempDir.resolve("silence.wav"));
        SpeechRecognize.Result result = core.run(SpeechRecognize.class,
                new SpeechRecognize.Input(wavPath.toString(), null)).await();
        assertNotNull(result.transcript());
        assertNotNull(result.words());
    }

    private static Path writeSilentWav(Path wavPath) throws IOException {
        byte[] pcmBytes = new byte[16000]; // 0.5 seconds of 16kHz 16-bit mono silence
        var format = new AudioFormat(16000f, 16, 1, true, false);
        try (var stream = new AudioInputStream(new ByteArrayInputStream(pcmBytes), format, pcmBytes.length / 2)) {
            AudioSystem.write(stream, AudioFileFormat.Type.WAVE, wavPath.toFile());
        }
        return wavPath;
    }

    private static BufferedImage renderTextImage(String text) {
        var image = new BufferedImage(640, 200, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, image.getWidth(), image.getHeight());
        g.setColor(Color.BLACK);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 56));
        g.drawString(text, 40, 120);
        g.dispose();
        return image;
    }

    private static boolean isTessdataConfigured() {
        var config = ModelConfig.load();
        return config.getPath("tesseract.tessdata")
                .filter(Files::isDirectory)
                .map(dir -> Files.isRegularFile(dir.resolve(config.get("tesseract.language", "eng") + ".traineddata")))
                .orElse(false);
    }

    private static boolean isVoskConfigured() {
        return ModelConfig.load().getPath("vosk.model")
                .filter(Files::isDirectory)
                .isPresent();
    }
}
