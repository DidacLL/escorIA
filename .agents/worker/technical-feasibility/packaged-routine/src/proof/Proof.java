package proof;

import java.io.IOException;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import javax.tools.*;

public class Proof {
    public interface Call { String call(String input) throws Exception; }
    public interface Lookup { Call require(String id); }
    public abstract static class Routine implements Call {
        protected final Lookup operations;
        protected Routine(Lookup operations) { this.operations = operations; }
        public final String call(String input) throws Exception { return execute(input); }
        protected abstract String execute(String input) throws Exception;
    }
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
        System.out.println("PASS " + message);
    }
    private static Call compile(Path root, String body, Lookup lookup) throws Exception {
        Path source = root.resolve("src/generated/Routine_42.java");
        Path classes = root.resolve("classes");
        Files.createDirectories(source.getParent()); Files.createDirectories(classes);
        String unit = "package generated;\nimport proof.Proof.*;\n" +
                "public final class Routine_42 extends Routine {\n" +
                " public Routine_42(Lookup operations) { super(operations); }\n" +
                " protected String execute(String input) throws Exception {\n" + body + "\n }\n}";
        Files.writeString(source, unit);
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        check(compiler != null, "compiler available in packaged runtime");
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        boolean ok;
        try (StandardJavaFileManager manager = compiler.getStandardFileManager(diagnostics, null, StandardCharsets.UTF_8)) {
            var units = manager.getJavaFileObjectsFromPaths(List.of(source));
            ok = compiler.getTask(null, manager, diagnostics,
                    List.of("-classpath", System.getProperty("java.class.path"), "-d", classes.toString()), null, units).call();
        }
        for (var d : diagnostics.getDiagnostics())
            System.out.printf("DIAGNOSTIC %s line %d: %s%n", d.getKind(), d.getLineNumber(), d.getMessage(Locale.ROOT));
        if (!ok) return null;
        // The parent owns the API; each successful edit gets a fresh loader.
        try (URLClassLoader loader = new URLClassLoader(new java.net.URL[]{classes.toUri().toURL()}, Proof.class.getClassLoader())) {
            Class<?> type = Class.forName("generated.Routine_42", true, loader);
            check(Routine.class.isAssignableFrom(type), "generated class shares parent Routine type");
            return (Call) type.getConstructor(Lookup.class).newInstance(lookup);
        }
    }
    public static void main(String[] args) throws Exception {
        check(args.length == 1, "work directory supplied");
        Path root = Path.of(args[0]).toAbsolutePath(); Files.createDirectories(root);
        System.out.println("java.home=" + System.getProperty("java.home"));
        System.out.println("java.class.path=" + System.getProperty("java.class.path"));
        System.out.println("jdk.compiler=" + ModuleLayer.boot().findModule("jdk.compiler").isPresent());
        Path saved = root.resolve("execute.body");
        Lookup lookup = id -> { if (!id.equals("uppercase")) throw new IllegalArgumentException(id); return String::toUpperCase; };
        String first = "return operations.require(\"uppercase\").call(input) + \"!\";";
        Files.writeString(saved, first);
        check(Files.readString(saved).equals(first), "body saved and reopened verbatim");
        Call active = compile(root, Files.readString(saved), lookup);
        check(active != null && active.call("hello").equals("HELLO!"), "compiled Routine invokes shared typed API");
        String invalid = "return input.missingMethod();";
        Files.writeString(saved, invalid);
        Call rejected = compile(root, Files.readString(saved), lookup);
        check(rejected == null && Files.readString(saved).equals(invalid), "invalid edit retained and not activated");
        check(active.call("hello").equals("HELLO!"), "previous callable remains active after failure");
        String edited = "return operations.require(\"uppercase\").call(input) + \"?\";";
        Files.writeString(saved, edited);
        Call replacement = compile(root, Files.readString(saved), lookup);
        check(replacement != null && replacement.call("hello").equals("HELLO?"), "fresh loader activates edited body");
        check(active.getClass() != replacement.getClass(), "reloaded class has distinct identity");
        System.out.println("ALL CHECKS PASSED");
    }
}
