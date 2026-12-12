package escoria.core.semantic;

import ai.djl.huggingface.tokenizers.Encoding;
import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.onnxruntime.NodeInfo;
import ai.onnxruntime.OnnxJavaType;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtProvider;
import ai.onnxruntime.OrtSession;
import ai.onnxruntime.TensorInfo;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** DJL tokenization and ONNX tensor operations shared by compatible text computations. */
public final class OnnxText {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> TEXT_INPUTS = Set.of("input_ids", "attention_mask", "token_type_ids");

    private OnnxText() {}

    public static HuggingFaceTokenizer openTokenizer(Path tokenizer, Path nativeLibrary) throws IOException {
        return openTokenizer(HuggingFaceTokenizer.builder().optTokenizerPath(tokenizer).optTruncation(false)
                .optPadding(false), nativeLibrary);
    }

    static synchronized HuggingFaceTokenizer openTokenizer(HuggingFaceTokenizer.Builder builder, Path nativeLibrary)
            throws IOException {
        String loaded = System.getProperty("RUST_LIBRARY_PATH");
        if (loaded != null && !Path.of(loaded).toAbsolutePath().normalize().equals(nativeLibrary)) {
            throw new IllegalArgumentException("The selected DJL native library differs from RUST_LIBRARY_PATH: " + loaded);
        }
        System.setProperty("RUST_LIBRARY_PATH", nativeLibrary.toString());
        try {
            return builder.build();
        } catch (LinkageError failure) {
            throw new IOException("Cannot load DJL tokenizer from " + nativeLibrary, failure);
        }
    }

