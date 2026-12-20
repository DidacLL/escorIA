package escoria.operations;

import ai.onnxruntime.OrtException;
import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextExtract;
import escoria.toolkit.ModelConfig;
import escoria.toolkit.OnnxAnswers;
import escoria.toolkit.OnnxSupport;

import java.io.IOException;
import java.io.UncheckedIOException;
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
    private static final int OVERLAP_CHARS = 300;
    private static final int MAX_ANSWER_TOKENS = 41;

    private OnnxSupport.LoadedModel model;

    public OnnxQaExtract(Core core) {
        super(core);
    }

    public static boolean isConfigured() {
        return ModelConfig.hasFiles("qa.onnx.model", "qa.onnx.tokenizer");
    }

    private OnnxSupport.LoadedModel ensureModel() throws IOException, OrtException {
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
    public synchronized TextExtract.Result execute(TextExtract.Input input, Consumer<TextExtract.Result> output) {
        String context = input.context() == null ? "" : input.context();
        if (context.isBlank()) {
            return new TextExtract.Result("", -1, -1, 0.0, false);
        }

        try {
            return OnnxAnswers.find(
                ensureModel(), context, input.question(), WINDOW_CHARS, OVERLAP_CHARS, MAX_ANSWER_TOKENS
            );
        } catch (OrtException failure) {
            throw new IllegalStateException("ONNX QA inference failed: " + failure.getMessage(), failure);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
