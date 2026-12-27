package escoria.application;

import escoria.core.Core;

import java.io.IOException;

/** Assembles and starts the installed resident Core application. */
public final class Application {
    private Application() {}

    public static void main(String[] args) throws IOException {
        var core = new Core();
        core.start();
        Runtime.getRuntime().addShutdownHook(new Thread(core::stop));
    }
}
