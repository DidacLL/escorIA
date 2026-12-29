package escoria.application;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import escoria.operations.support.ModelConfig;

import java.io.File;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Selects an installed ONNX native runtime before any Java ONNX bindings are initialized. */
final class OnnxNativeRuntime {
    private static final Logger LOG = Logger.getLogger(OnnxNativeRuntime.class.getName());
    private static final String NATIVE_PROPERTY = "onnxruntime.native.path";
    private static final String DIRECTORY_SETTING = "onnx.native.directory";

    private OnnxNativeRuntime() {}

    private static Optional<Path> configuredDirectory(Path root) {
        try {
            var settings = ModelConfig.loadFromRoot(root);
            if (!settings.get("onnx.provider", "CPU").equalsIgnoreCase("CUDA")) {
                return Optional.empty();
            }
            return settings.getPath(DIRECTORY_SETTING).map(path -> path.toAbsolutePath().normalize());
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Cannot read ONNX native runtime setting", failure);
            return Optional.empty();
        }
    }

    static void configure(Path root) {
        configuredDirectory(root).ifPresent(directory -> {
            if (isRuntimeDirectory(directory)) {
                try {
                    select(directory);
                } catch (RuntimeException failure) {
                    LOG.log(Level.WARNING, "Cannot configure ONNX CUDA runtime", failure);
                }
            } else {
                LOG.warning("ONNX CUDA runtime is incomplete at " + directory);
            }
        });
    }

    private static void select(Path directory) {
        if (File.separatorChar == '\\') {
            // cuDNN loads some components by DLL name during inference, after ORT itself is loaded.
            // Register this directory with only this Core process, including direct Core launches.
            var kernel = SymbolLookup.libraryLookup("kernel32.dll", Arena.global());
            var setDllDirectory = Linker.nativeLinker().downcallHandle(
                kernel.find("SetDllDirectoryW").orElseThrow(),
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
            try (var arena = Arena.ofConfined()) {
                MemorySegment path = arena.allocateFrom(directory.toString(), StandardCharsets.UTF_16LE);
                if ((int) setDllDirectory.invokeExact(path) == 0) {
                    throw new IllegalStateException("Windows could not register ONNX CUDA DLL directory: " + directory);
                }
            } catch (RuntimeException failure) {
                throw failure;
            } catch (Throwable failure) {
                throw new IllegalStateException("Cannot register ONNX CUDA DLL directory", failure);
            }
        }
        System.setProperty(NATIVE_PROPERTY, directory.toString());
    }

    private static boolean isRuntimeDirectory(Path directory) {
        return Files.isRegularFile(directory.resolve(System.mapLibraryName("onnxruntime")))
            && Files.isRegularFile(directory.resolve(System.mapLibraryName("onnxruntime4j_jni")))
            && Files.isRegularFile(directory.resolve(System.mapLibraryName("onnxruntime_providers_shared")))
            && Files.isRegularFile(directory.resolve(System.mapLibraryName("onnxruntime_providers_cuda")));
    }

    /** Test in a separate process, before any resident Core or native CPU runtime is started. */
    static void probe(Path directory, int device) throws OrtException {
        if (device < 0) throw new IllegalArgumentException("CUDA device index must be nonnegative");
        directory = directory.toAbsolutePath().normalize();
        if (!isRuntimeDirectory(directory)) {
            throw new IllegalArgumentException("ONNX CUDA runtime is incomplete at " + directory);
        }
        select(directory);
        // Self-contained ONNX IR 8 / opset 13 graph: float[1] X + float[1] Y -> float[1] Z.
        byte[] graph = HexFormat.of().parseHex("08083a570a0e0a01580a015912015a2203416464"
            + "12126573636f7269612d637564612d70726f62655a0f0a0158120a0a08080112040a020801"
            + "5a0f0a0159120a0a08080112040a020801620f0a015a120a0a08080112040a0208014202100d");
        var environment = OrtEnvironment.getEnvironment();
        try (var options = new OrtSession.SessionOptions()) {
            options.setIntraOpNumThreads(1);
            options.addCUDA(device);
            options.addConfigEntry("session.disable_cpu_ep_fallback", "1");
            try (var session = environment.createSession(graph, options);
                 var x = OnnxTensor.createTensor(environment, new float[]{2});
                 var y = OnnxTensor.createTensor(environment, new float[]{3});
                 var result = session.run(Map.of("X", x, "Y", y))) {
                if (!(result.get(0).getValue() instanceof float[] values) || values.length != 1 || values[0] != 5) {
                    throw new IllegalStateException("Incorrect ONNX CUDA inference result");
                }
            }
        }
    }
}
