package escoria.operations;

import ai.djl.huggingface.tokenizers.Encoding;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtException;
import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextExtract;
import escoria.toolkit.ModelConfig;
import escoria.toolkit.OnnxSupport;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Extractive question answering using a compatible owner-configured ONNX QA model
 * ({@code qa.onnx.model} + {@code qa.onnx.tokenizer} in {@link ModelConfig}).
 *
 * <p>The loaded ONNX session and tokenizer are owned by this instance and released by {@link #close()}.
 * Long contexts are scanned in overlapping character windows so answers beyond a single 512-token
 * sequence are recovered with exact original character offsets.
 */
public class OnnxQaExtract extends Operation<TextExtract.Input, TextExtract.Result>
    implements TextExtract, AutoCloseable {

    private static final int WINDOW_CHARS = 1200;
    private static final int STRIDE_CHARS = 900;

    private OnnxSupport.LoadedModel model;

    public OnnxQaExtract(Core core) {
        super(core);
    }

    public static boolean isConfigured() {
        return ModelConfig.hasFiles("qa.onnx.model", "qa.onnx.tokenizer");
    }

    private synchronized OnnxSupport.LoadedModel ensureModel() throws IOException, OrtException {
        if (model == null) {
            model = OnnxSupport.openConfigured("qa.onnx.model", "qa.onnx.tokenizer", 512);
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
    public TextExtract.Result execute(TextExtract.Input input, Consumer<TextExtract.Result> output) {
        String context = input.context() == null ? "" : input.context();
        if (context.isBlank()) {
            return new TextExtract.Result("", -1, -1, 0.0, false);
        }

        try {
            var loaded = ensureModel();
            TextExtract.Result best = new TextExtract.Result("", -1, -1, Double.NEGATIVE_INFINITY, false);

            for (int offset = 0; offset < context.length(); offset += STRIDE_CHARS) {
                int endOffset = Math.min(context.length(), offset + WINDOW_CHARS);
                String window = context.substring(offset, endOffset);
                TextExtract.Result candidate = runWindow(loaded, input.question(), window, offset);
                if (candidate.found() && (!best.found() || candidate.score() > best.score())) {
                    best = candidate;
                }
                if (endOffset == context.length()) {
                    break;
                }
            }
            return best.found() ? best : new TextExtract.Result("", -1, -1, 0.0, false);
        } catch (OrtException failure) {
            throw new IllegalStateException("ONNX QA inference failed: " + failure.getMessage(), failure);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static TextExtract.Result runWindow(
        OnnxSupport.LoadedModel loaded, String question, String window, int baseOffset
    ) throws OrtException {
        Encoding encoded = loaded.tokenizer().encode(question, window);
        Map<String, OnnxTensor> tensors = OnnxSupport.buildTextInputs(loaded.session(), encoded);
        try {
            var outNames = loaded.session().getOutputNames();
            try (var result = loaded.session().run(tensors, Set.copyOf(outNames))) {
                float[] startLogits = ((float[][]) result.get("start_logits").orElseThrow().getValue())[0];
                float[] endLogits = ((float[][]) result.get("end_logits").orElseThrow().getValue())[0];

                int bestStart = 0, bestEnd = 0;
                double bestScore = Double.NEGATIVE_INFINITY;
                var offsets = encoded.getCharTokenSpans();
                long[] typeIds = encoded.getTypeIds();
                // Restrict candidate spans to context tokens (after the first separator token).
                int contextStartIdx = findContextStart(offsets, typeIds, encoded.getAttentionMask());

                for (int s = contextStartIdx; s < startLogits.length; s++) {
                    if (s >= offsets.length || offsets[s] == null || offsets[s].getStart() == offsets[s].getEnd()) {
                        continue;
                    }
                    int maxE = Math.min(endLogits.length - 1, s + 40);
                    for (int e = s; e <= maxE; e++) {
                        if (e >= offsets.length || offsets[e] == null || offsets[e].getStart() == offsets[e].getEnd()) {
                            continue;
                        }
                        double score = startLogits[s] + endLogits[e];
                        if (score > bestScore) {
                            bestScore = score;
                            bestStart = s;
                            bestEnd = e;
                        }
                    }
                }

                double nullScore = startLogits[0] + endLogits[0];
                if (bestScore <= nullScore || bestStart < contextStartIdx) {
                    return new TextExtract.Result("", -1, -1, bestScore, false);
                }
                int charStart = offsets[bestStart].getStart();
                int charEnd = offsets[bestEnd].getEnd();
                if (charStart < 0 || charEnd > window.length() || charStart >= charEnd) {
                    return new TextExtract.Result("", -1, -1, bestScore, false);
                }
                String span = window.substring(charStart, charEnd);
                return new TextExtract.Result(span, baseOffset + charStart, baseOffset + charEnd, bestScore, !span.isBlank());
            }
        } finally {
            OnnxSupport.closeAll(tensors);
        }
    }

    private static int findContextStart(
        ai.djl.huggingface.tokenizers.jni.CharSpan[] offsets, long[] typeIds, long[] mask
    ) {
        for (int i = 1; i < typeIds.length; i++) {
            if (typeIds[i] == 1) {
                return i;
            }
        }
        // RoBERTa/XLM-R models have all typeIds=0; locate the first zero-width separator after token 1.
        boolean seenQuestionToken = false;
        for (int i = 1; i < offsets.length && i < mask.length; i++) {
            boolean isSpecial = offsets[i] == null || offsets[i].getStart() == offsets[i].getEnd();
            if (!isSpecial) {
                seenQuestionToken = true;
            } else if (seenQuestionToken) {
                while (i < offsets.length && (offsets[i] == null || offsets[i].getStart() == offsets[i].getEnd())) {
                    i++;
                }
                return i;
            }
        }
        return 1;
    }
}
