package escoria.operations.support;

import escoria.protocol.SystemResources;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LlamaSupportTest {

    @Test
    void buildsCommandForUnifiedLlamaAndLegacyLlamaCli(@TempDir Path dir) {
        Path unified = dir.resolve("llama.exe");
        Path legacy = dir.resolve("llama-cli.exe");
        Path model = dir.resolve("model.gguf");

        var props = new Properties();
        props.setProperty(LlamaSupport.CONTEXT_KEY, "4096");
        props.setProperty(LlamaSupport.THREADS_KEY, "6");
        props.setProperty(LlamaSupport.GPU_LAYERS_KEY, "auto");
        ModelConfig config = ModelConfig.of(props);

        var request = new LlamaSupport.Request("Hello", 32, 0, 0.2, 42, Duration.ofSeconds(15));

        List<String> unifiedCmd = LlamaSupport.buildCommand(unified, model, config, request, dir.resolve("prompt.txt"));
        assertEquals(unified.toString(), unifiedCmd.get(0));
        assertEquals("completion", unifiedCmd.get(1));
        assertTrue(unifiedCmd.containsAll(List.of("-m", model.toString(), "-f", dir.resolve("prompt.txt").toString(), "-c", "4096", "-n", "32", "-t", "6", "--temp", "0.2", "-s", "42", "-ngl", "auto")));

        List<String> legacyCmd = LlamaSupport.buildCommand(legacy, model, config, LlamaSupport.Request.of("Hi", 16), dir.resolve("prompt.txt"));
        assertEquals(legacy.toString(), legacyCmd.get(0));
        assertFalse(legacyCmd.contains("completion"));
        assertTrue(legacyCmd.contains("-no-cnv"));
    }

    @Test
    void validatesRequestArguments() {
        assertThrows(IllegalArgumentException.class, () -> LlamaSupport.Request.of("  ", 10));
        assertThrows(IllegalArgumentException.class, () -> LlamaSupport.Request.of("Hi", 0));
        assertThrows(IllegalArgumentException.class, () -> new LlamaSupport.Request("Hi", 10, -1, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new LlamaSupport.Request("Hi", 10, 0, -0.5, null, null));
        assertThrows(IllegalArgumentException.class, () -> new LlamaSupport.Request("Hi", 10, 0, null, null, Duration.ZERO));
    }

    @Test
    void adaptiveCandidateChecksFilesAndSystemHeadroom(@TempDir Path dir) throws Exception {
        Path bin = dir.resolve("llama.exe");
        Path model = dir.resolve("small.gguf");
        Files.writeString(bin, "binary", StandardCharsets.UTF_8);
        Files.write(model, new byte[1024]);

        var props = new Properties();
        props.setProperty(LlamaSupport.BINARY_KEY, bin.toString());
        props.setProperty(LlamaSupport.MODEL_KEY, model.toString());
        ModelConfig config = ModelConfig.of(props);
        assertTrue(LlamaSupport.isConfigured(config));

        SystemResources healthy = resources(8, 16_000_000L, 0.25);
        assertTrue(LlamaSupport.isAdaptiveCandidate(config, 4, () -> healthy));

        SystemResources lowRam = resources(8, 512L, 0.25);
        assertFalse(LlamaSupport.isAdaptiveCandidate(config, 4, () -> lowRam));

        SystemResources highCpu = resources(8, 16_000_000L, 0.95);
        assertFalse(LlamaSupport.isAdaptiveCandidate(config, 4, () -> highCpu));

        // With GPU offload configured, high CPU load does not disqualify the candidate.
        props.setProperty(LlamaSupport.GPU_LAYERS_KEY, "auto");
        assertTrue(LlamaSupport.isAdaptiveCandidate(ModelConfig.of(props), 4, () -> highCpu));
    }

    @Test
    void executesDirectChildProcessHandlesOutputFailureAndTimeout(@TempDir Path dir) throws Exception {
        String javaBin = Path.of(System.getProperty("java.home"), "bin",
            System.getProperty("os.name", "").toLowerCase().contains("win") ? "java.exe" : "java").toString();
        String classpath = System.getProperty("java.class.path");

        LlamaSupport.Response ok = LlamaSupport.executeCommand(
            List.of(javaBin, "-cp", classpath, MockCli.class.getName(), "ok", "generated answer"),
            dir,
            Duration.ofSeconds(15)
        );
        assertEquals("generated answer", ok.text().strip());
        assertTrue(ok.durationMillis() >= 0);

        IOException failed = assertThrows(IOException.class, () -> LlamaSupport.executeCommand(
            List.of(javaBin, "-cp", classpath, MockCli.class.getName(), "fail", "bad gguf"),
            dir,
            Duration.ofSeconds(15)
        ));
        assertTrue(failed.getMessage().contains("bad gguf"));

        IOException timedOut = assertThrows(IOException.class, () -> LlamaSupport.executeCommand(
            List.of(javaBin, "-cp", classpath, MockCli.class.getName(), "sleep", "5000"),
            dir,
            Duration.ofMillis(300)
        ));
        assertTrue(timedOut.getMessage().contains("timed out"));
    }

    private static SystemResources resources(int processors, long freeMemoryBytes, double cpuLoad) {
        return new SystemResources(
            new SystemResources.Installed(processors, 32_000_000L),
            new SystemResources.Available(cpuLoad, freeMemoryBytes, null),
            List.of()
        );
    }

    public static final class MockCli {
        public static void main(String[] args) throws Exception {
            String mode = args.length > 0 ? args[0] : "ok";
            String payload = args.length > 1 ? args[1] : "";
            switch (mode) {
                case "ok" -> System.out.print(payload);
                case "fail" -> {
                    System.err.print(payload);
                    System.exit(3);
                }
                case "sleep" -> Thread.sleep(Long.parseLong(payload));
                default -> System.exit(1);
            }
        }
    }
}
