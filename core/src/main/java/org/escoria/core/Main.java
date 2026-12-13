package org.escoria.core;

import java.util.Map;
import java.util.logging.FileHandler;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

/** Starts the resident Core independently of its frontends. */
public final class Main {
    private Main() {}

    public static void main(String[] args) throws Exception {
        int port = args.length == 0 ? 47831 : Integer.parseInt(args[0]);
        // Standard Java logging lets Operation authors decide what to record.
        FileHandler log = new FileHandler("escoria.log", true);
        log.setFormatter(new SimpleFormatter());
        Logger.getLogger("").addHandler(log);
        // Construct the example as ordinary Java; the Core only receives the object.
        try (Core core = new Core(Map.of("foo", new FooOperation()));
             CoreServer server = new CoreServer(core, port)) {
            System.out.println("Core listening on loopback port " + server.port());
            server.serve();
        } finally {
            Logger.getLogger("").removeHandler(log);
            log.close();
        }
    }
}
