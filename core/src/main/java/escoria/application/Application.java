package escoria.application;

import escoria.core.Core;

import java.io.IOException;
import java.net.BindException;
import java.util.logging.Logger;

/** Runs the resident escorIA application and its installed desktop presence. */
public final class Application {

    private static final Logger LOG = Logger.getLogger(Application.class.getName());

    private Application() {}

    public static void main(String[] args) throws IOException {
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
