package org.escoria.toolkit;

import org.escoria.protocol.CoreClient;

import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;
import java.io.IOException;
import java.io.Writer;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Optional reusable Java functions for Operation authors. */
public final class Toolkit {
    private Toolkit() {}

    /** Compile Java supplied as text, writing classes and ordinary compiler output to the caller's locations. */
    public static boolean compileJava(String className, String source, Path output, Writer diagnostics)
            throws IOException {
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("The runtime does not include the Java compiler");
        Files.createDirectories(output);
        var file = new SimpleJavaFileObject(
                URI.create("string:///" + className.replace('.', '/') + JavaFileObject.Kind.SOURCE.extension),
                JavaFileObject.Kind.SOURCE) {
            @Override public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                return source;
            }
        };
        var classpath = System.getProperty("java.class.path") + java.io.File.pathSeparator + output.toAbsolutePath();
        try (var files = compiler.getStandardFileManager(null, null, StandardCharsets.UTF_8)) {
            return compiler.getTask(diagnostics, files, null,
                    List.of("-classpath", classpath, "-d", output.toString()), null, List.of(file)).call();
        }
    }

    /**
     * Request text asynchronously through the active local frontends.
     * Other interaction methods can use Java, OS facilities or libraries directly.
     */
    public static CompletableFuture<String> requestText(String text) {
        String port = System.getProperty("escoria.port");
        if (port == null) {
            return CompletableFuture.failedFuture(new IllegalStateException("Local communication port is not configured"));
        }
        return new CoreClient(Integer.parseInt(port)).request("text", text).thenApply(String.class::cast);
    }
}
