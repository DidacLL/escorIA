package escoria.operations.support;

import ai.onnxruntime.OrtException;
import escoria.core.Core;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Configured text encoder shared by embedding computations. */
public final class OnnxTextEncoder implements AutoCloseable {
    private static final String SETTINGS = "embedding.onnx";
    private record CachedHash(long size, FileTime lastModified, Object fileKey, String sha256) {}
    private static final ConcurrentHashMap<Path, CachedHash> FILE_HASH_CACHE = new ConcurrentHashMap<>();
    private final OnnxSupport.LoadedModel model;
    private final String queryPrefix;
    private final String passagePrefix;
    private final String vectorOutput;
    private final Pooling pooling;

    enum Pooling { MEAN, CLS, POOLED }
    private final String modelId;

    public OnnxTextEncoder(ModelConfig config) throws IOException, OrtException {
        queryPrefix = config.prefix(SETTINGS + ".queryPrefix");
        passagePrefix = config.prefix(SETTINGS + ".passagePrefix");
        vectorOutput = config.get(SETTINGS + ".output", "last_hidden_state");
        pooling = parsePooling(config.get(SETTINGS + ".pooling", "mean"));
        modelId = identity(config, queryPrefix, passagePrefix, vectorOutput, pooling);
        model = OnnxSupport.open(config, SETTINGS);
    }

    /** Indicates whether the owner supplied both the embedding model and tokenizer files. */
    public static boolean isConfigured() {
        try {
            return ModelConfig.load().hasFiles(SETTINGS + ".model", SETTINGS + ".tokenizer");
        } catch (UncheckedIOException unreadable) {
            return false;
        }
    }

    /** Indicates whether an explicit application root supplies both encoder files. */
    public static boolean isConfigured(Path root) {
        try {
            return ModelConfig.loadFromRoot(root).hasFiles(SETTINGS + ".model", SETTINGS + ".tokenizer");
        } catch (UncheckedIOException unreadable) {
            return false;
        }
    }

    /**
     * Checks whether the configured encoder is a candidate for an adaptive choice.
     * The model file size is a coarse pressure check; actual runtime memory use depends on the
     * model, provider and workload. Missing measurements leave that part of the choice open.
     */
    public static boolean isAdaptiveCandidate(Core core, int minimumCpuProcessors) {
        return OnnxSupport.isAdaptiveCandidate(core, SETTINGS, minimumCpuProcessors);
    }

    public String modelId() { return modelId; }

    public float[] encode(String text, boolean query) throws OrtException {
        return embed((query ? queryPrefix : passagePrefix) + text);
    }

    @Override public void close() { model.close(); }

    // Identity covers the ONNX graph, any sibling external tensor data, tokenizer, and encoding settings.
    // ONNX exports may keep weights in either common sibling naming convention.
    static String identity(ModelConfig config, String queryPrefix, String passagePrefix,
                           String vectorOutput, Pooling pooling) throws IOException {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            Path modelPath = config.requirePath(SETTINGS + ".model");
            var values = new java.util.ArrayList<String>();
            // Preserve IDs for the established self-contained export format. External weights
            // extend the identity only when present, correcting the previously incomplete case.
            values.add("onnx-text-v1");
            values.add(fileHash(modelPath));
            var externalWeights = new java.util.ArrayList<Path>(2);
            for (String suffix : new String[] {"_data", ".data"}) {
                Path external = modelPath.resolveSibling(modelPath.getFileName() + suffix);
                if (Files.isRegularFile(external)) {
                    externalWeights.add(external);
                }
            }
            if (!externalWeights.isEmpty()) {
                values.add("external-weights-v1");
                for (Path external : externalWeights) {
                    values.add(external.getFileName().toString());
                    values.add(fileHash(external));
                }
            }
            values.add(fileHash(config.requirePath(SETTINGS + ".tokenizer")));
            values.add(queryPrefix);
            values.add(passagePrefix);
            values.add(vectorOutput);
            values.add(poolingIdentity(pooling));
            values.add(Integer.toString(config.getInt(SETTINGS + ".maxTokens", 512)));
            for (String value : values) {
                byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
                digest.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.length).array());
                digest.update(bytes);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    // Cache SHA-256 by (path, size, mtime) so re-opening the same encoder avoids streaming
    // 100+ MB ONNX model files repeatedly while still invalidating if a file is replaced.
    private static String fileHash(Path path) throws IOException, NoSuchAlgorithmException {
        Path normalized = path.toAbsolutePath().normalize();
        BasicFileAttributes attrs = Files.readAttributes(normalized, BasicFileAttributes.class);
        long size = attrs.size();
        FileTime mtime = attrs.lastModifiedTime();
        CachedHash cached = FILE_HASH_CACHE.get(normalized);
        if (cached != null && cached.size() == size && cached.lastModified().equals(mtime)
                && java.util.Objects.equals(cached.fileKey(), attrs.fileKey())) {
            return cached.sha256();
        }
        var digest = MessageDigest.getInstance("SHA-256");
        try (var in = Files.newInputStream(normalized)) {
            byte[] buffer = new byte[65536];
            int n;
            while ((n = in.read(buffer)) != -1) digest.update(buffer, 0, n);
        }
        String sha256 = HexFormat.of().formatHex(digest.digest());
        FILE_HASH_CACHE.put(normalized, new CachedHash(size, mtime, attrs.fileKey(), sha256));
        return sha256;
    }

