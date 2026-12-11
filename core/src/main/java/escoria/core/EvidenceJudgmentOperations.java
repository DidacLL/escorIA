package escoria.core;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import escoria.callable.RuntimeBindings;
import escoria.callable.semantic.EvidenceClaim;
import escoria.callable.semantic.EvidenceVerdict;
import escoria.core.semantic.DebertaEntailment;
import escoria.core.semantic.TokenizerRuntime;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

final class EvidenceJudgmentOperations {
    private static final String GROUP = "semantic.nli";
    private static final String MODEL_DIRECTORY = "modelDirectory";
    private static final String THREADS = "threads";
    private static final int DEFAULT_THREADS = 2;
    private static final List<String> ASSETS = List.of("config.json", "tokenizer.json", "model_quantized.onnx");

    private EvidenceJudgmentOperations() {}

    static DebertaEntailment register(Operations operations, RuntimeBindings bindings, Settings settings) {
        var defaults = JsonNodeFactory.instance.objectNode().putNull(MODEL_DIRECTORY).put(THREADS, DEFAULT_THREADS);
        settings.register(GROUP, "nli.json", defaults, true, EvidenceJudgmentOperations::assess);
        var effective = settings.effective(GROUP);
        var directory = effective.path(MODEL_DIRECTORY).isTextual()
                ? Path.of(effective.path(MODEL_DIRECTORY).textValue()) : null;
        var entailment = new DebertaEntailment(directory, effective.path(THREADS).asInt(DEFAULT_THREADS));
        var reason = directory == null ? "Configure a readable local mDeBERTa model directory in semantic.nli"
                : TokenizerRuntime.unavailableReason();
        operations.register(bindings, "judge.evidence.nli", "Judge evidence with NLI",
                "Assess whether the supplied material supports or contradicts a declarative claim.",
                EvidenceClaim.class, EvidenceVerdict.class, entailment::judge, reason);
        return entailment;
    }

    private static Settings.Assessment assess(JsonNode saved) {
        var effective = JsonNodeFactory.instance.objectNode().putNull(MODEL_DIRECTORY).put(THREADS, DEFAULT_THREADS);
        if (!saved.isObject()) return new Settings.Assessment(effective, List.of("Expected an object"));
        var problems = new ArrayList<String>();
        var threads = saved.path(THREADS);
        if (!threads.isMissingNode()) {
            if (threads.isIntegralNumber() && threads.canConvertToInt() && threads.intValue() > 0) {
                effective.put(THREADS, threads.intValue());
            } else {
                problems.add("threads must be a positive integer");
            }
        }
        var model = saved.path(MODEL_DIRECTORY);
        if (!model.isNull() && !model.isMissingNode()) {
            try {
                if (!model.isTextual() || model.textValue().isBlank()) {
                    throw new IllegalArgumentException("modelDirectory must be an absolute path");
                }
                var path = Path.of(model.textValue());
                if (!path.isAbsolute()) throw new IllegalArgumentException("modelDirectory must be an absolute path");
                for (String file : ASSETS) {
                    var asset = path.resolve(file);
                    if (!Files.isRegularFile(asset) || !Files.isReadable(asset)) {
                        problems.add("Missing or unreadable mDeBERTa artifact: " + asset);
                    }
                }
                if (problems.isEmpty()) effective.put(MODEL_DIRECTORY, path.toString());
            } catch (InvalidPathException invalid) {
                problems.add("Invalid modelDirectory: " + invalid.getInput());
            } catch (IllegalArgumentException | SecurityException invalid) {
                problems.add(invalid.getMessage() == null ? "Cannot access modelDirectory" : invalid.getMessage());
            }
        }
        return new Settings.Assessment(effective, problems);
    }
}
