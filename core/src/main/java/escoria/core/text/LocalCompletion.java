package escoria.core.text;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import escoria.core.Settings;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;

/** Single-turn adapter for the llama-completion command-line interface. */
public final class LocalCompletion {
    private static final String EOG = " [end of text]";
    private final Settings settings;
    private final String group;

    public LocalCompletion(Settings settings, String group) {
        this.settings = settings;
        this.group = group;
        var defaults = JsonNodeFactory.instance.objectNode().put("enabled", false)
                .putNull("executable").putNull("model").put("contextTokens", 4096).put("threads", 4)
                .put("gpuLayers", 0).put("temperature", 0).put("promptPrefix", "").put("promptSuffix", "");
        settings.register(group, group + ".json", defaults, true, saved -> assess(saved));
    }

    private static Settings.Assessment assess(JsonNode saved) {
        if (saved.isObject() && saved.path("enabled").isBoolean()) {
            if (!saved.get("enabled").booleanValue()) return new Settings.Assessment(saved, List.of());
            if (path(saved, "executable") != null && path(saved, "model") != null
                    && integer(saved, "contextTokens", 1) && integer(saved, "threads", 1)
                    && integer(saved, "gpuLayers", 0) && saved.path("temperature").isNumber()
                    && Double.isFinite(saved.get("temperature").doubleValue())
                    && saved.get("temperature").doubleValue() >= 0
                    && saved.path("promptPrefix").isTextual() && saved.path("promptSuffix").isTextual()) {
                return new Settings.Assessment(saved, List.of());
            }
        }
        return new Settings.Assessment(JsonNodeFactory.instance.nullNode(), List.of("Invalid local completion settings"));
    }

    private static boolean integer(JsonNode config, String field, int minimum) {
        var value = config.path(field);
        return value.isIntegralNumber() && value.canConvertToInt() && value.intValue() >= minimum;
    }

    private static Path path(JsonNode config, String field) {
        if (!config.path(field).isTextual()) return null;
        try {
            var path = Path.of(config.get(field).textValue());
            return path.isAbsolute() ? path : null;
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    public String unavailableReason() {
        return unavailableReason(settings.effective(group));
    }

    private String unavailableReason(JsonNode config) {
        if (!config.isObject()) return "Invalid completion settings in " + group;
        if (!config.path("enabled").booleanValue()) return "Enable and configure a local completion resource in " + group;
        var executable = path(config, "executable");
        if (!Files.isRegularFile(executable) || !Files.isExecutable(executable)) return "Cannot execute " + executable;
        var model = path(config, "model");
        return Files.isRegularFile(model) && Files.isReadable(model) ? null : "Cannot read " + model;
    }

    public String complete(String prompt, String grammar) throws Exception {
        return complete(prompt, grammar, grammar != null);
    }

    String complete(String prompt, String grammar, boolean allowExhaustedContext) throws Exception {
        var config = settings.effective(group);
        var unavailable = unavailableReason(config);
        if (unavailable != null) throw new IOException(unavailable);
        var input = Files.createTempFile("escoria-completion-", ".txt");
        Path grammarFile = null;
        try {
            Files.writeString(input, config.get("promptPrefix").textValue() + prompt + config.get("promptSuffix").textValue());
            var command = new ArrayList<>(List.of(path(config, "executable").toString(),
                    "--model", path(config, "model").toString(), "--binary-file", input.toString(),
                    "--ctx-size", config.get("contextTokens").asText(), "--threads", config.get("threads").asText(),
                    "--gpu-layers", config.get("gpuLayers").asText(), "--temp", config.get("temperature").asText(),
                    "--no-escape", "--no-conversation", "--no-display-prompt", "--simple-io",
                    "--no-context-shift", "--n-predict", "-2", "--log-verbosity", "2", "--log-colors", "off"));
            if (grammar != null) {
                grammarFile = Files.createTempFile("escoria-completion-", ".gbnf");
                Files.writeString(grammarFile, grammar);
                command.add("--grammar-file");
                command.add(grammarFile.toString());
            }
            return run(command, allowExhaustedContext);
        } finally {
            if (grammarFile != null) Files.deleteIfExists(grammarFile);
            Files.deleteIfExists(input);
        }
    }

    private static String run(List<String> command, boolean constrained) throws Exception {
        Process process = new ProcessBuilder(command).start();
        try (var streams = Executors.newFixedThreadPool(2)) {
            try {
                process.getOutputStream().close();
                var stdout = streams.submit(() -> read(process.getInputStream()));
                var stderr = streams.submit(() -> read(process.getErrorStream()));
                int status = process.waitFor();
                String output = stdout.get();
                String diagnostics = stderr.get();
                if (status != 0 || diagnostics.contains("prompt is too long")
                        || diagnostics.contains("input too long: skipped") || diagnostics.contains("truncating input")) {
                    throw new IOException("Completion failed (" + status + "): " + diagnostics.strip());
                }
                boolean exhausted = diagnostics.contains("context full and context shift is disabled => stopping");
                if (exhausted && !constrained) throw new IOException("Completion exhausted the configured context");
                output = removeNewline(removeNewline(output));
                if (exhausted) return output;
                if (output.endsWith(EOG)) return output.substring(0, output.length() - EOG.length());
                String withoutLine = removeNewline(output);
                if (!withoutLine.endsWith(EOG)) throw new IOException("Completion did not report an end-of-generation marker");
                return withoutLine.substring(0, withoutLine.length() - EOG.length());
            } catch (ExecutionException failed) {
                throw new IOException("Cannot read completion output", failed.getCause());
            } finally {
                if (process.isAlive()) process.destroyForcibly();
            }
        }
    }

    private static String read(java.io.InputStream stream) throws IOException {
        try (stream) {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(stream.readAllBytes())).toString();
        }
    }

    private static String removeNewline(String text) throws IOException {
        if (text.endsWith("\r\n")) return text.substring(0, text.length() - 2);
        if (text.endsWith("\n")) return text.substring(0, text.length() - 1);
        throw new IOException("Unexpected completion trailer");
    }
}