    private float[] embed(String text) throws OrtException {
        var encoded = model.tokenizer().encode(text);
        try (var result = OnnxSupport.run(model, encoded, Set.of(vectorOutput))) {
            var value = result.get(0).getValue();
            return pooledVector(value, encoded.getAttentionMask(), pooling, vectorOutput);
        }
    }

    static Pooling parsePooling(String value) {
        try {
            return Pooling.valueOf(value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException("Invalid embedding pooling: " + value, invalid);
        }
    }

    static String poolingIdentity(Pooling pooling) {
        // Preserve the model identities already recorded for mean and pooled exports.
        return switch (pooling) {
            case MEAN -> "true";
            case POOLED -> "false";
            case CLS -> "cls";
        };
    }

    static float[] pooledVector(Object value, long[] attentionMask, Pooling pooling, String outputName) {
        if (value instanceof float[][][] states && states.length == 1 && states[0].length > 0) {
            if (pooling == Pooling.MEAN) {
                return meanPoolAndNormalize(states[0], attentionMask);
            }
            if (pooling == Pooling.CLS && attentionMask.length > 0 && attentionMask[0] != 0) {
                return normalize(states[0][0]);
            }
        }
        if (pooling == Pooling.POOLED && value instanceof float[][] pooled && pooled.length == 1) {
            return normalize(pooled[0]);
        }
        throw new IllegalArgumentException("ONNX embedding output " + outputName
            + " does not match the configured pooling method.");
    }

    private static float[] meanPoolAndNormalize(float[][] tokens, long[] mask) {
        // Padding carries no passage content, so only average attended token states.
        int dim = tokens[0].length;
        double[] sum = new double[dim];
        double count = 0.0;
        for (int t = 0; t < tokens.length && t < mask.length; t++) {
            if (mask[t] == 0) {
                continue;
            }
            count += 1.0;
            for (int d = 0; d < dim; d++) {
                sum[d] += tokens[t][d];
            }
        }
        float[] vec = new float[dim];
        if (count > 0.0) {
            for (int d = 0; d < dim; d++) {
                vec[d] = (float) (sum[d] / count);
            }
        }
        return normalize(vec);
    }

    private static float[] normalize(float[] vec) {
        if (vec.length == 0) throw new IllegalArgumentException("Empty embedding.");
        double norm = 0.0;
        for (float v : vec) {
            if (!Float.isFinite(v)) throw new IllegalArgumentException("Nonfinite embedding.");
            norm += (double) v * v;
        }
        norm = Math.sqrt(norm);
        if (norm == 0.0) throw new IllegalArgumentException("Zero embedding.");
        if (norm > 0.0) {
            for (int i = 0; i < vec.length; i++) {
                vec[i] = (float) (vec[i] / norm);
            }
        }
        return vec;
    }

}
