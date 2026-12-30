package escoria.operations;

import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtProvider;
import escoria.core.Core;
import escoria.families.EvidenceEvaluate;
import escoria.families.Extract;
import escoria.families.Rank;
import escoria.families.TextSimilarity;
import escoria.operations.evidence.OnnxNliJudge;
import escoria.operations.extraction.OnnxQaExtract;
import escoria.operations.ranking.LexicalRank;
import escoria.operations.similarity.LexicalSimilarity;
import escoria.operations.support.OnnxTextEncoder;
import escoria.protocol.ApplicationPaths;
import escoria.protocol.SystemResources;
import escoria.routines.evidence.ExtractAndEvaluateRoutine;
import escoria.routines.evidence.StructuredThenNliRoutine;
import escoria.routines.extraction.LocateAndExtractRoutine;
import escoria.routines.ranking.HybridRankRoutine;
import escoria.routines.similarity.EmbeddingTextSimilarityRoutine;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

@Tag("local")
class AdaptiveSelectionIntegrationTest {

    private static final long MODEL_BYTES = 64L;
    private static final List<String> ONNX_PREFIXES = List.of("embedding.onnx", "qa.onnx", "nli.onnx");

    @Test
    void configuredCpuPathSelectsExpectedImplementationsAcrossAllFourFamilies(@TempDir Path root) throws Exception {
        Path model = Files.write(root.resolve("model.onnx"), new byte[(int) MODEL_BYTES]);
        Path tokenizer = Files.write(root.resolve("tokenizer.json"), new byte[16]);
        writeProperties(root, "CPU", model.toString(), tokenizer.toString(), "contradiction,neutral,entailment");

        runProbe(root, "configured-cpu", Long.toString(MODEL_BYTES));
    }

    @Test
    void nliWithoutLabelsOrConfigJsonFallsBackEvenWhenModelAndTokenizerExist(@TempDir Path root) throws Exception {
        Path noLabelsRoot = Files.createDirectories(root.resolve("nli-no-labels"));
        Path model = Files.write(noLabelsRoot.resolve("model.onnx"), new byte[(int) MODEL_BYTES]);
        Path tokenizer = Files.write(noLabelsRoot.resolve("tokenizer.json"), new byte[16]);
        writeProperties(noLabelsRoot, "CPU", model.toString(), tokenizer.toString(), null);

        runProbe(noLabelsRoot, "nli-missing-labels");

        Path siblingConfigRoot = Files.createDirectories(root.resolve("nli-sibling-config"));
        Path model2 = Files.write(siblingConfigRoot.resolve("model.onnx"), new byte[(int) MODEL_BYTES]);
        Path tokenizer2 = Files.write(siblingConfigRoot.resolve("tokenizer.json"), new byte[16]);
        Files.writeString(siblingConfigRoot.resolve("config.json"),
            "{\"id2label\":{\"0\":\"CONTRADICTION\",\"1\":\"NEUTRAL\",\"2\":\"ENTAILMENT\"}}",
            StandardCharsets.UTF_8);
        writeProperties(siblingConfigRoot, "CPU", model2.toString(), tokenizer2.toString(), null);

        runProbe(siblingConfigRoot, "configured-cpu", Long.toString(MODEL_BYTES));

        // Presence of a metadata file does not establish a meaningful NLI label mapping.
        Files.writeString(siblingConfigRoot.resolve("config.json"),
            "{\"id2label\":{\"0\":\"LABEL_0\",\"1\":\"LABEL_1\",\"2\":\"LABEL_2\"}}",
            StandardCharsets.UTF_8);
        runProbe(siblingConfigRoot, "nli-missing-labels");
    }

    @Test
    void unavailableProviderPathFallsBackAcrossAllFourFamilies(@TempDir Path root) throws Exception {
        Path model = Files.write(root.resolve("model.onnx"), new byte[(int) MODEL_BYTES]);
        Path tokenizer = Files.write(root.resolve("tokenizer.json"), new byte[16]);
        writeProperties(root, "CUDA", model.toString(), tokenizer.toString(), "contradiction,neutral,entailment");

        runProbe(root, "unavailable-provider");
    }