    public static OrtSession.SessionOptions options(int threads, String provider) throws OrtException {
        var selected = OrtProvider.valueOf(provider);
        if (!OrtEnvironment.getAvailableProviders().contains(selected)) {
            throw new IllegalArgumentException("The selected ONNX Runtime does not provide " + provider);
        }
        var options = new OrtSession.SessionOptions();
        try {
            options.setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL);
            options.setIntraOpNumThreads(threads);
            options.setInterOpNumThreads(1);
            options.addConfigEntry("session.intra_op.allow_spinning", "0");
            options.addConfigEntry("session.inter_op.allow_spinning", "0");
            switch (selected) {
                case CPU -> { }
                case CUDA -> options.addCUDA();
                case DIRECT_ML -> {
                    options.setMemoryPatternOptimization(false);
                    options.addDirectML(0);
                }
                default -> throw new IllegalArgumentException("Unsupported execution provider: " + provider);
            }
            return options;
        } catch (OrtException | RuntimeException | Error failure) {
            options.close();
            throw failure;
        }
    }

    public static Map<String, NodeInfo> textInputs(OrtSession session) throws OrtException {
        var input = session.getInputInfo();
        if (!input.containsKey("input_ids") || !input.containsKey("attention_mask")
                || !TEXT_INPUTS.containsAll(input.keySet())) {
            throw new IllegalArgumentException("Incompatible text graph inputs: " + input.keySet());
        }
        input.values().forEach(OnnxText::tokenInfo);
        return input;
    }

    public static TensorInfo tokenInfo(NodeInfo node) {
        if (!(node.getInfo() instanceof TensorInfo tensor)
                || (tensor.type != OnnxJavaType.INT64 && tensor.type != OnnxJavaType.INT32)
                || tensor.getShape().length != 2 || tensor.getShape()[0] > 1 || tensor.getShape()[0] == 0) {
            throw new IllegalArgumentException("Expected a batch-one integer sequence tensor: " + node);
        }
        return tensor;
    }

    public static void putTokens(Map<String, OnnxTensor> tensors, Map<String, NodeInfo> inputs, Encoding encoding)
            throws OrtException {
        for (var input : inputs.entrySet()) {
            long[] values = switch (input.getKey()) {
                case "input_ids" -> encoding.getIds();
                case "attention_mask" -> encoding.getAttentionMask();
                case "token_type_ids" -> encoding.getTypeIds();
                default -> throw new IllegalArgumentException("Unexpected token input " + input.getKey());
            };
            putSequence(tensors, input.getValue(), values);
        }
    }

    static void putSequence(Map<String, OnnxTensor> tensors, NodeInfo input, long[] values) throws OrtException {
        TensorInfo tensor = tokenInfo(input);
        long sequenceSize = tensor.getShape()[1];
        if (sequenceSize >= 0 && sequenceSize != values.length) {
            throw new IllegalArgumentException(input.getName() + " requires " + sequenceSize
                    + " tokens, received " + values.length);
        }
        long[] shape = {1, values.length};
        var env = OrtEnvironment.getEnvironment();
        OnnxTensor value;
        if (tensor.type == OnnxJavaType.INT64) {
            value = OnnxTensor.createTensor(env, LongBuffer.wrap(values), shape);
        } else {
            int[] integers = new int[values.length];
            for (int i = 0; i < values.length; i++) integers[i] = Math.toIntExact(values[i]);
            value = OnnxTensor.createTensor(env, IntBuffer.wrap(integers), shape);
        }
        tensors.put(input.getName(), value);
    }

    static void validateOutput(OrtSession session, String name, int rank) throws OrtException {
        NodeInfo node = session.getOutputInfo().get(name);
        if (node == null || !(node.getInfo() instanceof TensorInfo tensor)
                || !floating(tensor) || tensor.getShape().length != rank || tensor.getShape()[0] > 1) {
            throw new IllegalArgumentException("Incompatible ONNX output " + name + ": " + node);
        }
    }

    private static boolean floating(TensorInfo info) {
        return switch (info.type) {
            case FLOAT, FLOAT16, BFLOAT16 -> true;
            default -> false;
        };
    }

    public static OnnxTensor output(OrtSession.Result result, String name, int rank) {
        if (!(result.get(name).orElseThrow(() -> new IllegalArgumentException("No ONNX output " + name))
                instanceof OnnxTensor value) || !floating(value.getInfo())
                || value.getInfo().getShape().length != rank || value.getInfo().getShape()[0] != 1) {
            throw new IllegalArgumentException("Expected floating batch-one output " + name);
        }
        return value;
    }

    public static void closeTensors(Map<String, OnnxTensor> tensors) {
        tensors.values().forEach(OnnxTensor::close);
    }

    public static void checkLength(Encoding encoding, int maxTokens) {
        int count = encoding.getIds().length;
        if (count == 0 || count > maxTokens) {
            throw new IllegalArgumentException("Token count " + count + " is outside [1, " + maxTokens + "]");
        }
    }

    static ObjectNode settings(JsonNode saved, List<String> problems) {
        var effective = JSON.createObjectNode().put("enabled", false).put("threads", 2).put("provider", "CPU");
        if (!saved.isObject()) {
            problems.add("Expected an object");
            return effective;
        }
        var enabled = saved.path("enabled");
        if (!enabled.isMissingNode() && !enabled.isBoolean()) problems.add("enabled must be a boolean");
        if (enabled.isBoolean()) effective.put("enabled", enabled.booleanValue());
        for (String key : List.of("graph", "tokenizer", "tokenizerLibrary", "modelConfig")) {
            path(saved, effective, key, problems);
        }
        positiveInteger(saved, effective, "threads", problems);
        positiveInteger(saved, effective, "maxTokens", problems);
        var provider = saved.path("provider");
        if (!provider.isMissingNode()) {
            if (provider.isTextual() && List.of("CPU", "CUDA", "DIRECT_ML").contains(provider.textValue())) {
                effective.put("provider", provider.textValue());
            } else {
                problems.add("provider must be CPU, CUDA or DIRECT_ML");
            }
        }
        return effective;
    }

    private static void positiveInteger(JsonNode saved, ObjectNode effective, String key, List<String> problems) {
        var value = saved.path(key);
        if (value.isMissingNode()) return;
        if (!value.canConvertToExactIntegral() || !value.canConvertToInt() || value.intValue() <= 0) {
            problems.add(key + " must be a positive integer");
        } else {
            effective.put(key, value.intValue());
        }
    }

    private static void path(JsonNode saved, ObjectNode effective, String key, List<String> problems) {
        var value = saved.path(key);
        if (value.isMissingNode()) return;
        if (value.isTextual()) {
            try {
                Path selected = Path.of(value.textValue());
                if (selected.isAbsolute()) {
                    effective.put(key, selected.normalize().toString());
                    return;
                }
            } catch (IllegalArgumentException ignored) {
                // Invalid on this operating system.
            }
        }
        problems.add(key + " must be an absolute local path");
    }

    static Path path(JsonNode effective, String key) {
        return Path.of(effective.path(key).asText());
    }

    static JsonNode modelConfig(JsonNode effective) throws IOException {
        if (!effective.has("modelConfig")) return JSON.missingNode();
        Path config = path(effective, "modelConfig");
        try (var stream = Files.newInputStream(config)) {
            var json = JSON.readTree(stream);
            if (json == null || !json.isObject()) throw new IOException("Expected a model config object: " + config);
            return json;
        }
    }

    static String unavailable(JsonNode effective) {
        if (!effective.path("enabled").asBoolean()) return "This computation is disabled in settings";
        for (String key : List.of("graph", "tokenizer", "tokenizerLibrary", "modelConfig")) {
            if (key.equals("modelConfig") && !effective.has(key)) continue;
            if (!effective.has(key) || !Files.isRegularFile(path(effective, key)) || !Files.isReadable(path(effective, key))) {
                return "No readable configured " + key + " file";
            }
        }
        return null;
    }

    static int capacity(JsonNode options, JsonNode model, Map<String, NodeInfo> inputs) throws IOException {
        Path tokenizer = path(options, "tokenizer");
        Path configPath = tokenizer.resolveSibling("tokenizer_config.json");
        int tokenizerLimit = 0;
        if (Files.isRegularFile(configPath)) {
            try (var stream = Files.newInputStream(configPath)) {
                JsonNode config = JSON.readTree(stream);
                if (config != null) tokenizerLimit = positive(config.path("model_max_length"));
            }
        }
        int graphLimit = Math.toIntExact(tokenInfo(inputs.get("input_ids")).getShape()[1]);
        int knownLimit = 0;
        for (int limit : new int[]{graphLimit, tokenizerLimit, positive(model.path("max_position_embeddings"))}) {
            if (limit > 0) knownLimit = knownLimit == 0 ? limit : Math.min(knownLimit, limit);
        }
        int selected = options.path("maxTokens").asInt(knownLimit);
        if (selected <= 0 || (knownLimit > 0 && selected > knownLimit)) {
            throw new IllegalArgumentException("Set maxTokens to a supported positive sequence length"
                    + (knownLimit > 0 ? " no greater than " + knownLimit : ""));
        }
        return selected;
    }

    static int positive(JsonNode value) {
        return value.canConvertToInt() && value.canConvertToExactIntegral() && value.intValue() > 0
                ? value.intValue() : 0;
    }
}
