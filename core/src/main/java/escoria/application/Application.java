package escoria.application;

import escoria.core.Core;
import escoria.protocol.ApplicationPaths;

import java.io.IOException;
import java.net.BindException;
import java.nio.file.Path;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Runs the resident escorIA application and its installed desktop presence. */
public final class Application {

    private static final Logger LOG = Logger.getLogger(Application.class.getName());

    private Application() {}

    public static void main(String[] args) throws IOException {
        if (args != null && args.length > 0 && ApplicationPaths.ONNX_CUDA_PROBE_ARGUMENT.equals(args[0])) {
            try {
                if (args.length < 2 || args.length > 3) {
                    throw new IllegalArgumentException("Expected ONNX native directory and optional device index");
                }
                int device = args.length == 3 ? Integer.parseInt(args[2]) : 0;
                OnnxNativeRuntime.probe(Path.of(args[1]), device);
                return;
            } catch (Exception | LinkageError failure) {
                LOG.log(Level.SEVERE, "ONNX CUDA inference probe failed", failure);
                System.exit(1);
            }
        }
        OnnxNativeRuntime.configure(ApplicationPaths.ROOT);
        var core = new Core();
        try {
            core.start();
        } catch (BindException alreadyRunning) {
            LOG.info("escorIA Core is already running at " + core.getSocketPath() + ".");
            return;
        }
        try {
            ApplicationConfiguration.ensureTemplate(core.getRoot());
        } catch (IOException failure) {
            core.stop();
            throw failure;
        }
        var shutdownHook = new Thread(core::stop, "escoria-shutdown");
        Runtime.getRuntime().addShutdownHook(shutdownHook);
        try (var tray = ResidentTray.install(core)) {
            core.awaitStopped();
        } catch (InterruptedException interrupted) {
            core.stop();
            Thread.currentThread().interrupt();
        }
    }
}
