package org.escoria.core;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Map;
import javax.tools.ToolProvider;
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
        compileSavedSource();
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

    /** Compile saved Java source with the JDK; compiler output is ordinary log text. */
    private static void compileSavedSource() throws Exception {
        Path sources = Path.of("routines");
        if (!Files.isDirectory(sources)) return;
        ArrayList<String> files;
        try (var paths = Files.walk(sources)) {
            files = new ArrayList<>(paths.filter(path -> path.toString().endsWith(".java"))
                    .sorted().map(Path::toString).toList());
        }
        if (files.isEmpty()) return;
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            Logger.getLogger(Main.class.getName()).severe("A JDK is required to compile saved Java source");
            return;
        }
        var arguments = new ArrayList<String>();
        arguments.addAll(java.util.List.of("-encoding", "UTF-8", "-classpath",
                System.getProperty("java.class.path") + java.io.File.pathSeparator + sources.toAbsolutePath(),
                "-d", sources.toString()));
        arguments.addAll(files);
        var output = new ByteArrayOutputStream();
        int result = compiler.run(null, output, output, arguments.toArray(String[]::new));
        String message = output.toString(StandardCharsets.UTF_8);
        if (!message.isBlank()) Logger.getLogger(Main.class.getName()).warning(message);
        if (result != 0) Logger.getLogger(Main.class.getName()).warning("Java compilation failed (exit " + result + ")");
    }

}
