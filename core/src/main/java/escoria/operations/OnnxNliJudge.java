package escoria.operations;

import ai.onnxruntime.OrtException;
import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.EvidenceJudge;
import escoria.toolkit.ModelConfig;
import escoria.toolkit.OnnxSupport;
import escoria.toolkit.TextProcessing;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Scores whether a premise entails, contradicts, or is neutral toward a claim.
 * Set {@code nli.onnx.model} and {@code nli.onnx.tokenizer}; specify the export order
 * in {@code nli.onnx.labels} if the model's {@code config.json} has no usable labels.
 */
public class OnnxNliJudge extends Operation<EvidenceJudge.Input, EvidenceJudge.Result>
    implements EvidenceJudge, AutoCloseable {

    private OnnxSupport.LoadedModel model;
    private Verdict[] labels;

    public OnnxNliJudge(Core core) {
        super(core);
    }

    public static boolean isConfigured() {
        return ModelConfig.hasFiles("nli.onnx.model", "nli.onnx.tokenizer");
    }

    private void openModel() throws IOException, OrtException {
        Path modelPath = ModelConfig.getPath("nli.onnx.model").orElseThrow(() ->
            new IllegalStateException("Configure nli.onnx.model in " + ModelConfig.FILE));
        Path tokenizer = ModelConfig.getPath("nli.onnx.tokenizer").orElseThrow(() ->
            new IllegalStateException("Configure nli.onnx.tokenizer in " + ModelConfig.FILE));
        labels = readLabels(modelPath);
        model = OnnxSupport.open(modelPath, tokenizer, ModelConfig.getInt("nli.onnx.maxTokens", 512));
    }

    private static Verdict[] readLabels(Path modelPath) throws IOException {
        // Exports disagree on class order. Read the labels before interpreting any score.
        var override = ModelConfig.get("nli.onnx.labels");
        String[] names;
        if (override.isPresent()) {
            names = override.get().split(",", -1);
        } else {
            Path metadata = modelPath.resolveSibling("config.json");
            if (!Files.isRegularFile(metadata)) {
                throw new IllegalArgumentException("Set nli.onnx.labels in model output order or supply config.json with id2label.");
            }
            var idToLabel = JsonMapper.builder().build().readTree(metadata.toFile()).path("id2label");
            if (!idToLabel.isObject() || idToLabel.size() != 3) {
                throw new IllegalArgumentException("Expected three entries in config.json id2label or an explicit nli.onnx.labels override.");
            }
            names = new String[3];
            for (int i = 0; i < names.length; i++) {
                names[i] = idToLabel.path(Integer.toString(i)).asString("");
            }
        }
        if (names.length != 3) {
            throw new IllegalArgumentException("Expected exactly three NLI labels in model output order.");
        }
        Verdict[] labels = new Verdict[3];
        var seen = EnumSet.noneOf(Verdict.class);
        for (int i = 0; i < names.length; i++) {
            labels[i] = switch (names[i].strip().toUpperCase(Locale.ROOT)) {
                case "ENTAILMENT", "SUPPORTED" -> Verdict.SUPPORTED;
                case "CONTRADICTION", "CONTRADICTED" -> Verdict.CONTRADICTED;
                case "NEUTRAL" -> Verdict.NEUTRAL;
                default -> throw new IllegalArgumentException("Unknown NLI label at index " + i + ": " + names[i]);
            };
            if (!seen.add(labels[i])) {
                throw new IllegalArgumentException("NLI labels must map to three distinct verdicts.");
            }
        }
        return labels;
    }

    @Override
    public synchronized void close() {
        if (model != null) {
            model.close();
            model = null;
        }
    }

    @Override
    public synchronized EvidenceJudge.Result execute(EvidenceJudge.Input input, Consumer<EvidenceJudge.Result> output) {
        if (input.premise() == null || input.premise().isBlank()
            || input.hypothesis() == null || input.hypothesis().isBlank()) {
            return new EvidenceJudge.Result(Verdict.UNRESOLVED, null, "A premise and a hypothesis are required.");
        }

        try {
            if (model == null) {
                openModel();
            }
            float[] logits = OnnxSupport.classificationLogits(model, input.premise(), input.hypothesis());
            if (logits.length != labels.length) {
                throw new IllegalArgumentException("Expected one score per configured NLI class.");
            }
            return verdict(TextProcessing.softmax(logits));
        } catch (OrtException failure) {
            throw new IllegalStateException("ONNX evidence inference failed", failure);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private EvidenceJudge.Result verdict(double[] probabilities) {
        int winner = 0;
        for (int i = 1; i < probabilities.length; i++) {
            if (probabilities[i] > probabilities[winner]) {
                winner = i;
            }
        }
        // A tie provides no basis for choosing one verdict over another.
        for (int i = 0; i < probabilities.length; i++) {
            if (i != winner && probabilities[i] == probabilities[winner]) {
                return new EvidenceJudge.Result(Verdict.UNRESOLVED, null, "NLI class scores tie.");
            }
        }
        return new EvidenceJudge.Result(
            labels[winner], probabilities[winner], "ONNX NLI via " + model.provider()
        );
    }
}
