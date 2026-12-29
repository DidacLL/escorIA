package escoria.operations.evidence;

import ai.onnxruntime.OrtException;
import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.families.EvidenceEvaluate;
import escoria.operations.support.ModelConfig;
import escoria.operations.support.OnnxSupport;
import escoria.toolkit.TextProcessing;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Consumer;

/**
 * Scores whether source text entails, contradicts, or is neutral toward a claim statement.
 * Set {@code nli.onnx.model} and {@code nli.onnx.tokenizer}; specify the export order
 * in {@code nli.onnx.labels} if the model's {@code config.json} has no usable labels.
 */
@Describe(title = "NLI Evidence Judge", advanced = true, value = "Uses a local AI model to judge whether a text supports, contradicts, or is neutral toward a statement.")
public class OnnxNliJudge extends Operation<EvidenceEvaluate.Input, EvidenceEvaluate.Result>
    implements EvidenceEvaluate, AutoCloseable {

    private static final String SETTINGS = "nli.onnx";
    private static final ObjectMapper JSON = JsonMapper.builder().build();
    private final ReentrantReadWriteLock lifecycleLock = new ReentrantReadWriteLock();
    private volatile OnnxSupport.LoadedModel model;
    private boolean closed;
    private String logitsOutput;
    private Verdict[] labels;

    public OnnxNliJudge(Core core) {
        super(core);
    }

    public static boolean isConfigured() {
        try {
            return isConfigured(ModelConfig.load());
        } catch (UncheckedIOException unreadable) {
            return false;
        }
    }

    public static boolean isConfigured(Path root) {
        try {
            return isConfigured(ModelConfig.loadFromRoot(root));
        } catch (UncheckedIOException unreadable) {
            return false;
        }
    }

    static boolean isConfigured(ModelConfig config) {
        if (!config.hasFiles(SETTINGS + ".model", SETTINGS + ".tokenizer")) {
            return false;
        }
        try {
            // The label mapping is part of this implementation's actual input contract.
            readLabels(config, config.requirePath(SETTINGS + ".model"));
            return true;
        } catch (IOException | JacksonException | IllegalArgumentException invalid) {
            return false;
        }
    }

    public static boolean isAdaptiveCandidate(Core core) {
        Objects.requireNonNull(core, "core");
        try {
            ModelConfig config = ModelConfig.loadFromRoot(core.getRoot());
            return isConfigured(config) && OnnxSupport.isAdaptiveCandidate(core, config, SETTINGS, 1);
        } catch (UncheckedIOException | InvalidPathException unavailable) {
            return false;
        }
    }

    private void openModel() throws IOException, OrtException {
        var config = ModelConfig.loadFromRoot(core.getRoot());
        labels = readLabels(config, config.requirePath(SETTINGS + ".model"));
        logitsOutput = config.get(SETTINGS + ".output", "logits");
        model = OnnxSupport.open(config, SETTINGS);
    }

    private static Verdict[] readLabels(ModelConfig config, Path modelPath) throws IOException {
        // Exports disagree on class order. Read the labels before interpreting any score.
        var override = config.get(SETTINGS + ".labels");
        String[] names;
        if (override.isPresent()) {
            names = override.get().split(",", -1);
        } else {
            Path metadata = modelPath.resolveSibling("config.json");
            if (!Files.isRegularFile(metadata)) {
                throw new IllegalArgumentException("Set nli.onnx.labels in model output order or supply config.json with id2label.");
            }
            var idToLabel = JSON.readTree(metadata.toFile()).path("id2label");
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
    public void close() {
        var writeLock = lifecycleLock.writeLock();
        writeLock.lock();
        try {
            closed = true;
            if (model != null) {
                model.close();
                model = null;
            }
        } finally {
            writeLock.unlock();
        }
    }

    private void ensureModel() throws IOException, OrtException {
        if (model == null) {
            synchronized (this) {
                if (model == null) {
                    openModel();
                }
            }
        }
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        var readLock = lifecycleLock.readLock();
        readLock.lock();
        try {
            if (closed) {
                throw new IllegalStateException("OnnxNliJudge has already been closed.");
            }
            Objects.requireNonNull(input, "input");
            if (input.sourceText() == null || input.sourceText().isBlank()
                || input.claim() == null
                || input.claim().statement() == null || input.claim().statement().isBlank()) {
                return new Result(Verdict.UNRESOLVED, null, "Source text and a claim statement are required.");
            }

            try {
                ensureModel();
                var encoded = model.tokenizer().encode(input.sourceText(), input.claim().statement());
                try (var result = OnnxSupport.run(model, encoded, Set.of(logitsOutput))) {
                    if (!(result.get(0).getValue() instanceof float[][] logits)
                        || logits.length != 1 || logits[0].length != labels.length) {
                        throw new IllegalArgumentException("Expected one score per configured NLI class in " + logitsOutput);
                    }
                    return verdict(TextProcessing.softmax(logits[0]));
                }
            } catch (OrtException failure) {
                throw new IllegalStateException("ONNX evidence inference failed", failure);
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        } finally {
            readLock.unlock();
        }
    }

    private Result verdict(double[] probabilities) {
        int winner = 0;
        for (int i = 1; i < probabilities.length; i++) {
            if (probabilities[i] > probabilities[winner]) {
                winner = i;
            }
        }
        // A tie provides no basis for choosing one verdict over another.
        for (int i = 0; i < probabilities.length; i++) {
            if (i != winner && probabilities[i] == probabilities[winner]) {
                return new Result(Verdict.UNRESOLVED, null, "NLI class scores tie.");
            }
        }
        return new Result(
            labels[winner], probabilities[winner], "ONNX NLI via " + model.provider()
        );
    }
}
