package escoria.application;

import escoria.core.Core;

import java.io.IOException;

/** Assembles the installed resident application and its optional functionality. */
public final class Application {
    private Application() {}

    public static void main(String[] args) throws IOException {
        var core = new Core();
        core.start(DocumentInbox::start);
        Runtime.getRuntime().addShutdownHook(new Thread(core::stop));
    }
}