    @Test
    void missingEmptyMalformedAndUnconfiguredPathsFallBackAcrossAllFourFamilies(@TempDir Path root) throws Exception {
        Path unconfiguredRoot = Files.createDirectories(root.resolve("unconfigured"));
        runProbe(unconfiguredRoot, "unconfigured");

        Path brokenRoot = Files.createDirectories(root.resolve("broken"));
        Path validTok = Files.write(brokenRoot.resolve("tokenizer.json"), new byte[16]);
        Path emptyModel = Files.write(brokenRoot.resolve("empty.onnx"), new byte[0]);
        Path missingModel = brokenRoot.resolve("missing.onnx");

        var props = new Properties();
        props.setProperty("onnx.provider", "CPU");
        props.setProperty("embedding.onnx.model", emptyModel.toString());
        props.setProperty("embedding.onnx.tokenizer", validTok.toString());
        props.setProperty("qa.onnx.model", missingModel.toString());
        props.setProperty("qa.onnx.tokenizer", validTok.toString());
        props.setProperty("nli.onnx.model", "?invalid*");
        props.setProperty("nli.onnx.tokenizer", validTok.toString());
        storeProperties(brokenRoot, props);

        runProbe(brokenRoot, "fallback-only");

        Path malformedRoot = Files.createDirectories(root.resolve("malformed-properties"));
        Path configuration = Files.createDirectories(malformedRoot.resolve("configuration"));
        Files.writeString(configuration.resolve("escoria.properties"), "onnx.provider=\\uNOPE");
        runProbe(malformedRoot, "unconfigured");
    }

    private static void writeProperties(
        Path root, String provider, String modelPath, String tokenizerPath, String nliLabels
    ) throws IOException {
        var props = new Properties();
        props.setProperty("onnx.provider", provider);
        for (String prefix : ONNX_PREFIXES) {
            props.setProperty(prefix + ".model", modelPath);
            props.setProperty(prefix + ".tokenizer", tokenizerPath);
        }
        if (nliLabels != null) {
            props.setProperty("nli.onnx.labels", nliLabels);
        }
        storeProperties(root, props);
    }

    private static void storeProperties(Path root, Properties props) throws IOException {
        Path configDir = Files.createDirectories(root.resolve("configuration"));
        try (var writer = Files.newBufferedWriter(configDir.resolve("escoria.properties"), StandardCharsets.UTF_8)) {
            props.store(writer, null);
        }
    }

