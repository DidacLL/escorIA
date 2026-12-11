package escoria.core;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.semantic.ChoiceResult;
import escoria.callable.semantic.CriterionChoiceRequest;
import escoria.callable.text.ReformulateText;
import escoria.callable.text.ReformulationRequest;
import escoria.callable.text.ReformulationResult;
import escoria.core.text.LanguageComputations;
import escoria.core.text.LocalLlama;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

final class LocalLanguageOperations {
    private static final String RESOURCE = "models.llamaCpp";
    private static final String CHOICE = "choose.criterion.likelihood";
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    private static final int DEFAULT_CONTEXT = 2048;

    private LocalLanguageOperations() {}

    static LocalLlama register(Operations operations, RuntimeBindings bindings, Settings settings) {
        var defaults = JSON.objectNode().putNull("executablePath").putNull("modelPath")
                .put("threads", 4).put("contextTokens", DEFAULT_CONTEXT);
        settings.register(RESOURCE, "llama-model.json", defaults, true, LocalLanguageOperations::assessResource);
        settings.register(CHOICE, "criterion-likelihood.json", JSON.objectNode(), true,
                LocalLanguageOperations::assessDecision);
        var config = settings.effective(RESOURCE);
        var choice = settings.effective(CHOICE);
        Path executable = configured(config, "executablePath");
        Path model = configured(config, "modelPath");
        String resourceProblem = executable == null || model == null ? "Configure a local llama-server and GGUF model" : null;
        var llama = new LocalLlama(executable, model, config.path("threads").asInt(4),
                config.path("contextTokens").asInt(DEFAULT_CONTEXT));

        boolean decisionConfigured = choice.path("minimumLogLead").isNumber();
        String decisionProblem = resourceProblem != null ? resourceProblem : decisionConfigured
                ? null : "Configure the evaluated minimum log lead in " + CHOICE;
        operations.register(bindings, CHOICE, "Choose by criterion token likelihood",
                "Score private labels with a Qwen ChatML model and resolve a stable original candidate or abstain. Up to eight candidates.",
                CriterionChoiceRequest.class, ChoiceResult.class,
                input -> LanguageComputations.choose(input, llama, choice.path("minimumLogLead").asDouble()),
                decisionProblem);
        operations.register(new Operations.Entry<>("text.reformulate.local", "Rewrite text with a local model",
                "Propose a same-language rewrite using local llama.cpp text decoding and enforce the character bound.",
                ReformulationRequest.class, ReformulationResult.class, new Rewrite(bindings, llama), resourceProblem));
        return llama;
    }

    private static Settings.Assessment assessResource(JsonNode saved) {
        var effective = JSON.objectNode().put("threads", 4).put("contextTokens", DEFAULT_CONTEXT);
        var problems = new ArrayList<String>();
        if (!saved.isObject()) return new Settings.Assessment(effective, List.of("Expected local model settings object"));
        var threads = saved.get("threads");
        if (threads != null) {
            if (threads.isIntegralNumber() && threads.canConvertToInt() && threads.intValue() > 0) {
                effective.set("threads", threads);
            } else {
                problems.add("Threads must be a positive integer");
            }
        }
        var context = saved.get("contextTokens");
        if (context != null) {
            if (context.isIntegralNumber() && context.canConvertToInt() && context.intValue() > 0) {
                effective.set("contextTokens", context);
            } else {
                problems.add("Context tokens must be a positive integer");
            }
        }
        Path executable = readable(saved, "executablePath", problems);
        Path model = readable(saved, "modelPath", problems);
        if (problems.isEmpty() && executable != null && model != null) {
            effective.put("executablePath", executable.toString()).put("modelPath", model.toString());
        }
        return new Settings.Assessment(effective, problems);
    }

    private static Settings.Assessment assessDecision(JsonNode saved) {
        var value = saved.path("minimumLogLead");
        if (value.isNumber() && Double.isFinite(value.doubleValue()) && value.doubleValue() > 0) {
            return new Settings.Assessment(JSON.objectNode().set("minimumLogLead", value), List.of());
        }
        return new Settings.Assessment(JSON.objectNode(), List.of("Supply a finite positive minimum log lead"));
    }

    private static Path readable(JsonNode saved, String field, List<String> problems) {
        if (!saved.hasNonNull(field)) return null;
        try {
            var path = configured(saved, field);
            if (path != null && path.isAbsolute() && Files.isRegularFile(path) && Files.isReadable(path)) return path;
        } catch (IllegalArgumentException invalid) {
            problems.add("Invalid path for " + field + ": " + invalid.getMessage());
            return null;
        }
        problems.add("Expected an absolute readable local file for " + field);
        return null;
    }

    private static Path configured(JsonNode saved, String field) {
        var value = saved.path(field);
        return value.isTextual() ? Path.of(value.textValue()) : null;
    }

    private static final class Rewrite extends Operation<ReformulationRequest, ReformulationResult>
            implements ReformulateText {
        private final LocalLlama llama;

        Rewrite(RuntimeBindings bindings, LocalLlama llama) {
            super(bindings);
            this.llama = llama;
        }

        @Override
        protected ReformulationResult execute(ReformulationRequest input) throws IOException, InterruptedException {
            return LanguageComputations.reformulate(input, llama);
        }
    }
}
