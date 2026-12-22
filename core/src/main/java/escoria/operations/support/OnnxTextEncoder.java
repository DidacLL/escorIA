package escoria.operations.support;

import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtProvider;
import escoria.core.Core;
import escoria.protocol.SystemResources;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Configured text encoder shared by embedding computations. */
public final class OnnxTextEncoder implements AutoCloseable {
    private static final String SETTINGS = "embedding.onnx";
    private record CachedHash(long size, long lastModifiedMillis, String sha256) {}
    private static final ConcurrentHashMap<Path, CachedHash> FILE_HASH_CACHE = new ConcurrentHashMap<>();
    private final OnnxSupport.LoadedModel model;
    private final String queryPrefix;
    private final String passagePrefix;
    private final String vectorOutput;
    private final boolean meanPool;
    private final String modelId;

    public OnnxTextEncoder(ModelConfig config) throws IOException, OrtException {
        queryPrefix = config.prefix(SETTINGS + ".queryPrefix");
        passagePrefix = config.prefix(SETTINGS + ".passagePrefix");
        vectorOutput = config.get(SETTINGS + ".output", "last_hidden_state");
        meanPool = switch (config.get(SETTINGS + ".pooling", "mean")) {
            case "mean" -> true;
            case "pooled" -> false;
            default -> throw new IllegalArgumentException("Invalid embedding pooling.");
        };
        modelId = identity(config);
        model = OnnxSupport.open(config, SETTINGS);
    }

    /** Indicates whether the owner supplied both the embedding model and tokenizer files. */
    public static boolean isConfigured() {
        return isConfigured(ModelConfig.load());
    }

    private static boolean isConfigured(ModelConfig config) {
        return config.hasFiles(SETTINGS + ".model", SETTINGS + ".tokenizer");
    }

    /**
     * Checks whether the configured encoder is a candidate for an adaptive choice.
     * The model file size is a coarse pressure check; actual runtime memory use depends on the
     * model, provider and workload. Missing measurements leave that part of the choice open.
     */
    public static boolean isAdaptiveCandidate(Core core, int minimumCpuProcessors) {
        var config = ModelConfig.load();
        if (!isConfigured(config)) {
            return false;
        }
        try {
            var provider = OnnxSupport.configuredProvider(config);
            long modelBytes = Files.size(config.requirePath(SETTINGS + ".model"));
            return hasHeadroom(core.getSystemResources(), provider, modelBytes, minimumCpuProcessors)
                && OrtEnvironment.getAvailableProviders().contains(provider);
        } catch (IOException | IllegalArgumentException | LinkageError unavailable) {
            return false;
        }
    }

    static boolean hasHeadroom(SystemResources resources, OrtProvider provider,
                               long modelBytes, int minimumCpuProcessors) {
        var available = resources.available();
        if (available.freeMemoryBytes() != null && available.freeMemoryBytes() < modelBytes) {
            return false;
        }
        if (provider == OrtProvider.CPU) {
            return resources.installed().logicalProcessors() >= minimumCpuProcessors
                && (available.cpuLoad() == null || available.cpuLoad() < 1.0);
        }
        // A single NVIDIA reading can inform CUDA. A list of devices is not a mapping from
        // driver IDs to the device chosen by ONNX Runtime, and DirectML uses a separate mapping.
        if (provider == OrtProvider.CUDA && resources.gpus().size() == 1) {
            var freeVram = resources.gpus().getFirst().freeMemoryBytes();
            return freeVram == null || freeVram >= modelBytes;
        }
        return true;
    }

    public String modelId() { return modelId; }

    public float[] encode(String text, boolean query) throws OrtException {
        return embed((query ? queryPrefix : passagePrefix) + text);
    }

    @Override public void close() { model.close(); }

    // Identity covers self-contained ONNX and tokenizer files and encoding settings.
    // External ONNX tensor files are not included; use self-contained exports.
    private String identity(ModelConfig config) throws IOException {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            for (String value : new String[] {"onnx-text-v1", fileHash(config.requirePath(SETTINGS + ".model")),
                    fileHash(config.requirePath(SETTINGS + ".tokenizer")), queryPrefix, passagePrefix,
                    vectorOutput, Boolean.toString(meanPool),
                    Integer.toString(config.getInt(SETTINGS + ".maxTokens", 512))}) {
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
        long mtime = attrs.lastModifiedTime().toMillis();
        CachedHash cached = FILE_HASH_CACHE.get(normalized);
        if (cached != null && cached.size() == size && cached.lastModifiedMillis() == mtime) {
            return cached.sha256();
        }
        var digest = MessageDigest.getInstance("SHA-256");
        try (var in = Files.newInputStream(normalized)) {
            byte[] buffer = new byte[65536];
            int n;
            while ((n = in.read(buffer)) != -1) digest.update(buffer, 0, n);
        }
        String sha256 = HexFormat.of().formatHex(digest.digest());
        FILE_HASH_CACHE.put(normalized, new CachedHash(size, mtime, sha256));
        return sha256;
    }

    private float[] embed(String text) throws OrtException {
        var encoded = model.tokenizer().encode(text);
        try (var result = OnnxSupport.run(model, encoded, Set.of(vectorOutput))) {
            var value = result.get(0).getValue();
            if (meanPool && value instanceof float[][][] states && states.length == 1 && states[0].length > 0) {
                return meanPoolAndNormalize(states[0], encoded.getAttentionMask());
            }
            if (!meanPool && value instanceof float[][] pooled && pooled.length == 1) {
                return normalize(pooled[0]);
            }
            throw new IllegalArgumentException("ONNX embedding output " + vectorOutput
                + " does not match the configured pooling method.");
        }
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
