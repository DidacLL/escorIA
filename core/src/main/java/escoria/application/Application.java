package escoria.application;

import escoria.core.Core;

import java.io.IOException;
import java.net.BindException;
import java.util.logging.Logger;

/** Assembles and runs the headless resident escorIA Core engine. */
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
        Runtime.getRuntime().addShutdownHook(new Thread(core::stop));
    }
}
