package escoria.operations.support;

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

import escoria.core.Core;
import escoria.protocol.SystemResources;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Native session, tokenizer and tensor handling shared by the built-in ONNX Operations.
 *
 * @hidden
 */
public final class OnnxSupport {
    private static final Logger logger = Logger.getLogger(OnnxSupport.class.getName());

    public record LoadedModel(
        OrtSession session,
        HuggingFaceTokenizer tokenizer,
        OrtProvider provider,
        OrtSession.SessionOptions options
    ) implements AutoCloseable {
        public LoadedModel(OrtSession session, HuggingFaceTokenizer tokenizer, OrtProvider provider) {
            this(session, tokenizer, provider, null);
        }

        @Override
        public void close() {
            closeResource(session);
            closeResource(tokenizer);
            // The Java runtime requires SessionOptions to outlive sessions created from them.
            closeResource(options);
        }
    }

    private static void closeResource(AutoCloseable resource) {
        if (resource != null) {
            try {
                resource.close();
            } catch (Exception failure) {
                logger.log(Level.WARNING, "Cannot close ONNX resource", failure);
            }
        }
    }

    private OnnxSupport() {}

    /** Opens the files and runtime specified by the Operation's settings. */
    public static LoadedModel open(ModelConfig config, String prefix)
        throws IOException, OrtException {

        Path normModel = config.requirePath(prefix + ".model").toAbsolutePath().normalize();
        Path normTok = config.requirePath(prefix + ".tokenizer").toAbsolutePath().normalize();
        OrtProvider provider = configuredProvider(config);
        if (!OrtEnvironment.getAvailableProviders().contains(provider)) {
            throw new IllegalStateException("ONNX Runtime does not provide " + provider);
        }
        int defaultThreads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors()));
        int threads = Math.max(1, config.getInt("onnx.threads", defaultThreads));
        int device = provider == OrtProvider.CPU ? 0 : configuredDevice(config);
        int limit = config.getInt(prefix + ".maxTokens", 512);
        if (limit <= 0) {
            throw new IllegalArgumentException(prefix + ".maxTokens must be positive.");
        }

        HuggingFaceTokenizer tokenizer = openTokenizer(normTok, limit, config.getPath("djl.tokenizer.library").orElse(null));
        OrtSession.SessionOptions options = null;
        try {
            options = sessionOptions(threads, provider, device);
            OrtSession session = OrtEnvironment.getEnvironment().createSession(normModel.toString(), options);
            return new LoadedModel(session, tokenizer, provider, options);
        } catch (OrtException | RuntimeException | LinkageError failure) {
            closeResource(options);
            closeResource(tokenizer);
            throw failure;
        }
    }

    static OrtProvider configuredProvider(ModelConfig config) {
        String configured = config.get("onnx.provider", "CPU").toUpperCase(Locale.ROOT);
        return switch (configured) {
            case "CPU" -> OrtProvider.CPU;
            case "CUDA" -> OrtProvider.CUDA;
            case "DIRECT_ML" -> OrtProvider.DIRECT_ML;
            default -> throw new IllegalArgumentException("Unknown ONNX provider: " + configured);
        };
    }

    static int configuredDevice(ModelConfig config) {
        int device = config.getInt("onnx.device", 0);
        if (device < 0) {
            throw new IllegalArgumentException("onnx.device must be a nonnegative backend device index.");
        }
        return device;
    }

    private static final double MAX_CPU_LOAD = 0.90;
    private static final String[] EXTERNAL_WEIGHT_SUFFIXES = {"_data", ".data"};

    /**
     * Checks a configured model against the current observations before selecting its implementation.
     * The model file size (including sibling external ONNX weight files) is a coarse pressure check.
     * Missing measurements leave that check open.
     */
    public static boolean isAdaptiveCandidate(Core core, String prefix, int minimumCpuProcessors) {
        Objects.requireNonNull(core, "core");
        Objects.requireNonNull(prefix, "prefix");
        try {
            return isAdaptiveCandidate(core, ModelConfig.loadFromRoot(core.getRoot()), prefix, minimumCpuProcessors);
        } catch (UncheckedIOException unavailable) {
            return false;
        }
    }

    public static boolean isAdaptiveCandidate(Core core, ModelConfig config, String prefix, int minimumCpuProcessors) {
        Objects.requireNonNull(core, "core");
        Objects.requireNonNull(config, "config");
        Objects.requireNonNull(prefix, "prefix");
        return isAdaptiveCandidate(
            config,
            prefix,
            minimumCpuProcessors,
            OrtEnvironment::getAvailableProviders,
            core::getSystemResources
        );
    }

    static boolean isAdaptiveCandidate(
        ModelConfig config,
        String prefix,
        int minimumCpuProcessors,
        Supplier<Set<OrtProvider>> availableProviders,
        Supplier<SystemResources> resources
    ) {
        Objects.requireNonNull(config, "config");
        Objects.requireNonNull(prefix, "prefix");
        Objects.requireNonNull(availableProviders, "availableProviders");
        Objects.requireNonNull(resources, "resources");
        try {
            if (!config.hasFiles(prefix + ".model", prefix + ".tokenizer")) {
                return false;
            }
            var provider = configuredProvider(config);
            int device = provider == OrtProvider.CPU ? 0 : configuredDevice(config);
            var providers = availableProviders.get();
            if (providers == null || !providers.contains(provider)) {
                return false;
            }
            long modelBytes = modelBytes(config.requirePath(prefix + ".model"));
            var systemResources = resources.get();
            if (systemResources == null) {
                return false;
            }
            return hasHeadroom(systemResources, provider, modelBytes, minimumCpuProcessors, device);
        } catch (IOException | UncheckedIOException | IllegalArgumentException | LinkageError unavailable) {
            return false;
        }
    }

    static long modelBytes(Path modelPath) throws IOException {
        long total = Files.size(modelPath);
        Path fileName = modelPath.getFileName();
        if (fileName != null) {
            String baseName = fileName.toString();
            for (String suffix : EXTERNAL_WEIGHT_SUFFIXES) {
                Path externalData = modelPath.resolveSibling(baseName + suffix);
                if (Files.isRegularFile(externalData)) {
                    total += Files.size(externalData);
                }
            }
        }
        return total;
    }

    static boolean hasHeadroom(SystemResources resources, OrtProvider provider,
                               long modelBytes, int minimumCpuProcessors) {
        return hasHeadroom(resources, provider, modelBytes, minimumCpuProcessors, 0);
    }

    private static boolean hasHeadroom(SystemResources resources, OrtProvider provider,
                                       long modelBytes, int minimumCpuProcessors, int device) {
        var available = resources.available();
        if (available.freeMemoryBytes() != null && available.freeMemoryBytes() < modelBytes) {
            return false;
        }
        if (provider == OrtProvider.CPU) {
            return resources.installed().logicalProcessors() >= minimumCpuProcessors
                && (available.cpuLoad() == null || available.cpuLoad() < MAX_CPU_LOAD);
        }
        // CUDA and DirectML enumerate their devices independently of the OS inventory.
        // A single NVIDIA device can be identified even on a hybrid graphics computer.
        if (provider == OrtProvider.CUDA && device == 0) {
            SystemResources.Gpu onlyNvidia = null;
            for (var gpu : resources.gpus()) {
                if (gpu.vendor() == SystemResources.Gpu.Vendor.NVIDIA) {
                    if (onlyNvidia != null) return true;
                    onlyNvidia = gpu;
                }
            }
            if (onlyNvidia == null && resources.gpus().size() == 1
                && resources.gpus().getFirst().vendor() == SystemResources.Gpu.Vendor.OTHER) {
                onlyNvidia = resources.gpus().getFirst();
            }
            if (onlyNvidia != null) {
                var freeVram = onlyNvidia.freeMemoryBytes();
                return freeVram == null || freeVram >= modelBytes;
            }
        }
        return true;
    }

    private static boolean tokenizerOpened;

    private static synchronized HuggingFaceTokenizer openTokenizer(Path tokenizerJson, int maxTokens, Path library)
        throws IOException {
        boolean setProperty = false;
        if (library != null) {
            Path requested = library.toAbsolutePath().normalize();
            String current = System.getProperty("RUST_LIBRARY_PATH");
            if (current == null && !tokenizerOpened) {
                System.setProperty("RUST_LIBRARY_PATH", requested.toString());
                setProperty = true;
            } else if (current == null || !Path.of(current).toAbsolutePath().normalize().equals(requested)) {
                throw new IllegalStateException("The tokenizer native library is already selected for this JVM. "
                    + "Restart Core with the desired djl.tokenizer.library setting.");
            }
        }
        try {
            HuggingFaceTokenizer tokenizer = HuggingFaceTokenizer.builder()
                .optTokenizerPath(tokenizerJson)
                .optMaxLength(maxTokens)
                .optTruncation(true)
                .optPadding(false)
                .build();
            tokenizerOpened = true;
            return tokenizer;
        } catch (IOException | RuntimeException | Error failure) {
            if (setProperty && !tokenizerOpened) {
                System.clearProperty("RUST_LIBRARY_PATH");
            }
            throw failure;
        }
    }

    private static OrtSession.SessionOptions sessionOptions(int threads, OrtProvider requestedProvider, int device)
        throws OrtException {
        var options = new OrtSession.SessionOptions();
        try {
            options.setIntraOpNumThreads(threads);
            if (requestedProvider == OrtProvider.CUDA) {
                options.addCUDA(device);
            } else if (requestedProvider == OrtProvider.DIRECT_ML) {
                options.setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL);
                options.setMemoryPatternOptimization(false);
                options.addDirectML(device);
            }
            return options;
        } catch (OrtException | RuntimeException | LinkageError failure) {
            closeResource(options);
            throw failure;
        }
    }

    /** Runs a tokenized sequence and releases its input tensors. The caller closes the result. */
    public static OrtSession.Result run(LoadedModel model, Encoding input, Set<String> outputs)
        throws OrtException {
        if (!model.session().getOutputNames().containsAll(outputs)) {
            throw new IllegalArgumentException("Expected ONNX outputs " + outputs
                + ", available outputs are " + model.session().getOutputNames());
        }
        var tensors = buildTextInputs(model.session(), input);
        try {
            // The DirectML execution provider requires one Run at a time per session.
            // CPU and CUDA support concurrent inference on their shared session.
            if (model.provider() == OrtProvider.DIRECT_ML) {
                synchronized (model.session()) {
                    return model.session().run(tensors, outputs);
                }
            }
            return model.session().run(tensors, outputs);
        } finally {
            closeAll(tensors);
        }
    }

    /** Builds batch-1 {@code input_ids}, {@code attention_mask}, and (when expected) {@code token_type_ids}. */
    private static Map<String, OnnxTensor> buildTextInputs(OrtSession session, Encoding encoding)
        throws OrtException {

        var env = OrtEnvironment.getEnvironment();
        var tensors = new HashMap<String, OnnxTensor>();
        try {
            for (var entry : session.getInputInfo().entrySet()) {
                String name = entry.getKey();
                long[] values = switch (name) {
                    case "input_ids" -> encoding.getIds();
                    case "attention_mask" -> encoding.getAttentionMask();
                    case "token_type_ids" -> encoding.getTypeIds();
                    default -> throw new IllegalArgumentException("Unexpected ONNX input: " + name);
                };
                tensors.put(name, createSequenceTensor(env, entry.getValue(), values));
            }
            return tensors;
        } catch (OrtException | RuntimeException failure) {
            closeAll(tensors);
            throw failure;
        }
    }

    private static OnnxTensor createSequenceTensor(
        OrtEnvironment env, NodeInfo info, long[] values
    ) throws OrtException {
        long[] shape = {1, values.length};
        if (info.getInfo() instanceof TensorInfo tensor && tensor.type == OnnxJavaType.INT32) {
            int[] ints = new int[values.length];
            for (int i = 0; i < values.length; i++) {
                ints[i] = (int) values[i];
            }
            return OnnxTensor.createTensor(env, IntBuffer.wrap(ints), shape);
        }
        return OnnxTensor.createTensor(env, LongBuffer.wrap(values), shape);
    }

    private static void closeAll(Map<String, OnnxTensor> tensors) {
        for (var tensor : tensors.values()) {
            try {
                tensor.close();
            } catch (Exception ignored) {
                // Best-effort tensor cleanup.
            }
        }
    }
}