    private static void runProbe(Path root, String... scenarioArgs) throws Exception {
        String javaExe = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        var command = new ArrayList<String>();
        command.add(javaExe);
        command.add("-cp");
        command.add(System.getProperty("java.class.path"));
        command.add("-Descoria.root=" + root.toAbsolutePath().normalize());
        command.add(Probe.class.getName());
        command.addAll(List.of(scenarioArgs));

        Process process = new ProcessBuilder(command)
            .redirectErrorStream(true)
            .start();

        CompletableFuture<String> outputFuture = CompletableFuture.supplyAsync(() -> {
            try {
                return new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException failure) {
                return "Failed to read subprocess output: " + failure.getMessage();
            }
        });

        try {
            boolean finished = process.waitFor(30, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                process.waitFor(5, TimeUnit.SECONDS);
                String partialOutput = outputFuture.getNow("<still reading>");
                throw new AssertionError("Subprocess timed out for scenario " + List.of(scenarioArgs)
                    + "\nOutput:\n" + partialOutput);
            }
            String output = outputFuture.get(5, TimeUnit.SECONDS);
            assertEquals(0, process.exitValue(),
                "Subprocess failed for scenario " + List.of(scenarioArgs)
                    + " with exit code " + process.exitValue() + "\nOutput:\n" + output);
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    public static final class Probe {

        public static void main(String[] args) {
            int exitCode = 1;
            Core core = new Core(ApplicationPaths.ROOT);
            try {
                core.start();
                String scenario = args[0];
                switch (scenario) {
                    case "configured-cpu" -> verifyConfiguredCpu(core, Long.parseLong(args[1]));
                    case "nli-missing-labels" -> verifyNliMissingLabels(core);
                    case "unavailable-provider" -> verifyUnavailableProvider(core);
                    case "unconfigured" -> verifyUnconfigured(core);
                    case "fallback-only" -> assertAllFallbacks(core);
                    default -> throw new IllegalArgumentException("Unknown scenario: " + scenario);
                }
                exitCode = 0;
            } catch (Throwable failure) {
                failure.printStackTrace(System.err);
                exitCode = 1;
            } finally {
                core.stop();
            }
            System.exit(exitCode);
        }

        private static void verifyConfiguredCpu(Core core, long modelBytes) {
            require(OnnxTextEncoder.isConfigured(), "Expected OnnxTextEncoder.isConfigured() == true");
            require(OnnxQaExtract.isConfigured(), "Expected OnnxQaExtract.isConfigured() == true");
            require(OnnxNliJudge.isConfigured(), "Expected OnnxNliJudge.isConfigured() == true");

            boolean cpuProvider = OrtEnvironment.getAvailableProviders().contains(OrtProvider.CPU);
            requireAdaptiveMatchesObservedHeadroom(
                core, cpuProvider, modelBytes, 2,
                HybridRankRoutine.class, LexicalRank.class,
                Rank::adaptive, "Rank.adaptive(core)"
            );
            requireAdaptiveMatchesObservedHeadroom(
                core, cpuProvider, modelBytes, 1,
                EmbeddingTextSimilarityRoutine.class, LexicalSimilarity.class,
                TextSimilarity::adaptive, "TextSimilarity.adaptive(core)"
            );
            requireAdaptiveMatchesObservedHeadroom(
                core, cpuProvider, modelBytes, 1,
                OnnxQaExtract.class, LocateAndExtractRoutine.class,
                Extract::adaptive, "Extract.adaptive(core)"
            );
            requireAdaptiveMatchesObservedHeadroom(
                core, cpuProvider, modelBytes, 1,
                StructuredThenNliRoutine.class, ExtractAndEvaluateRoutine.class,
                EvidenceEvaluate::adaptive, "EvidenceEvaluate.adaptive(core)"
            );
        }

        private static void requireAdaptiveMatchesObservedHeadroom(
                Core core,
                boolean cpuProvider,
                long modelBytes,
                int minProcessors,
                Class<?> neural,
                Class<?> fallback,
                java.util.function.Function<Core, Class<?>> selector,
                String label) {
            boolean before = cpuProvider && hasCpuHeadroom(core.getSystemResources(), modelBytes, minProcessors);
            Class<?> actual = selector.apply(core);
            boolean after = cpuProvider && hasCpuHeadroom(core.getSystemResources(), modelBytes, minProcessors);
            Class<?> expectedBefore = before ? neural : fallback;
            Class<?> expectedAfter = after ? neural : fallback;
            if (!Objects.equals(expectedBefore, actual) && !Objects.equals(expectedAfter, actual)) {
                throw new AssertionError(label + ": expected " + expectedBefore
                    + (expectedBefore.equals(expectedAfter) ? "" : " or " + expectedAfter)
                    + " but got " + actual);
            }
        }

        private static void verifyNliMissingLabels(Core core) {
            require(OnnxTextEncoder.isConfigured(), "Expected OnnxTextEncoder.isConfigured() == true");
            require(OnnxQaExtract.isConfigured(), "Expected OnnxQaExtract.isConfigured() == true");
            require(!OnnxNliJudge.isConfigured(),
                "Expected OnnxNliJudge.isConfigured() == false without nli.onnx.labels or sibling config.json");
            require(!OnnxNliJudge.isAdaptiveCandidate(core),
                "Expected OnnxNliJudge.isAdaptiveCandidate(core) == false without label source");
            requireEqual(ExtractAndEvaluateRoutine.class, EvidenceEvaluate.adaptive(core),
                "EvidenceEvaluate.adaptive(core)");
        }

        private static void verifyUnavailableProvider(Core core) {
            require(OnnxTextEncoder.isConfigured(), "Expected OnnxTextEncoder.isConfigured() == true");
            require(OnnxQaExtract.isConfigured(), "Expected OnnxQaExtract.isConfigured() == true");
            require(OnnxNliJudge.isConfigured(), "Expected OnnxNliJudge.isConfigured() == true");
            require(!OrtEnvironment.getAvailableProviders().contains(OrtProvider.CUDA),
                "Expected CUDA to be absent in CPU-only ONNX Runtime");
            assertAllFallbacks(core);
        }

        private static void verifyUnconfigured(Core core) {
            require(!OnnxTextEncoder.isConfigured(), "Expected OnnxTextEncoder.isConfigured() == false");
            require(!OnnxQaExtract.isConfigured(), "Expected OnnxQaExtract.isConfigured() == false");
            require(!OnnxNliJudge.isConfigured(), "Expected OnnxNliJudge.isConfigured() == false");
            assertAllFallbacks(core);
        }

        private static void assertAllFallbacks(Core core) {
            requireEqual(LexicalRank.class, Rank.adaptive(core), "Rank.adaptive(core)");
            requireEqual(LexicalSimilarity.class, TextSimilarity.adaptive(core), "TextSimilarity.adaptive(core)");
            requireEqual(LocateAndExtractRoutine.class, Extract.adaptive(core), "Extract.adaptive(core)");
            requireEqual(ExtractAndEvaluateRoutine.class, EvidenceEvaluate.adaptive(core), "EvidenceEvaluate.adaptive(core)");
        }

        private static boolean hasCpuHeadroom(SystemResources resources, long modelBytes, int minProcessors) {
            var available = resources.available();
            if (available.freeMemoryBytes() != null && available.freeMemoryBytes() < modelBytes) {
                return false;
            }
            return resources.installed().logicalProcessors() >= minProcessors
                && (available.cpuLoad() == null || available.cpuLoad() < 0.90);
        }

        private static void require(boolean condition, String message) {
            if (!condition) {
                throw new AssertionError(message);
            }
        }

        private static void requireEqual(Object expected, Object actual, String label) {
            if (!Objects.equals(expected, actual)) {
                throw new AssertionError(label + ": expected " + expected + " but got " + actual);
            }
        }
    }
}
