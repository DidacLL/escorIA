package escoria.operations.extraction;

import ai.onnxruntime.OrtException;
import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.families.Extract;
import escoria.operations.support.ModelConfig;
import escoria.operations.support.OnnxSupport;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Consumer;

/**
 * Extractive question answering using a compatible owner-configured ONNX QA model
 * ({@code qa.onnx.model} + {@code qa.onnx.tokenizer} in {@code escoria.properties}).
 *
 * <p>The loaded ONNX session and tokenizer are owned by this instance and released by {@link #close()}.
 * Long contexts are scanned in overlapping windows. Answer offsets refer to the original input.
 */
@Describe(title = "Extractive QA", advanced = true, value = "Finds the exact phrase in a text that answers a question using a local QA model.")
public class OnnxQaExtract extends Operation<Extract.Input, Extract.Result>
    implements Extract, AutoCloseable {

    private static final String SETTINGS = "qa.onnx";
    private final ReentrantReadWriteLock lifecycleLock = new ReentrantReadWriteLock();
    private volatile OnnxSupport.LoadedModel model;
    private boolean closed;
    private Set<String> outputs;
    private String startOutput;
    private String endOutput;
    private int windowChars;
    private int overlapChars;
    private int maxAnswerTokens;
    private int noAnswerTokenIndex;

    public OnnxQaExtract(Core core) {
        super(core);
    }

    public static boolean isConfigured() {
        try {
            return ModelConfig.load().hasFiles(SETTINGS + ".model", SETTINGS + ".tokenizer");
        } catch (UncheckedIOException unreadable) {
            return false;
        }
    }

    public static boolean isConfigured(java.nio.file.Path root) {
        try {
            return ModelConfig.loadFromRoot(root).hasFiles(SETTINGS + ".model", SETTINGS + ".tokenizer");
        } catch (UncheckedIOException unreadable) {
            return false;
        }
    }

    public static boolean isAdaptiveCandidate(Core core) {
        return OnnxSupport.isAdaptiveCandidate(core, SETTINGS, 1);
    }

    private void openModel() throws IOException, OrtException {
        var config = ModelConfig.loadFromRoot(core.getRoot());
        startOutput = config.get(SETTINGS + ".startOutput", "start_logits");
        endOutput = config.get(SETTINGS + ".endOutput", "end_logits");
        outputs = Set.of(startOutput, endOutput);
        windowChars = config.getInt(SETTINGS + ".windowChars", 1200);
        overlapChars = config.getInt(SETTINGS + ".overlapChars", 300);
        maxAnswerTokens = config.getInt(SETTINGS + ".maxAnswerTokens", 41);
        noAnswerTokenIndex = config.getInt(SETTINGS + ".noAnswerTokenIndex", 0);
        if (windowChars <= 0 || overlapChars < 0 || overlapChars >= windowChars
            || maxAnswerTokens <= 0 || noAnswerTokenIndex < 0) {
            throw new IllegalArgumentException("Invalid window, overlap, answer length or no-answer token setting in " + SETTINGS);
        }
        model = OnnxSupport.open(config, SETTINGS);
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
                throw new IllegalStateException("OnnxQaExtract has already been closed.");
            }
            Objects.requireNonNull(input, "input");
            String sourceText = input.sourceText() == null ? "" : input.sourceText();
            String query = buildQuery(input.target());
            if (sourceText.isBlank() || input.target() == null || query.isBlank()) {
                return new Result("", -1, -1, 0.0, false);
            }

            try {
                ensureModel();
                return search(sourceText, query);
            } catch (OrtException failure) {
                throw new IllegalStateException("ONNX QA inference failed: " + failure.getMessage(), failure);
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        } finally {
            readLock.unlock();
        }
    }

    private static String buildQuery(ExtractionTarget target) {
        if (target == null) {
            return "";
        }
        if (target.description() != null && !target.description().isBlank()) {
            return target.description().strip();
        }
        if (target.fieldName() != null && !target.fieldName().isBlank()) {
            return target.fieldName().strip();
        }
        if (target.patternHint() != null && !target.patternHint().isBlank()) {
            return target.patternHint().strip();
        }
        return "";
    }

    private Result search(String context, String question) throws OrtException {
        // Overlap gives a span that straddles a window boundary a chance to appear whole.
        Result best = new Result("", -1, -1, 0.0, false);
        for (int offset = 0; offset < context.length(); offset += windowChars - overlapChars) {
            int endOffset = offset + Math.min(windowChars, context.length() - offset);
            // Keep a surrogate pair intact when it straddles the window boundary.
            int windowStart = splitsCodePoint(context, offset) ? offset - 1 : offset;
            int windowEnd = splitsCodePoint(context, endOffset) ? endOffset + 1 : endOffset;
            String window = context.substring(windowStart, windowEnd);
            Result candidate = findInWindow(question, window, windowStart);
            if (candidate.found() && candidate.score() > best.score()) {
                best = candidate;
            }
            if (endOffset == context.length()) {
                break;
            }
        }
        return best;
    }

    private Result findInWindow(String question, String window, int baseOffset) throws OrtException {
        var encoded = model.tokenizer().encode(question, window);
        try (var result = OnnxSupport.run(model, encoded, outputs)) {
            float[] startLogits = tokenScores(result.get(startOutput).orElseThrow().getValue(), startOutput);
            float[] endLogits = tokenScores(result.get(endOutput).orElseThrow().getValue(), endOutput);

            var offsets = encoded.getCharTokenSpans();
            var sequences = encoded.getSequenceIds();
            int tokenCount = offsets.length;
            if (startLogits.length != tokenCount || endLogits.length != tokenCount || tokenCount == 0) {
                throw new IllegalArgumentException("Expected one QA start and end score per input token.");
            }

            // The configured token must be a special token outside the question and context.
            if (noAnswerTokenIndex >= tokenCount || encoded.getSpecialTokenMask()[noAnswerTokenIndex] == 0
                || sequences[noAnswerTokenIndex] == 0 || sequences[noAnswerTokenIndex] == 1) {
                throw new IllegalArgumentException(SETTINGS + ".noAnswerTokenIndex must refer to a special token.");
            }
            double noAnswer = (double) startLogits[noAnswerTokenIndex] + endLogits[noAnswerTokenIndex];
            int bestStart = -1;
            int bestEnd = -1;
            double bestMargin = 0.0;

            for (int start = 0; start < tokenCount; start++) {
                // In the tokenizer's input pair, the question is sequence 0 and the context is 1.
                if (sequences[start] != 1 || offsets[start] == null) {
                    continue;
                }
                int endLimit = start + Math.min(maxAnswerTokens, tokenCount - start);
                for (int end = start; end < endLimit && sequences[end] == 1; end++) {
                    if (offsets[end] == null || offsets[end].getEnd() <= offsets[start].getStart()) {
                        continue;
                    }
                    double margin = (double) startLogits[start] + endLogits[end] - noAnswer;
                    if (margin > bestMargin) {
                        bestMargin = margin;
                        bestStart = offsets[start].getStart();
                        bestEnd = offsets[end].getEnd();
                    }
                }
            }

            if (bestStart < 0) {
                return new Result("", -1, -1, 0.0, false);
            }
            // DJL reports Unicode code point offsets. Java substring indexes UTF-16 units.
            int charStart = window.offsetByCodePoints(0, bestStart);
            int charEnd = window.offsetByCodePoints(charStart, bestEnd - bestStart);
            String span = window.substring(charStart, charEnd);
            if (span.isBlank()) {
                return new Result("", -1, -1, 0.0, false);
            }
            return new Result(span, baseOffset + charStart, baseOffset + charEnd, bestMargin, true);
        }
    }

    private static float[] tokenScores(Object output, String name) {
        if (output instanceof float[][] scores && scores.length == 1) {
            return scores[0];
        }
        throw new IllegalArgumentException("Expected one batch of QA token scores in " + name);
    }

    private static boolean splitsCodePoint(String text, int offset) {
        return offset > 0 && offset < text.length()
            && Character.isSurrogatePair(text.charAt(offset - 1), text.charAt(offset));
    }
}
