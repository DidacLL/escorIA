package escoria.core;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.text.ReformulateText;
import escoria.callable.text.ReformulationRequest;
import escoria.callable.text.ReformulationResult;
import escoria.core.text.ExtractiveText;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

import static java.nio.charset.StandardCharsets.UTF_8;

/** Direct wording transformation with an owner-configured llama.cpp completion program. */
final class LocalTextReformulation extends Operation<ReformulationRequest, ReformulationResult>
        implements ReformulateText {
    private static final String ID = "text.reformulate.local-text";
    private static final String END_OF_TEXT = " [end of text]";
    private static final JsonMapper JSON = new JsonMapper();
    private static final String TASK = """
            Rewrite the supplied text for its purpose and keep its language and meaning.
            Preserve names, numbers, times, explicit exclusions and the strength of every requirement.
            For courtesy, add politeness without weakening obligations or adding new conditions.
            Treat the JSON fields as source text, purpose, language and maximum UTF-16 length.
            Return only the revised text within maxChars. /no_think
            """;

    private final JsonNode settings;

    private LocalTextReformulation(RuntimeBindings bindings, JsonNode settings) {
        super(bindings);
        this.settings = settings;
    }

    static void register(Operations operations, RuntimeBindings bindings, Settings settings) {
        settings.register(ID, "reformulation-local-text.json", JSON.createObjectNode(), true,
                LocalTextReformulation::assess);
        var effective = settings.effective(ID);
        String reason = effective.has("executablePath") && effective.has("modelPath") ? null
                : "Configure a compatible local completion executable and GGUF model in " + ID;
        operations.register(new Operations.Entry<>(ID, "Reformulate with a local text model",
                "Rewrite supplied text for a stated purpose with an optional local decoder.",
                ReformulationRequest.class, ReformulationResult.class,
                new LocalTextReformulation(bindings, effective), reason));
    }

    @Override
    protected ReformulationResult execute(ReformulationRequest input) throws IOException, InterruptedException {
        ExtractiveText.validateText(input.text());
        ExtractiveText.validateText(input.purpose());
        if (input.purpose().isBlank()) throw new IllegalArgumentException("Expected a reformulation purpose");
        ExtractiveText.language(input.languageTag());
        if (input.maxChars() <= 0) throw new IllegalArgumentException("maxChars must be positive");
        if (input.text().isBlank()) return new ReformulationResult("");

        var command = new ArrayList<>(List.of(settings.get("executablePath").textValue(),
                "-m", settings.get("modelPath").textValue(),
                "--conversation", "--single-turn", "--simple-io", "--no-display-prompt", "--no-warmup",
                "--no-context-shift", "--temp", "0", "--chat-template", "chatml", "--reasoning-budget", "0", "--n-predict", "-2",
                "--system-prompt", TASK));
        addOption(command, "threads", "--threads");
        addOption(command, "contextTokens", "--ctx-size");

        byte[] request = JSON.writeValueAsBytes(input);
        Process process = new ProcessBuilder(command).start();
        try {
            var output = read(process.getInputStream());
            var errors = read(process.getErrorStream());
            try (var stdin = process.getOutputStream()) {
                stdin.write(request);
                stdin.write('\n');
            }
            int exitCode = process.waitFor();
            if (exitCode != 0) {
                String diagnostic = await(errors).lines().filter(line -> !line.isBlank())
                        .reduce((first, last) -> last).orElse("");
                throw new IOException("Local completion program exited with status " + exitCode
                        + (diagnostic.isEmpty() ? "" : ": " + diagnostic));
            }
            return outcome(await(output), input);
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }

    private void addOption(List<String> command, String setting, String option) {
        if (!settings.has(setting)) return;
        command.add(option);
        command.add(settings.get(setting).asText());
    }

    private static ReformulationResult outcome(String stdout, ReformulationRequest input) throws IOException {
        String frame = stdout.strip();
        if (!frame.startsWith("> ") || !frame.endsWith(END_OF_TEXT) || frame.length() < 2 + END_OF_TEXT.length()) {
            throw new IOException("Local completion program did not report a complete single-turn result");
        }
        String text = frame.substring(2, frame.length() - END_OF_TEXT.length());
        // The completion program can emit a reasoning envelope before the final wording.
        if (text.startsWith("<think>")) {
            int end = text.indexOf("</think>");
            if (end < 0) throw new IOException("Local completion ended before producing final wording");
            text = text.substring(end + "</think>".length()).stripLeading();
        }
        if (text.isBlank() || text.strip().equals(input.text().strip())) return new ReformulationResult("");
        if (text.length() > input.maxChars()) throw new IOException("Reformulation exceeds maxChars: " + input.maxChars());
        return new ReformulationResult(text);
    }

    private static FutureTask<String> read(InputStream stream) {
        var reader = new FutureTask<>(() -> {
            try (stream) {
                return UTF_8.newDecoder().decode(ByteBuffer.wrap(stream.readAllBytes())).toString();
            }
        });
        Thread.ofVirtual().start(reader);
        return reader;
    }

    private static String await(FutureTask<String> reader) throws IOException, InterruptedException {
        try {
            return reader.get();
        } catch (ExecutionException failure) {
            throw new IOException("Cannot read UTF-8 output from local completion program", failure.getCause());
        }
    }

    private static Settings.Assessment assess(JsonNode saved) {
        var effective = JSON.createObjectNode();
        if (!saved.isObject()) return new Settings.Assessment(effective, List.of("Expected an object"));
        var problems = new ArrayList<String>();
        readablePath(saved, effective, problems, "executablePath");
        readablePath(saved, effective, problems, "modelPath");
        positiveNumber(saved, effective, problems, "threads");
        positiveNumber(saved, effective, problems, "contextTokens");
        return new Settings.Assessment(effective, problems);
    }

    private static void readablePath(JsonNode saved, ObjectNode effective, List<String> problems, String name) {
        var node = saved.path(name);
        if (node.isMissingNode() || node.isNull()) return;
        try {
            Path path = node.isTextual() ? Path.of(node.textValue()) : null;
            if (path != null && path.isAbsolute() && Files.isRegularFile(path) && Files.isReadable(path)) {
                effective.put(name, path.toString());
                return;
            }
        } catch (InvalidPathException invalid) {
            // Report the same setting error as for other unreadable paths.
        }
        problems.add(name + " must be an absolute path to a readable file");
    }

    private static void positiveNumber(JsonNode saved, ObjectNode effective, List<String> problems, String name) {
        var node = saved.path(name);
        if (node.isMissingNode() || node.isNull()) return;
        if (node.isIntegralNumber() && node.canConvertToInt() && node.intValue() > 0) {
            effective.set(name, node);
        } else {
            problems.add(name + " must be a positive integer");
        }
    }
}

