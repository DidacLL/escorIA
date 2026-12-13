package org.escoria.core;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.FileHandler;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

/** Starts the resident Core independently of its frontends. */
public final class Main {
    private Main() {}

    public static void main(String[] args) throws Exception {
        int port = args.length == 0 ? 47831 : Integer.parseInt(args[0]);
        Path home = Path.of(System.getProperty("escoria.home",
                Path.of(System.getProperty("user.home"), ".escoria").toString()));
        Files.createDirectories(home);
        FileHandler log = new FileHandler(home.resolve("escoria.log").toString(), true);
        log.setFormatter(new SimpleFormatter());
        Logger.getLogger("").addHandler(log);
        URLClassLoader loader = null;
        ClassLoader original = Thread.currentThread().getContextClassLoader();
        try {
            Path compiled = home.resolve("target").resolve("classes");
            if (Files.isDirectory(compiled)) {
                // Imported class files are ordinary application classes on this classpath.
                loader = new URLClassLoader(new URL[]{compiled.toUri().toURL()}, original);
                Thread.currentThread().setContextClassLoader(loader);
            }
            try (Core core = new Core(compiled); CoreServer server = new CoreServer(core, port)) {
                System.setProperty("escoria.port", Integer.toString(server.port()));
                System.out.println("Core listening on loopback port " + server.port());
                server.serve();
            }
        } finally {
            Thread.currentThread().setContextClassLoader(original);
            if (loader != null) loader.close();
            Logger.getLogger("").removeHandler(log);
            log.close();
        }
    }

}
