package escoria.core.semantic;

import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.onnxruntime.OnnxJavaType;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import ai.onnxruntime.TensorInfo;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import escoria.callable.semantic.EvidenceClaim;
import escoria.callable.semantic.EvidenceVerdict;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.BreakIterator;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static escoria.callable.semantic.EvidenceVerdict.CONTRADICTED;
import static escoria.callable.semantic.EvidenceVerdict.SUPPORTED;
import static escoria.callable.semantic.EvidenceVerdict.UNDETERMINED;

/** Paired inference over a premise and hypothesis using the local quantized multilingual mDeBERTa NLI export. */
public final class DebertaEntailment implements AutoCloseable {
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();
    private static final Set<String> INPUTS = Set.of("input_ids", "attention_mask");
    private static final String LOGITS = "logits";
    private static final int CLASS_COUNT = 3;

    private final Path directory;
    private final int threads;
    private final double minimumClassScore;
    private Model model;
    private boolean closed;

    public DebertaEntailment(Path directory, int threads, double minimumClassScore) {
        this.directory = directory;
        this.threads = threads;
        this.minimumClassScore = minimumClassScore;
    }

    public synchronized EvidenceVerdict judge(EvidenceClaim input) throws IOException {
        if (input.claim().isBlank()) throw new IllegalArgumentException("Expected a nonblank declarative claim");
        if (closed) throw new IllegalStateException("Evidence judgment is closed");
        if (input.evidence().isBlank()) return UNDETERMINED;
        if (directory == null) throw new IllegalStateException("No local mDeBERTa evidence model configured");
        try {
            if (model == null) model = openModel();
            EvidenceVerdict whole = predict(input.evidence(), input.claim());
            if (whole == UNDETERMINED || hasConflictingSentences(input)) return UNDETERMINED;
            return whole;
        } catch (OrtException | LinkageError failure) {
            throw new IOException("mDeBERTa evidence inference failed: " + failure.getMessage(), failure);
        }
    }

    // Opposite decisive passages veto a whole-premise result. Individual sentences never establish one.
    private boolean hasConflictingSentences(EvidenceClaim input) throws IOException, OrtException {
        var sentences = BreakIterator.getSentenceInstance(Locale.ROOT);
        sentences.setText(input.evidence());
        int start = sentences.first();
        int end = sentences.next();
        if (end == BreakIterator.DONE || end == input.evidence().length()) return false;
        EvidenceVerdict seen = UNDETERMINED;
        while (end != BreakIterator.DONE) {
            String sentence = input.evidence().substring(start, end).strip();
            if (!sentence.isEmpty()) {
                EvidenceVerdict verdict = predict(sentence, input.claim());
                if (verdict != UNDETERMINED) {
                    if (seen != UNDETERMINED && seen != verdict) return true;
                    seen = verdict;
                }
            }
            start = end;
            end = sentences.next();
        }
        return false;
    }

    private EvidenceVerdict predict(String premise, String hypothesis) throws IOException, OrtException {
        var encoding = model.tokenizer().encode(premise, hypothesis, true, false);
        long[] ids = encoding.getIds();
        long[] mask = encoding.getAttentionMask();
        if (ids.length > model.positionLimit()) {
            throw new IllegalArgumentException("Evidence and claim need " + ids.length
                    + " tokens. This model supports " + model.positionLimit() + " positions.");
        }
        if (ids.length == 0 || ids.length != mask.length) throw new IOException("Invalid mDeBERTa tokenizer output");
        try (var input = OnnxTensor.createTensor(model.environment(), new long[][]{ids});
             var attention = OnnxTensor.createTensor(model.environment(), new long[][]{mask});
             var result = model.session().run(Map.of("input_ids", input, "attention_mask", attention))) {
            Object value = result.get(LOGITS).orElseThrow(() -> new IOException("No mDeBERTa logits")).getValue();
            if (!(value instanceof float[][] output) || output.length != 1 || output[0].length != CLASS_COUNT) {
                throw new IOException("Expected one mDeBERTa row of three logits");
            }
            return verdict(output[0]);
        }
    }

    private EvidenceVerdict verdict(float[] logits) throws IOException {
        int winner = 0;
        boolean tied = false;
        for (int i = 0; i < logits.length; i++) {
            if (!Float.isFinite(logits[i])) throw new IOException("mDeBERTa returned nonfinite logits");
            if (logits[i] > logits[winner]) {
                winner = i;
                tied = false;
            } else if (i != winner && logits[i] == logits[winner]) {
                tied = true;
            }
        }
        if (tied) return UNDETERMINED;
        if (minimumClassScore == 0) return model.labels()[winner];
        double mass = 0;
        for (float value : logits) mass += Math.exp((double) value - logits[winner]);
        if (1 / mass < minimumClassScore) return UNDETERMINED;
        return model.labels()[winner];
    }

