package org.escoria.core;

import javax.tools.ToolProvider;
import java.io.ByteArrayOutputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.FileHandler;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

/** Starts the resident Core independently of its frontends. */
public final class Main {
    private static final Logger LOG = Logger.getLogger(Main.class.getName());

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
            Path compiled = compileJava(home);
            if (compiled != null) {
                // The standard Java class loader makes imported classes part of the same application classpath.
                loader = new URLClassLoader(new URL[]{compiled.toUri().toURL()}, original);
                Thread.currentThread().setContextClassLoader(loader);
            }
            try (Core core = new Core(); CoreServer server = new CoreServer(core, port)) {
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

    /** Compile owner Java source with the standard compiler before class discovery. */
    private static Path compileJava(Path home) throws Exception {
        Path source = home.resolve("java");
        if (!Files.isDirectory(source)) {
            clearClasses(home);
            return null;
        }
        List<String> files;
        try (var paths = Files.walk(source)) {
            files = paths.filter(path -> path.toString().endsWith(".java"))
                    .sorted().map(Path::toString).toList();
        }
        if (files.isEmpty()) {
            clearClasses(home);
            return null;
        }
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            String message = "The application runtime does not include the Java compiler";
            LOG.severe(message);
            throw new IllegalStateException(message);
        }
        Path target = home.resolve("target");
        Files.createDirectories(target);
        if (!target.toRealPath().getParent().equals(home.toRealPath())) {
            throw new IllegalStateException("Compiler target is outside the application data directory");
        }
        Path output = target.resolve("classes");
        Files.createDirectories(output);
        clearClasses(home);
        var arguments = new ArrayList<String>();
        arguments.addAll(List.of("-encoding", "UTF-8", "-classpath",
                System.getProperty("java.class.path") + java.io.File.pathSeparator + output.toAbsolutePath(),
                "-d", output.toString()));
        arguments.addAll(files);
        var messages = new ByteArrayOutputStream();
        int result = compiler.run(null, messages, messages, arguments.toArray(String[]::new));
        String text = messages.toString(StandardCharsets.UTF_8);
        if (!text.isBlank()) LOG.warning(text);
        if (result != 0) {
            clearClasses(home);
            return null;
        }
        return output.toAbsolutePath();
    }

    /** The target directory contains compiler output, not the owner's source files. */
    private static void clearClasses(Path home) throws Exception {
        Path target = home.resolve("target");
        Path output = target.resolve("classes");
        if (!Files.exists(output, LinkOption.NOFOLLOW_LINKS)) return;
        Path homeReal = home.toRealPath();
        Path targetReal = target.toRealPath();
        Path outputReal = output.toRealPath();
        if (!targetReal.getParent().equals(homeReal) || !outputReal.getParent().equals(targetReal)) {
            throw new IllegalStateException("Compiler output is outside the application data directory");
        }
        try (var paths = Files.walk(outputReal)) {
            for (Path path : paths.filter(item -> Files.isRegularFile(item, LinkOption.NOFOLLOW_LINKS))
                    .filter(item -> item.toString().endsWith(".class")).toList()) {
                Files.delete(path);
            }
        }
    }

}
