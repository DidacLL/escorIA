package escoria.operations;

import ai.djl.huggingface.tokenizers.Encoding;
import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextExtract;
import escoria.toolkit.ModelConfig;
import escoria.toolkit.OnnxSupport;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Extractive question answering using any owner-configured local ONNX QA model
 * ({@code qa.onnx.model} + {@code qa.onnx.tokenizer} in {@link ModelConfig}).
 */
public class OnnxQaExtract extends Operation<TextExtract.Input, TextExtract.Result>
    implements TextExtract {

    public OnnxQaExtract(Core core) {
        super(core);
    }

    @Override
    public TextExtract.Result execute(TextExtract.Input input, Consumer<TextExtract.Result> output) {
        Path modelPath = ModelConfig.getPath("qa.onnx.model").orElseThrow(() ->
            new IllegalStateException("Configure qa.onnx.model in " + ModelConfig.FILE));
        Path tokenizerPath = ModelConfig.getPath("qa.onnx.tokenizer").orElseThrow(() ->
            new IllegalStateException("Configure qa.onnx.tokenizer in " + ModelConfig.FILE));

        try (HuggingFaceTokenizer tokenizer = OnnxSupport.openTokenizer(tokenizerPath);
             OrtSession session = OnnxSupport.openSession(modelPath)) {

            Encoding encoded = tokenizer.encode(input.question(), input.context());
            Map<String, OnnxTensor> tensors = OnnxSupport.buildTextInputs(session, encoded);
            try {
                var outNames = session.getOutputNames();
                try (var result = session.run(tensors, Set.copyOf(outNames))) {
                    float[] startLogits = ((float[][]) result.get("start_logits").orElseThrow().getValue())[0];
                    float[] endLogits = ((float[][]) result.get("end_logits").orElseThrow().getValue())[0];

                    int bestStart = 0, bestEnd = 0;
                    double bestScore = Double.NEGATIVE_INFINITY;
                    var offsets = encoded.getCharTokenSpans();
                    for (int s = 1; s < startLogits.length; s++) {
                        int maxE = Math.min(endLogits.length - 1, s + 40);
                        for (int e = s; e <= maxE; e++) {
                            double score = startLogits[s] + endLogits[e];
                            if (score > bestScore && e < offsets.length && offsets[s] != null && offsets[e] != null) {
                                bestScore = score;
                                bestStart = s;
                                bestEnd = e;
                            }
                        }
                    }
                    double nullScore = startLogits[0] + endLogits[0];
                    if (bestScore <= nullScore || bestStart == 0) {
                        return new TextExtract.Result("", -1, -1, bestScore, false);
                    }
                    int charStart = offsets[bestStart].getStart();
                    int charEnd = offsets[bestEnd].getEnd();
                    String ctx = input.context();
                    if (charStart < 0 || charEnd > ctx.length() || charStart >= charEnd) {
                        return new TextExtract.Result("", -1, -1, bestScore, false);
                    }
                    return new TextExtract.Result(ctx.substring(charStart, charEnd).strip(), charStart, charEnd, bestScore, true);
                }
            } finally {
                OnnxSupport.closeAll(tensors);
            }
        } catch (OrtException failure) {
            throw new IllegalStateException("ONNX QA inference failed: " + failure.getMessage(), failure);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
