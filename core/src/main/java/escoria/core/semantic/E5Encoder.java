package escoria.core.semantic;

import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.onnxruntime.NodeInfo;
import ai.onnxruntime.OnnxJavaType;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import ai.onnxruntime.TensorInfo;
import escoria.callable.semantic.DenseText;
import escoria.callable.semantic.E5Role;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

public final class E5Encoder implements AutoCloseable {
    private static final String OUTPUT = "last_hidden_state";
    private static final int TOKEN_LIMIT = 512;
    private static final int DIMENSIONS = 384;
    private static final Set<String> INPUTS = Set.of("input_ids", "attention_mask", "token_type_ids");

    private final Path model;
    private final Path tokenizerFile;
    private final int threads;
    private OrtEnvironment environment;
    private OrtSession session;
    private HuggingFaceTokenizer tokenizer;
    private boolean closed;

    public E5Encoder(Path model, Path tokenizerFile, int threads) {
        this.model = model;
        this.tokenizerFile = tokenizerFile;
        this.threads = threads;
    }

    public synchronized DenseText encode(String text, E5Role role) throws IOException {
        if (closed) throw new IOException("E5 encoder is closed");
        if (text.isBlank()) throw new IllegalArgumentException("Expected nonblank E5 input");
        try {
            initialize();
            var encoding = tokenizer.encode((role == E5Role.QUERY ? "query: " : "passage: ") + text);
            long[] ids = encoding.getIds();
            long[] mask = encoding.getAttentionMask();
            if (ids.length > TOKEN_LIMIT || encoding.exceedMaxLength() || encoding.getOverflowing().length > 0) {
                throw new IllegalArgumentException("E5 input exceeds 512 tokens, including prefix and special tokens");
            }
            if (ids.length == 0 || mask.length != ids.length) {
                throw new IOException("E5 tokenizer returned inconsistent IDs and attention mask");
            }
            try (var idTensor = tensor(ids); var maskTensor = tensor(mask)) {
                if (session.getInputNames().contains("token_type_ids")) {
                    long[] types = encoding.getTypeIds();
                    if (types.length != ids.length) throw new IOException("E5 tokenizer returned inconsistent type IDs");
                    try (var typeTensor = tensor(types)) {
                        return run(Map.of("input_ids", idTensor, "attention_mask", maskTensor,
                                "token_type_ids", typeTensor), mask, role);
                    }
                }
                return run(Map.of("input_ids", idTensor, "attention_mask", maskTensor), mask, role);
            }
        } catch (OrtException | LinkageError failure) {
            throw new IOException("E5 execution failed: " + failure.getMessage(), failure);
        }
    }

    private OnnxTensor tensor(long[] content) throws OrtException {
        return OnnxTensor.createTensor(environment, new long[][]{content});
    }

    private void initialize() throws OrtException, IOException {
        if (session != null) return;
        TokenizerRuntime.ensureOffline();
        var newTokenizer = HuggingFaceTokenizer.builder().optTokenizerPath(tokenizerFile)
                .optAddSpecialTokens(true).optTruncation(false).optPadding(false).build();
        OrtSession newSession = null;
        try (var options = new OrtSession.SessionOptions()) {
            environment = OrtEnvironment.getEnvironment();
            options.setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL);
            options.setIntraOpNumThreads(threads);
            options.setInterOpNumThreads(1);
            options.addConfigEntry("session.intra_op.allow_spinning", "0");
            options.addConfigEntry("session.inter_op.allow_spinning", "0");
            newSession = environment.createSession(model.toString(), options);
            checkGraph(newSession);
        } catch (OrtException | IOException | RuntimeException | Error failure) {
            if (newSession != null) {
                try {
                    newSession.close();
                } catch (OrtException closeFailure) {
                    failure.addSuppressed(closeFailure);
                }
            }
            newTokenizer.close();
            throw failure;
        }
        tokenizer = newTokenizer;
        session = newSession;
    }

    private static void checkGraph(OrtSession session) throws IOException, OrtException {
        var inputs = session.getInputInfo();
        if (!inputs.containsKey("input_ids") || !inputs.containsKey("attention_mask")
                || !INPUTS.containsAll(inputs.keySet())) {
            throw new IOException("Unexpected E5 graph inputs: " + inputs.keySet());
        }
        for (var input : inputs.values()) {
            if (!shapeMatches(input, OnnxJavaType.INT64, 2)) {
                throw new IOException("Expected a rank-two int64 E5 input: " + input.getName());
            }
        }
        var output = session.getOutputInfo().get(OUTPUT);
        if (!shapeMatches(output, OnnxJavaType.FLOAT, 3)
                || ((TensorInfo) output.getInfo()).getShape()[2] != DIMENSIONS) {
            throw new IOException("Expected float last_hidden_state with 384 components per token");
        }
    }

    private static boolean shapeMatches(NodeInfo node, OnnxJavaType type, int rank) {
        return node != null && node.getInfo() instanceof TensorInfo tensor
                && tensor.type == type && tensor.getShape().length == rank
                && (tensor.getShape()[0] < 0 || tensor.getShape()[0] == 1);
    }

    private DenseText run(Map<String, OnnxTensor> inputs, long[] mask, E5Role role) throws OrtException, IOException {
        try (var result = session.run(inputs, Set.of(OUTPUT))) {
            var value = result.get(OUTPUT).orElseThrow(() -> new IOException("E5 graph did not return " + OUTPUT));
            if (!(value.getValue() instanceof float[][][] states) || states.length != 1
                    || states[0].length != mask.length) {
                throw new IOException("E5 returned an inconsistent hidden-state tensor");
            }
            double[] sums = new double[DIMENSIONS];
            int attended = 0;
            for (int token = 0; token < mask.length; token++) {
                if (mask[token] == 0) continue;
                if (mask[token] != 1 || states[0][token].length != DIMENSIONS) {
                    throw new IOException("Invalid E5 attention mask or hidden-state dimension");
                }
                attended++;
                for (int axis = 0; axis < DIMENSIONS; axis++) sums[axis] += states[0][token][axis];
            }
            double squaredNorm = 0;
            for (int axis = 0; axis < DIMENSIONS; axis++) {
                sums[axis] /= attended;
                squaredNorm += sums[axis] * sums[axis];
            }
            if (!Double.isFinite(squaredNorm) || squaredNorm == 0) {
                throw new IOException("E5 returned a nonfinite or zero vector");
            }
            float[] vector = new float[DIMENSIONS];
            double norm = Math.sqrt(squaredNorm);
            for (int axis = 0; axis < DIMENSIONS; axis++) vector[axis] = (float) (sums[axis] / norm);
            return new DenseText(role, vector);
        }
    }

    public static double cosine(DenseText first, DenseText second) {
        float[] left = first.values();
        float[] right = second.values();
        double dot = 0;
        for (int axis = 0; axis < DIMENSIONS; axis++) dot += (double) left[axis] * right[axis];
        return Math.clamp(dot, -1.0, 1.0);
    }

    @Override
    public synchronized void close() throws IOException {
        closed = true;
        if (session == null) return;
        try {
            session.close();
        } catch (OrtException failure) {
            throw new IOException("Cannot close E5 session", failure);
        } finally {
            session = null;
            tokenizer.close();
            tokenizer = null;
        }
    }
}
