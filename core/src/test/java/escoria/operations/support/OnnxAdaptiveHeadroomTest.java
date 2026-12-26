package escoria.operations.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import ai.onnxruntime.OrtProvider;
import escoria.core.Core;
import escoria.protocol.SystemResources;
import escoria.protocol.SystemResources.Gpu;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OnnxAdaptiveHeadroomTest {

    private static final long MODEL_BYTES = 100;
    private static final String PREFIX = "embedding.onnx";

    @Test
    void cpuChoiceUsesObservedMemoryAndCpuHeadroom() {
        assertTrue(OnnxSupport.hasHeadroom(snapshot(4, 0.5, 200L), OrtProvider.CPU, MODEL_BYTES, 2));
        assertTrue(OnnxSupport.hasHeadroom(snapshot(4, 0.89, 200L), OrtProvider.CPU, MODEL_BYTES, 2));
        assertFalse(OnnxSupport.hasHeadroom(snapshot(4, 0.90, 200L), OrtProvider.CPU, MODEL_BYTES, 2));
        assertFalse(OnnxSupport.hasHeadroom(snapshot(4, 0.95, 200L), OrtProvider.CPU, MODEL_BYTES, 2));
        assertFalse(OnnxSupport.hasHeadroom(snapshot(4, 0.5, 99L), OrtProvider.CPU, MODEL_BYTES, 2));
        assertFalse(OnnxSupport.hasHeadroom(snapshot(4, 1.0, 200L), OrtProvider.CPU, MODEL_BYTES, 2));
        assertFalse(OnnxSupport.hasHeadroom(snapshot(1, 0.5, 200L), OrtProvider.CPU, MODEL_BYTES, 2));
        assertTrue(OnnxSupport.hasHeadroom(snapshot(2, null, null), OrtProvider.CPU, MODEL_BYTES, 2));
    }

    @Test
    void gpuMemoryOnlyInformsCudaWhenThereIsOneObservedDevice() {
        var constrained = new Gpu("first", "First", 1000L, 99L);
        var unknown = new Gpu("second", "Second", 1000L, null);
        var adequate = new Gpu("third", "Third", 1000L, 100L);
        assertFalse(OnnxSupport.hasHeadroom(snapshot(4, 0.2, 200L, constrained),
            OrtProvider.CUDA, MODEL_BYTES, 2));
        assertTrue(OnnxSupport.hasHeadroom(snapshot(4, 0.2, 200L, adequate),
            OrtProvider.CUDA, MODEL_BYTES, 2));
        assertTrue(OnnxSupport.hasHeadroom(snapshot(4, 0.2, 200L, unknown),
            OrtProvider.CUDA, MODEL_BYTES, 2));
        assertTrue(OnnxSupport.hasHeadroom(snapshot(4, 0.2, 200L, constrained, unknown),
            OrtProvider.CUDA, MODEL_BYTES, 2));
        assertTrue(OnnxSupport.hasHeadroom(snapshot(4, 0.2, 200L, constrained),
            OrtProvider.DIRECT_ML, MODEL_BYTES, 2));
    }

    @Test
    void isAdaptiveCandidateRespectsCpuProcessorBoundaryAndHeadroom(@TempDir Path dir) throws IOException {
        Path model = writeFile(dir.resolve("model.onnx"), (int) MODEL_BYTES);
        Path tokenizer = writeFile(dir.resolve("tokenizer.json"), 16);
        var props = new Properties();
        props.setProperty(PREFIX + ".model", model.toString());
        props.setProperty(PREFIX + ".tokenizer", tokenizer.toString());
        props.setProperty("onnx.provider", "CPU");
        Path propsFile = dir.resolve("escoria.properties");
        try (var out = Files.newBufferedWriter(propsFile)) {
            props.store(out, null);
        }
        ModelConfig config = ModelConfig.load(propsFile);

        assertTrue(OnnxSupport.isAdaptiveCandidate(
            config, PREFIX, 1, () -> Set.of(OrtProvider.CPU), () -> snapshot(1, 0.5, 200L)));
        assertFalse(OnnxSupport.isAdaptiveCandidate(
            config, PREFIX, 2, () -> Set.of(OrtProvider.CPU), () -> snapshot(1, 0.5, 200L)));
        assertTrue(OnnxSupport.isAdaptiveCandidate(
            config, PREFIX, 2, () -> Set.of(OrtProvider.CPU), () -> snapshot(2, 0.5, 200L)));
        assertFalse(OnnxSupport.isAdaptiveCandidate(
            config, PREFIX, 1, () -> Set.of(OrtProvider.CPU), () -> snapshot(4, 0.5, 99L)));
        assertFalse(OnnxSupport.isAdaptiveCandidate(
            config, PREFIX, 1, () -> Set.of(OrtProvider.CPU), () -> snapshot(4, 1.0, 200L)));
    }

    @Test
    void isAdaptiveCandidateShortCircuitsOnMissingOrEmptyFiles(@TempDir Path dir) throws IOException {
        Path validModel = writeFile(dir.resolve("model.onnx"), (int) MODEL_BYTES);
        Path validTok = writeFile(dir.resolve("tokenizer.json"), 16);
        Path emptyModel = writeFile(dir.resolve("empty.onnx"), 0);
        Path emptyTok = writeFile(dir.resolve("empty.json"), 0);
        Path missing = dir.resolve("missing.bin");

        List<ModelConfig> unconfiguredCases = List.of(
            configOf(missing.toString(), validTok.toString(), "CPU"),
            configOf(validModel.toString(), missing.toString(), "CPU"),
            configOf(emptyModel.toString(), validTok.toString(), "CPU"),
            configOf(validModel.toString(), emptyTok.toString(), "CPU")
        );

        for (ModelConfig config : unconfiguredCases) {
            var providerCalls = new AtomicInteger();
            var resourceCalls = new AtomicInteger();
            assertFalse(OnnxSupport.isAdaptiveCandidate(
                config,
                PREFIX,
                1,
                counting(providerCalls, Set.of(OrtProvider.CPU)),
                counting(resourceCalls, snapshot(4, 0.1, 1000L))));
            assertEquals(0, providerCalls.get());
            assertEquals(0, resourceCalls.get());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"bad\0path", "?invalid*"})
    void isAdaptiveCandidateShortCircuitsOnMalformedPaths(String badPath, @TempDir Path dir) throws IOException {
        Path validModel = writeFile(dir.resolve("model.onnx"), (int) MODEL_BYTES);
        Path validTok = writeFile(dir.resolve("tokenizer.json"), 16);

        for (ModelConfig config : List.of(
            configOf(badPath, validTok.toString(), "CPU"),
            configOf(validModel.toString(), badPath, "CPU"))) {
            var providerCalls = new AtomicInteger();
            var resourceCalls = new AtomicInteger();
            assertFalse(OnnxSupport.isAdaptiveCandidate(
                config,
                PREFIX,
                1,
                counting(providerCalls, Set.of(OrtProvider.CPU)),
                counting(resourceCalls, snapshot(4, 0.1, 1000L))));
            assertEquals(0, providerCalls.get());
            assertEquals(0, resourceCalls.get());
        }
    }

    @Test
    void isAdaptiveCandidateShortCircuitsOnInvalidOrUnavailableProvider(@TempDir Path dir) throws IOException {
        Path model = writeFile(dir.resolve("model.onnx"), (int) MODEL_BYTES);
        Path tokenizer = writeFile(dir.resolve("tokenizer.json"), 16);

        var invalidProviderCalls = new AtomicInteger();
        var invalidResourceCalls = new AtomicInteger();
        assertFalse(OnnxSupport.isAdaptiveCandidate(
            configOf(model.toString(), tokenizer.toString(), "INVALID"),
            PREFIX,
            1,
            counting(invalidProviderCalls, Set.of(OrtProvider.CPU)),
            counting(invalidResourceCalls, snapshot(4, 0.1, 1000L))));
        assertEquals(0, invalidProviderCalls.get());
        assertEquals(0, invalidResourceCalls.get());

        for (String providerName : List.of("CUDA", "DIRECT_ML")) {
            var providerCalls = new AtomicInteger();
            var resourceCalls = new AtomicInteger();
            assertFalse(OnnxSupport.isAdaptiveCandidate(
                configOf(model.toString(), tokenizer.toString(), providerName),
                PREFIX,
                1,
                counting(providerCalls, Set.of(OrtProvider.CPU)),
                counting(resourceCalls, snapshot(4, 0.1, 1000L))));
            assertEquals(1, providerCalls.get());
            assertEquals(0, resourceCalls.get());
        }
    }

    @Test
    void isAdaptiveCandidateChecksCudaVramForSingleAndMultiGpu(@TempDir Path dir) throws IOException {
        Path model = writeFile(dir.resolve("model.onnx"), (int) MODEL_BYTES);
        Path tokenizer = writeFile(dir.resolve("tokenizer.json"), 16);
        ModelConfig config = configOf(model.toString(), tokenizer.toString(), "CUDA");

        var constrained = new Gpu("gpu-0", "Constrained", 1000L, MODEL_BYTES - 1);
        var adequate = new Gpu("gpu-1", "Adequate", 1000L, MODEL_BYTES);
        Supplier<Set<OrtProvider>> cudaAvailable = () -> Set.of(OrtProvider.CPU, OrtProvider.CUDA);

        assertFalse(OnnxSupport.isAdaptiveCandidate(
            config, PREFIX, 1, cudaAvailable, () -> snapshot(4, 0.1, 1000L, constrained)));
        assertTrue(OnnxSupport.isAdaptiveCandidate(
            config, PREFIX, 1, cudaAvailable, () -> snapshot(4, 0.1, 1000L, adequate)));
        assertTrue(OnnxSupport.isAdaptiveCandidate(
            config, PREFIX, 1, cudaAvailable, () -> snapshot(4, 0.1, 1000L, constrained, adequate)));
    }

    @Test
    void isAdaptiveCandidateRejectsNullCoreEvenWhenUnconfigured() {
        assertThrows(NullPointerException.class, () -> OnnxSupport.isAdaptiveCandidate((Core) null, "embedding", 1));
    }

    @Test
    void modelBytesIncludesSiblingExternalWeightFiles(@TempDir Path dir) throws IOException {
        Path model = writeFile(dir.resolve("model.onnx"), (int) MODEL_BYTES);
        Path tokenizer = writeFile(dir.resolve("tokenizer.json"), 16);
        writeFile(dir.resolve("model.onnx_data"), 250);
        writeFile(dir.resolve("model.onnx.data"), 50);

        long expectedTotal = MODEL_BYTES + 250 + 50;
        assertEquals(expectedTotal, OnnxSupport.modelBytes(model));

        ModelConfig config = configOf(model.toString(), tokenizer.toString(), "CPU");
        assertFalse(OnnxSupport.isAdaptiveCandidate(
            config, PREFIX, 1, () -> Set.of(OrtProvider.CPU), () -> snapshot(4, 0.2, expectedTotal - 1)));
        assertTrue(OnnxSupport.isAdaptiveCandidate(
            config, PREFIX, 1, () -> Set.of(OrtProvider.CPU), () -> snapshot(4, 0.2, expectedTotal)));
    }

    @Test
    void isAdaptiveCandidateCatchesUncheckedIOException(@TempDir Path dir) throws IOException {
        Path model = writeFile(dir.resolve("model.onnx"), (int) MODEL_BYTES);
        Path tokenizer = writeFile(dir.resolve("tokenizer.json"), 16);
        ModelConfig config = configOf(model.toString(), tokenizer.toString(), "CPU");

        assertFalse(OnnxSupport.isAdaptiveCandidate(
            config,
            PREFIX,
            1,
            () -> Set.of(OrtProvider.CPU),
            () -> { throw new UncheckedIOException(new IOException("probe failed")); }));
    }

    @ParameterizedTest
    @ValueSource(strings = {"bad\0path", "?invalid*"})
    void modelConfigHasFilesReturnsFalseOnMalformedPaths(String badPath) {
        var props = new Properties();
        props.setProperty(PREFIX + ".model", badPath);
        assertFalse(ModelConfig.of(props).hasFiles(PREFIX + ".model"));
    }

    private static ModelConfig configOf(String modelPath, String tokenizerPath, String provider) {
        var props = new Properties();
        props.setProperty(PREFIX + ".model", modelPath);
        props.setProperty(PREFIX + ".tokenizer", tokenizerPath);
        props.setProperty("onnx.provider", provider);
        return ModelConfig.of(props);
    }

    private static Path writeFile(Path path, int sizeBytes) throws IOException {
        return Files.write(path, new byte[sizeBytes]);
    }

    private static <T> Supplier<T> counting(AtomicInteger counter, T value) {
        return () -> {
            counter.incrementAndGet();
            return value;
        };
    }

    private static SystemResources snapshot(int processors, Double load, Long freeMemory, Gpu... devices) {
        return new SystemResources(new SystemResources.Installed(processors, 1000L),
            new SystemResources.Available(load, freeMemory, new SystemResources.Disk(".", null)),
            List.of(devices));
    }
}
