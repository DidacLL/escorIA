package escoria.dashboard;

import escoria.protocol.SystemResources;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** OS-agnostic contract for configuring, reusing, or installing ONNX GPU acceleration. */
interface AccelerationSetup {

    String CATALOG_FILE = "acceleration-recommendations.json";

    record ManagedDownload(boolean recommended, long bytes) {}

    Optional<ManagedDownload> managedDownload(SystemResources resources) throws IOException;

    Optional<Path> configuredDirectory() throws IOException;

    Optional<Path> detectDirectory() throws IOException;

    boolean useCpu(BooleanSupplier cancelled) throws IOException;

    Path useDirectory(Path path, BooleanSupplier cancelled) throws IOException;

    Path installManaged(Consumer<String> progress, BooleanSupplier cancelled) throws IOException;

    void cancelProcess();

    static AccelerationSetup platformDefault(Path root) {
        if (WindowsOnnxCudaSetup.isSupportedPlatform()) {
            return new WindowsOnnxCudaSetup(root);
        }
        return new OnnxAccelerationSetup(root);
    }
}
