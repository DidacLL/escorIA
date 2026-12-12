package org.escoria.core;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

/** Starts the resident application. Frontends connect independently. */
public final class Main {
    private static final Logger LOG = Logger.getLogger(Main.class.getName());

    private Main() {}

    public static void main(String[] args) throws Exception {
        Path home = Path.of(args.length > 0 ? args[0] : "escoria-data").toAbsolutePath();
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 47831;
        Files.createDirectories(home);
        var log = new FileHandler(home.resolve("core.log").toString(), true);
        log.setFormatter(new SimpleFormatter());
        Logger.getLogger("").addHandler(log);

        Core core = new Core();
        for (var operation : Operations.create()) core.register(operation);
        for (var routine : RoutineLoader.load(home)) {
            try {
                core.register(routine);
            } catch (RuntimeException | LinkageError ex) {
                // A faulty saved Routine should not prevent unrelated Operations from starting.
                String message = "Cannot register " + routine.getClass().getName() + ": " + ex;
                Files.writeString(home.resolve("routine-diagnostics.txt"), message + System.lineSeparator(),
                        StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                LOG.log(Level.WARNING, message, ex);
            }
        }
        CoreServer server = new CoreServer(core, port);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                server.close();
                core.close();
                log.close();
            } catch (Exception ex) {
                LOG.log(Level.WARNING, "Error stopping Core", ex);
            }
        }));
        System.out.println("Core listening on loopback port " + server.port() + "; data: " + home);
        server.serve();
    }
}
