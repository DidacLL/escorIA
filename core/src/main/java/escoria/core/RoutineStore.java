package escoria.core;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.callable.OperationCall;
import escoria.callable.Routine;
import escoria.callable.RuntimeBindings;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.StandardLocation;
import javax.tools.ToolProvider;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

import static escoria.protocol.LocalProtocol.requireObject;
import static escoria.protocol.LocalProtocol.requireText;

final class RoutineStore implements AutoCloseable {
    private static final Logger LOG = Logger.getLogger(RoutineStore.class.getName());
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY);
    private static final String GENERATED_PACKAGE = "escoria.routines";
    private static final String GENERATED_NAME = "Routine_[0-9a-f]{32}";
    private static final Pattern GENERATED_SOURCE = Pattern.compile(GENERATED_NAME + "\\.java");
    private static final Pattern GENERATED_CLASS = Pattern.compile(GENERATED_NAME + "(?:\\$.*)?\\.class");
    private static final List<String> IMPORTS = List.of(
            "java.awt.image", "java.io", "java.net", "java.nio.charset", "java.nio.file",
            "java.time", "java.util", "java.util.logging", "java.util.stream", "javax.imageio",
            "escoria.callable", "escoria.callable.computer", "escoria.callable.files",
            "escoria.callable.learning", "escoria.callable.recognition",
            "escoria.callable.semantic", "escoria.callable.text");

    private final Path definitions;
    private final Path build;
    private final RuntimeBindings bindings;
    private final URLClassLoader loader;
    private final Map<String, Startup> startup = new HashMap<>();

    private record Definition(String id, String displayName, ObjectNode declaration, String body) {}
    private record Startup(Definition definition, boolean loaded, List<ObjectNode> diagnostics) {}

    private record Signature(Class<?> input, Class<?> output, Class<? extends OperationCall<?, ?>> family) {}

    private record Source(String className, String prefix, String suffix) {
        String text(String body) {
            return prefix + body + suffix;
        }
    }

    RoutineStore(Path directory, RuntimeBindings bindings) throws IOException {
        this.bindings = bindings;
        Path data = Files.createDirectories(directory).toRealPath();
        definitions = Files.createDirectories(data.resolve("routines"));
        build = Files.createDirectories(data.resolve("routine-build"));
        // The resident process already owns the application data lock.
        clearArtifacts(build, GENERATED_SOURCE);
        clearArtifacts(build.resolve(GENERATED_PACKAGE.replace('.', '/')), GENERATED_CLASS);
        loader = new URLClassLoader(new URL[] {build.toUri().toURL()}, RoutineStore.class.getClassLoader());
    }

    /** Called once during core initialization, before registration is exposed to clients. */
    void loadInto(Operations operations) throws IOException {
        for (var definition : definitions()) {
            var diagnostics = new ArrayList<ObjectNode>();
            boolean loaded = false;
            try {
                loaded = compileAndRegister(definition, operations, diagnostics);
            } catch (InvocationTargetException failure) {
                diagnostics.add(problem("ERROR", failure.getCause().toString()));
            } catch (IOException | ReflectiveOperationException | RuntimeException | LinkageError failure) {
                diagnostics.add(problem("ERROR", failure.toString()));
            }
            startup.put(definition.id(), new Startup(definition, loaded, List.copyOf(diagnostics)));
        }
    }

    synchronized ObjectNode list() throws IOException {
        var result = JSON.createObjectNode();
        var rows = result.putArray("routines");
        for (var definition : definitions()) {
            rows.add(describe(definition));
        }
        return result;
    }

    synchronized ObjectNode get(ObjectNode params) throws IOException {
        var definition = read(requireText(params, "routineId"));
        var result = describe(definition).put("body", definition.body());
        try {
            var source = source(definition, signature(definition.declaration()));
            result.putObject("wrapper").put("prefix", source.prefix()).put("suffix", source.suffix());
        } catch (ClassNotFoundException | IllegalArgumentException | LinkageError unresolved) {
            // An unresolvable declaration is still editable.
        }
        return result;
    }

    synchronized ObjectNode save(ObjectNode params) throws IOException {
        String id = params.has("routineId") ? read(requireText(params, "routineId")).id()
                : UUID.randomUUID().toString();
        String name = requireText(params, "displayName");
        if (name.isBlank()) {
            throw new IllegalArgumentException("Expected a nonblank Routine display name");
        }
        var declaration = requireObject(params, "declaration");
        validateDeclaration(declaration);
        String body = requireText(params, "body");
        var saved = JSON.createObjectNode().put("routineId", id).put("displayName", name).put("body", body);
        saved.set("declaration", declaration);
        Path temporary = Files.createTempFile(definitions, ".saving-", ".tmp");
        try {
            Files.write(temporary, JSON.writerWithDefaultPrettyPrinter().writeValueAsBytes(saved));
            try {
                Files.move(temporary, file(id), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unavailable) {
                Files.move(temporary, file(id), StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
        return JSON.createObjectNode().put("routineId", id);
    }

    private ObjectNode describe(Definition definition) {
        var status = startup.get(definition.id());
        var row = JSON.createObjectNode().put("routineId", definition.id()).put("displayName", definition.displayName())
                .put("loaded", status != null && status.loaded())
                .put("restartRequired", status == null || !definition.equals(status.definition()));
        row.set("declaration", definition.declaration());
        var diagnostics = row.putArray("diagnostics");
        if (status != null) {
            status.diagnostics().forEach(diagnostics::add);
        }
        return row;
    }

    private List<Definition> definitions() throws IOException {
        try (var files = Files.list(definitions)) {
            var saved = new ArrayList<Definition>();
            for (var path : files.filter(p -> p.getFileName().toString().endsWith(".json")).sorted().toList()) {
                var name = path.getFileName().toString();
                try {
                    saved.add(read(name.substring(0, name.length() - ".json".length())));
                } catch (IOException | IllegalArgumentException problem) {
                    LOG.log(Level.WARNING, "Could not read saved Routine " + path, problem);
                }
            }
            return saved;
        }
    }

    private Definition read(String id) throws IOException {
        Path path = file(id);
        if (Files.notExists(path)) {
            throw new IllegalArgumentException("Unknown Routine: " + id);
        }
        if (!(JSON.readTree(Files.readAllBytes(path)) instanceof ObjectNode saved)
                || !id.equals(requireText(saved, "routineId"))) {
            throw new IllegalArgumentException("Saved Routine does not match its filename: " + id);
        }
        return new Definition(id, requireText(saved, "displayName"),
                requireObject(saved, "declaration"), requireText(saved, "body"));
    }

    private Path file(String id) {
        if (!id.equals(UUID.fromString(id).toString())) {
            throw new IllegalArgumentException("Invalid Routine ID: " + id);
        }
        return definitions.resolve(id + ".json");
    }

    private static void validateDeclaration(ObjectNode declaration) {
        if (declaration.has("family")) {
            if (requireText(declaration, "family").isBlank() || declaration.size() != 1) {
                throw new IllegalArgumentException("Declare a Routine family by name");
            }
        } else if (requireText(declaration, "inputType").isBlank()
                || requireText(declaration, "outputType").isBlank() || declaration.size() != 2) {
            throw new IllegalArgumentException("Declare both standalone Routine types by name");
        }
    }

    private static Signature signature(ObjectNode declaration) throws ClassNotFoundException {
        validateDeclaration(declaration);
        if (declaration.has("family")) {
            var family = Families.resolve(requireText(declaration, "family"));
            return new Signature(family.inputType(), family.outputType(), family.family());
        }
        return new Signature(type(requireText(declaration, "inputType")),
                type(requireText(declaration, "outputType")), null);
    }

    private static Class<?> type(String name) throws ClassNotFoundException {
        name = name.strip();
        if (name.endsWith("[]")) {
            String component = name.substring(0, name.length() - 2);
            return switch (component) {
                case "boolean" -> boolean[].class;
                case "byte" -> byte[].class;
                case "char" -> char[].class;
                case "short" -> short[].class;
                case "int" -> int[].class;
                case "long" -> long[].class;
                case "float" -> float[].class;
                case "double" -> double[].class;
                default -> type(component).arrayType();
            };
        }
        var parent = RoutineStore.class.getClassLoader();
        if (name.contains(".") || name.startsWith("[")) {
            return Class.forName(name, false, parent);
        }
        try {
            return Class.forName("java.lang." + name, false, parent);
        } catch (ClassNotFoundException ignored) {
            Class<?> match = null;
            for (String imported : IMPORTS) {
                try {
                    Class<?> candidate = Class.forName(imported + "." + name, false, parent);
                    if (match != null) {
                        throw new IllegalArgumentException("Use a qualified Java type for " + name);
                    }
                    match = candidate;
                } catch (ClassNotFoundException absentFromPackage) {
                    // Try subsequent imports for this name.
                }
            }
            if (match != null) {
                return match;
            }
            throw new ClassNotFoundException("Unknown Java reference type: " + name);
        }
    }

    private static Source source(Definition definition, Signature signature) {
        String className = "Routine_" + definition.id().replace("-", "");
        String family = signature.family() == null ? "" : " implements " + signature.family().getCanonicalName();
        var header = new StringBuilder("package ").append(GENERATED_PACKAGE).append(";\n\n");
        for (String imported : IMPORTS) {
            header.append("import ").append(imported).append(".*;\n");
        }
        String input = signature.input().getCanonicalName();
        String output = signature.output().getCanonicalName();
        header.append("\npublic final class ").append(className)
                .append(" extends Routine<").append(input).append(", ").append(output).append(">")
                .append(family).append(" {\n")
                .append("    public ").append(className).append("(RuntimeBindings bindings) { super(bindings); }\n\n")
                .append("    @Override\n    protected ").append(output).append(" execute(").append(input)
                .append(" input) throws Exception {\n");
        return new Source(className, header.toString(), "\n    }\n}\n");
    }

    private boolean compileAndRegister(Definition definition, Operations operations, List<ObjectNode> diagnostics)
            throws IOException, ReflectiveOperationException {
        var signature = signature(definition.declaration());
        var source = source(definition, signature);
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            diagnostics.add(problem("ERROR", "The core runtime has no Java compiler (jdk.compiler)"));
            return false;
        }
        Path sourceFile = build.resolve(source.className() + ".java");
        Files.writeString(sourceFile, source.text(definition.body()), StandardCharsets.UTF_8);
        var collector = new DiagnosticCollector<JavaFileObject>();
        boolean compiled;
        try (var manager = compiler.getStandardFileManager(collector, Locale.getDefault(), StandardCharsets.UTF_8)) {
            manager.setLocationFromPaths(StandardLocation.CLASS_OUTPUT, List.of(build));
            var units = manager.getJavaFileObjectsFromPaths(List.of(sourceFile));
            var options = List.of("-classpath", System.getProperty("java.class.path"), "-proc:none");
            compiled = Boolean.TRUE.equals(compiler.getTask(null, manager, collector, options, null, units).call());
        }
        long wrapperLines = source.prefix().lines().count();
        for (var diagnostic : collector.getDiagnostics()) {
            long offset = diagnostic.getPosition() - source.prefix().length();
            var value = problem(diagnostic.getKind().name(), diagnostic.getMessage(Locale.getDefault()));
            if (diagnostic.getPosition() != Diagnostic.NOPOS && offset >= 0 && offset <= definition.body().length()) {
                long line = diagnostic.getLineNumber() - wrapperLines;
                value.put("line", line).put("column", diagnostic.getColumnNumber()).put("offset", offset);
            }
            diagnostics.add(value);
        }
        if (!compiled) {
            return false;
        }
        var routine = loader.loadClass(GENERATED_PACKAGE + "." + source.className()).asSubclass(Routine.class)
                .getConstructor(RuntimeBindings.class).newInstance(bindings);
        register(operations, definition, signature.input(), signature.output(), routine);
        return true;
    }

    @SuppressWarnings("unchecked") // This Routine was compiled using exactly the supplied class tokens.
    private static <I, O> void register(Operations operations, Definition definition,
                                        Class<I> input, Class<O> output, Routine<?, ?> routine) {
        operations.register(new Operations.Entry<>(definition.id(), definition.displayName(), "Saved Java Routine",
                input, output, (Routine<I, O>) routine));
    }

    private static ObjectNode problem(String kind, String message) {
        return JSON.createObjectNode().put("kind", kind).put("message", message);
    }

    private static void clearArtifacts(Path directory, Pattern generatedName) throws IOException {
        if (Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        if (!directory.equals(directory.toRealPath())) {
            throw new IOException("Unexpected linked Routine build path: " + directory);
        }
        try (var files = Files.list(directory)) {
            for (var file : files.filter(p -> generatedName.matcher(p.getFileName().toString()).matches()).toList()) {
                if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                    Files.deleteIfExists(file);
                }
            }
        }
    }

    @Override
    public void close() throws IOException {
        loader.close();
    }
}
