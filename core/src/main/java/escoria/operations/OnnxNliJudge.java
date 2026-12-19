package escoria.operations;

import ai.djl.huggingface.tokenizers.Encoding;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtException;
import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.EvidenceJudge;
import escoria.toolkit.ModelConfig;
import escoria.toolkit.OnnxSupport;
import escoria.toolkit.TextProcessing;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Natural-language inference evidence judgment using any owner-configured local ONNX NLI model
 * ({@code nli.onnx.model}, {@code nli.onnx.tokenizer}, and {@code nli.onnx.labels} in {@link ModelConfig}).
 * Retains the loaded ONNX session across Runs via {@link OnnxSupport}.
 */
public class OnnxNliJudge extends Operation<EvidenceJudge.Input, EvidenceJudge.Result>
    implements EvidenceJudge, AutoCloseable {

    private OnnxSupport.LoadedModel model;

    public OnnxNliJudge(Core core) {
        super(core);
    }

    private synchronized OnnxSupport.LoadedModel ensureModel() throws IOException, OrtException {
        if (model == null) {
            Path modelPath = ModelConfig.getPath("nli.onnx.model").orElseThrow(() ->
                new IllegalStateException("Configure nli.onnx.model in " + ModelConfig.FILE));
            Path tokenizerPath = ModelConfig.getPath("nli.onnx.tokenizer").orElseThrow(() ->
                new IllegalStateException("Configure nli.onnx.tokenizer in " + ModelConfig.FILE));
            model = OnnxSupport.open(modelPath, tokenizerPath, 512);
        }
        return model;
    }

    @Override
    public synchronized void close() {
        if (model != null) {
            model.close();
            model = null;
        }
    }

    @Override
    public EvidenceJudge.Result execute(EvidenceJudge.Input input, Consumer<EvidenceJudge.Result> output) {
        String[] labels = ModelConfig.get("nli.onnx.labels", "CONTRADICTION,NEUTRAL,ENTAILMENT").split(",");

        try {
            var loaded = ensureModel();
            Encoding encoded = loaded.tokenizer().encode(input.premise(), input.hypothesis());
            Map<String, OnnxTensor> tensors = OnnxSupport.buildTextInputs(loaded.session(), encoded);
            try {
                String outName = loaded.session().getOutputNames().iterator().next();
                try (var result = loaded.session().run(tensors, Set.of(outName))) {
                    float[][] logits = (float[][]) result.get(0).getValue();
                    double[] probs = TextProcessing.softmax(logits[0]);
                    int bestIdx = 0;
                    for (int i = 1; i < probs.length; i++) {
                        if (probs[i] > probs[bestIdx]) {
                            bestIdx = i;
                        }
                    }
                    String rawLabel = bestIdx < labels.length
                        ? labels[bestIdx].strip().toUpperCase(Locale.ROOT)
                        : "NEUTRAL";
                    Verdict verdict = switch (rawLabel) {
                        case "ENTAILMENT", "SUPPORTED" -> Verdict.SUPPORTED;
                        case "CONTRADICTION", "CONTRADICTED" -> Verdict.CONTRADICTED;
                        default -> Verdict.NEUTRAL;
                    };
                    return new EvidenceJudge.Result(
                        verdict, probs[bestIdx],
                        String.format("ONNX NLI %s (%.3f, %s)", rawLabel, probs[bestIdx], loaded.provider())
                    );
                }
            } finally {
                OnnxSupport.closeAll(tensors);
            }
        } catch (OrtException failure) {
            throw new IllegalStateException("ONNX NLI inference failed: " + failure.getMessage(), failure);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