    private Model openModel() throws IOException, OrtException {
        var configuration = readConfiguration(directory.resolve("config.json"));
        var tokenizer = HuggingFaceTokenizer.builder().optTokenizerPath(directory.resolve("tokenizer.json"))
                .optTruncation(false).optPadding(false).optMaxLength(configuration.positionLimit()).build();
        try (var options = new OrtSession.SessionOptions()) {
            if (threads > 0) options.setIntraOpNumThreads(threads);
            options.addConfigEntry("session.intra_op.allow_spinning", "0");
            var environment = OrtEnvironment.getEnvironment();
            var session = environment.createSession(directory.resolve("model_quantized.onnx").toString(), options);
            try {
                checkGraph(session);
                return new Model(tokenizer, environment, session, configuration.labels(), configuration.positionLimit());
            } catch (IOException | OrtException | RuntimeException | Error failure) {
                try {
                    session.close();
                } catch (OrtException closeFailure) {
                    failure.addSuppressed(closeFailure);
                }
                throw failure;
            }
        } catch (IOException | OrtException | RuntimeException | Error failure) {
            tokenizer.close();
            throw failure;
        }
    }

    private static Configuration readConfiguration(Path configuration) throws IOException {
        try (var stream = Files.newInputStream(configuration)) {
            var config = JSON.readTree(stream);
            if (config == null) throw new IOException("Empty model configuration: " + configuration);
            var positionLimit = config.path("max_position_embeddings");
            if (!positionLimit.isIntegralNumber() || !positionLimit.canConvertToInt()
                    || positionLimit.intValue() <= 0) {
                throw new IOException("Missing or invalid model position capacity in " + configuration);
            }
            var idToLabel = config.path("id2label");
            if (!idToLabel.isObject() || idToLabel.size() != CLASS_COUNT) {
                throw new IOException("Expected id2label with three classes in " + configuration);
            }
            var labels = new EvidenceVerdict[CLASS_COUNT];
            var used = EnumSet.noneOf(EvidenceVerdict.class);
            for (int i = 0; i < labels.length; i++) {
                labels[i] = switch (idToLabel.path(Integer.toString(i)).asText().toLowerCase(Locale.ROOT)) {
                    case "entailment" -> SUPPORTED;
                    case "contradiction" -> CONTRADICTED;
                    case "neutral" -> UNDETERMINED;
                    default -> throw new IOException("Unexpected class for id2label index " + i + " in "
                            + configuration);
                };
                if (!used.add(labels[i])) {
                    throw new IOException("Duplicate class in " + configuration);
                }
            }
            return new Configuration(labels, positionLimit.intValue());
        }
    }

    private static void checkGraph(OrtSession session) throws IOException, OrtException {
        if (!session.getInputNames().equals(INPUTS) || !session.getOutputNames().equals(Set.of(LOGITS))) {
            throw new IOException("Unexpected mDeBERTa ONNX inputs or outputs");
        }
        for (var node : session.getInputInfo().values()) {
            if (!(node.getInfo() instanceof TensorInfo info) || info.type != OnnxJavaType.INT64
                    || info.getShape().length != 2) {
                throw new IOException("Expected a rank-two int64 mDeBERTa input tensor");
            }
        }
        if (!(session.getOutputInfo().get(LOGITS).getInfo() instanceof TensorInfo info)
                || info.type != OnnxJavaType.FLOAT || info.getShape().length != 2
                || info.getShape()[1] != CLASS_COUNT) {
            throw new IOException("Expected mDeBERTa float logits with three classes");
        }
    }

    @Override
    public synchronized void close() throws IOException {
        if (closed) return;
        closed = true;
        if (model != null) {
            try (var tokenizer = model.tokenizer(); var session = model.session()) {
                model = null;
            } catch (OrtException failure) {
                throw new IOException("Cannot close mDeBERTa evidence session", failure);
            }
        }
    }

    private record Configuration(EvidenceVerdict[] labels, int positionLimit) {}

    private record Model(HuggingFaceTokenizer tokenizer, OrtEnvironment environment, OrtSession session,
                         EvidenceVerdict[] labels, int positionLimit) {}
}
