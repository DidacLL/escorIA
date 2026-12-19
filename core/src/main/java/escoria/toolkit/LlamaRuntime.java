package escoria.toolkit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Direct local {@code llama.cpp} execution via {@link ProcessBuilder} (no external HTTP server
 * or TCP daemon). Runs any owner-configured GGUF model through {@code llama-completion} or
 * {@code llama-cli}, supporting CPU/GPU layer offloading ({@code -ngl}) and GBNF grammar constraints.
 */
public final class LlamaRuntime {

    private LlamaRuntime() {}

    /** Returns {@code true} when both {@code llama.bin} and {@code llama.model} exist on disk. */
    public static boolean isConfigured() {
        return ModelConfig.hasExistingPaths("llama.bin", "llama.model");
    }

    /** Runs a direct local completion without a grammar constraint. */
    public static String complete(String prompt, double temperature, int maxTokens)
        throws IOException, InterruptedException {
        return complete(prompt, temperature, maxTokens, null);
    }

    /**
     * Runs a direct local completion, optionally constrained by a GBNF grammar string.
     * Prompt and grammar are passed via temporary UTF-8 files to avoid OS command-line length
     * and quoting limits.
     */
    public static String complete(
        String prompt, double temperature, int maxTokens, String gbnfGrammar
    ) throws IOException, InterruptedException {

        Path bin = ModelConfig.getPath("llama.bin").orElseThrow(() ->
            new IllegalStateException("Configure llama.bin (e.g. llama-completion.exe) in " + ModelConfig.FILE));
        Path model = ModelConfig.getPath("llama.model").orElseThrow(() ->
            new IllegalStateException("Configure llama.model (path to any .gguf file) in " + ModelConfig.FILE));

        if (!Files.isRegularFile(bin)) {
            throw new IllegalStateException("llama.bin not found: " + bin);
        }
        if (!Files.isRegularFile(model)) {
            throw new IllegalStateException("llama.model not found: " + model);
        }

        int gpuLayers = ModelConfig.getInt("llama.gpuLayers", 99);
        int ctxSize = ModelConfig.getInt("llama.ctxSize", 2048);
        int threads = ModelConfig.getInt("llama.threads", Math.max(1, Runtime.getRuntime().availableProcessors() / 2));
        int timeoutSeconds = Math.max(5, ModelConfig.getInt("llama.timeout.seconds", 60));

        Path promptFile = Files.createTempFile("escoria-prompt-", ".txt");
        Path grammarFile = gbnfGrammar != null && !gbnfGrammar.isBlank()
            ? Files.createTempFile("escoria-grammar-", ".gbnf")
            : null;
        try {
            Files.writeString(promptFile, prompt, StandardCharsets.UTF_8);
            if (grammarFile != null) {
                Files.writeString(grammarFile, gbnfGrammar, StandardCharsets.UTF_8);
            }

            List<String> command = new ArrayList<>();
            command.add(bin.toAbsolutePath().toString());
            command.add("-m");
            command.add(model.toAbsolutePath().toString());
            command.add("-ngl");
            command.add(Integer.toString(gpuLayers));
            command.add("-c");
            command.add(Integer.toString(ctxSize));
            command.add("-t");
            command.add(Integer.toString(threads));
            command.add("-n");
            command.add(Integer.toString(maxTokens > 0 ? maxTokens : 128));
            command.add("--temp");
            command.add(Double.toString(temperature));
            command.add("-no-cnv");
            command.add("--no-display-prompt");
            command.add("--simple-io");
            command.add("-f");
            command.add(promptFile.toAbsolutePath().toString());
            if (grammarFile != null) {
                command.add("--grammar-file");
                command.add(grammarFile.toAbsolutePath().toString());
            }

            var process = new ProcessBuilder(command)
                .directory(bin.getParent().toFile())
                .start();
            process.getOutputStream().close();

            var stdout = new StringBuilder();
            var stderr = new StringBuilder();
            Thread outReader = Thread.ofPlatform().daemon().start(() -> readStream(process.getInputStream(), stdout));
            Thread errReader = Thread.ofPlatform().daemon().start(() -> readStream(process.getErrorStream(), stderr));

            boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                throw new IOException("llama.cpp timed out after " + timeoutSeconds + " s");
            }
            outReader.join(2000);
            errReader.join(2000);

            if (process.exitValue() != 0) {
                throw new IOException("llama.cpp exited with code " + process.exitValue()
                    + (stderr.isEmpty() ? "" : ": " + stderr.toString().strip()));
            }
            String result = stdout.toString().strip();
            if (result.endsWith("[end of text]")) {
                result = result.substring(0, result.length() - "[end of text]".length()).strip();
            }
            return result;
        } finally {
            Files.deleteIfExists(promptFile);
            if (grammarFile != null) {
                Files.deleteIfExists(grammarFile);
            }
        }
    }

    /** Builds a GBNF grammar restricting output strictly to one of the supplied literal choices. */
    public static String literalChoiceGrammar(Iterable<String> choices) {
        var alternatives = new ArrayList<String>();
        for (String choice : choices) {
            String escaped = choice.replace("\\", "\\\\").replace("\"", "\\\"");
            alternatives.add("\"" + escaped + "\"");
        }
        return "root ::= " + String.join(" | ", alternatives) + "\n";
    }

    private static void readStream(java.io.InputStream stream, StringBuilder target) {
        try (stream) {
            byte[] bytes = stream.readAllBytes();
            target.append(new String(bytes, StandardCharsets.UTF_8));
        } catch (IOException ignored) {
            // Stream closed on process exit.
        }
    }
}
