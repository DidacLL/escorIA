import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.module.SimpleModule;
import witness.api.Routine;
import witness.protocol.Wire;
import javax.imageio.ImageIO;
import javax.tools.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import java.util.function.Supplier;
import java.util.logging.*;

import static java.nio.charset.StandardCharsets.UTF_8;
import static witness.protocol.Wire.*;

public final class InstalledCore {
    private static final Path DATA = Wire.data();
    private static final Path DESCRIPTOR = DATA.resolve("core.json");
    private static final Path LOG = DATA.resolve("calls.jsonl");
    private final ThreadLocal<Scope> scope = new ThreadLocal<>();
    private final com.fasterxml.jackson.databind.ObjectMapper values = JSON.copy().registerModule(
            new SimpleModule().addSerializer(Path.class, new JsonSerializer<Path>() {
                @Override
                public void serialize(Path path, JsonGenerator output, SerializerProvider provider) throws IOException {
                    output.writeString(path.toString());
                }
            }).addSerializer(BufferedImage.class, new JsonSerializer<BufferedImage>() {
                @Override
                public void serialize(BufferedImage raster, JsonGenerator output, SerializerProvider provider)
                        throws IOException {
                    Path image = DATA.resolve(scope.get().callId() + ".png");
                    if (!ImageIO.write(raster, "PNG", image.toFile())) throw new IOException("PNG writer unavailable");
                    output.writeObject(Map.of("image", image.toString()));
                }
            }));
    private static final Logger CALLS = Logger.getLogger("witness.calls");
    private boolean running = true;
    private Routine routine;
    private List<String> diagnostics = List.of();

    private record Scope(String executionId, String callId) {}
    private record RasterInput(BufferedImage raster) {}

    @FunctionalInterface
    private interface Work<T> {
        T run() throws Exception;
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 0) {
            NativeWitness.run(args[0]);
            return;
        }
        try (var channel = FileChannel.open(DATA.resolve("core.lock"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                var lock = channel.tryLock()) {
            if (lock == null) {
                System.out.println("SECOND CORE EXCLUDED");
                return;
            }
            new InstalledCore().serve();
        }
    }

    private void serve() throws Exception {
        long pid = ProcessHandle.current().pid();
        Path install = Path.of(ProcessHandle.current().info().command().orElseThrow()).getParent();
        Path runtime = Path.of(System.getProperty("java.home"));
        String classpath = System.getProperty("java.class.path");
        check(runtime.startsWith(install) && !DATA.startsWith(install), "installed runtime / user data");
        for (String jar : List.of("witness-api.jar", "witness-protocol.jar", "jackson-databind-2.19.4.jar")) {
            check(Arrays.stream(classpath.split(";")).map(Path::of).anyMatch(
                    path -> path.startsWith(install) && path.getFileName().toString().equals(jar)), jar);
        }
        System.out.println("pid=" + pid + " runtime=" + runtime + " classpath=" + classpath);
        compile(classpath);
        var handler = new FileHandler(LOG.toString(), true);
        handler.setEncoding("UTF-8");
        handler.setFormatter(new java.util.logging.Formatter() {
            @Override
            public String format(LogRecord record) {
                return record.getMessage() + System.lineSeparator();
            }
        });
        CALLS.setUseParentHandlers(false);
        CALLS.addHandler(handler);
        try (var server = new ServerSocket(0, 10, LOOPBACK)) {
            var pending = DATA.resolve("core.next");
            JSON.writeValue(pending.toFile(), Map.of("port", server.getLocalPort()));
            Files.move(pending, DESCRIPTOR, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            while (running) {
                try (var connection = server.accept()) {
                    connection.setSoTimeout(3000);
                    var request = JSON.readTree(reader(connection).readLine());
                    var response = JSON.createObjectNode().put("kind", "response")
                            .put("id", request.required("id").asText());
                    try {
                        response.put("ok", true).set("result", JSON.valueToTree(
                                respond(request.required("method").asText(), request.required("params"), pid)));
                    } catch (Exception failure) {
                        response.put("ok", false).set("error", JSON.valueToTree(Map.of("message", failure.toString())));
                    }
                    send(writer(connection), response);
                }
            }
        } finally {
            handler.close();
            Files.deleteIfExists(DESCRIPTOR);
        }
    }

    private void compile(String classpath) throws Exception {
        var compiler = ToolProvider.getSystemJavaCompiler();
        check(compiler != null && ModuleLayer.boot().findModule("jdk.compiler").isPresent(), "bundled compiler");
        String body = JSON.readTree(DATA.resolve("routine.json").toFile()).required("body").asText();
        Path source = DATA.resolve("SavedRoutine.java");
        Path classes = Files.createTempDirectory(DATA, "generated-");
        Files.writeString(source, """
                public final class SavedRoutine extends witness.api.Routine {
                    public SavedRoutine(ReadBytes read) { super(read); }
                    @Override protected String execute(Input input) throws Exception {
                """ + body + "\n}\n}\n");
        var collector = new DiagnosticCollector<JavaFileObject>();
        try (var manager = compiler.getStandardFileManager(collector, Locale.ROOT, UTF_8)) {
            if (!compiler.getTask(null, manager, collector,
                    List.of("-classpath", classpath, "-d", classes.toString()), null,
                    manager.getJavaFileObjects(source)).call()) {
                diagnostics = collector.getDiagnostics().stream()
                        .map(d -> d.getKind() + ": " + d.getMessage(Locale.ROOT)).toList();
                System.out.println(diagnostics);
                return;
            }
        }
        // Keep the Routine loader open for the process lifetime, as the core owns its instance.
        var loader = new URLClassLoader(new URL[]{classes.toUri().toURL()}, Routine.class.getClassLoader());
        routine = loader.loadClass("SavedRoutine").asSubclass(Routine.class)
                .getConstructor(Routine.ReadBytes.class).newInstance((Routine.ReadBytes)
                        path -> observe("files.read-bytes", path, () -> Files.readAllBytes(path)));
        check(routine.getClass().getSuperclass() == Routine.class, "one shared API class");
        System.out.println("ROUTINE COMPILED on installed classpath");
    }

    private Object respond(String method, JsonNode params, long pid) throws Exception {
        return switch (method) {
            case "operation.list" -> Map.of("pid", pid, "routineLoaded", routine != null, "diagnostics", diagnostics);
            case "operation.invoke" -> invoke(params);
            case "execution.inspect" -> inspect(params.required("executionId").asText());
            case "core.stop" -> {
                running = false;
                yield Map.of();
            }
            default -> throw new IllegalArgumentException(method);
        };
    }

    private Object invoke(JsonNode params) throws Exception {
        var operation = params.required("operationId").asText();
        var input = params.required("arguments").required("input");
        Work<?> work = switch (operation) {
            case "routine" -> {
                if (routine == null) throw new IllegalArgumentException("saved Routine failed to load");
                Routine.Input actual = JSON.treeToValue(input, Routine.Input.class);
                yield () -> observe(operation, actual, () -> routine.call(actual));
            }
            case "image-size" -> {
                var path = input.required("imagePath");
                if (!path.isTextual()) throw new IllegalArgumentException("image path must be a string");
                BufferedImage actual = ImageIO.read(Path.of(path.asText()).toFile());
                if (actual == null) throw new IOException("unrecognized image");
                yield () -> observe(operation, new RasterInput(actual), () -> List.of(actual.getWidth(), actual.getHeight()));
            }
            default -> throw new IllegalArgumentException(operation);
        };
        String execution = UUID.randomUUID().toString();
        Thread.ofVirtual().start(() -> {
            scope.set(new Scope(execution, null));
            try {
                work.run();
            } catch (Exception failure) {
                System.err.println("Observed failure: " + failure);
            } finally {
                scope.remove();
            }
        });
        return Map.of("executionId", execution);
    }

    private List<JsonNode> inspect(String execution) throws IOException {
        var result = new ArrayList<JsonNode>();
        if (Files.exists(LOG)) {
            for (String line : Files.readAllLines(LOG)) {
                if (line.isBlank()) continue;
                JsonNode entry = JSON.readTree(line);
                if (execution.equals(entry.path("executionId").asText())) result.add(entry);
            }
        }
        return result;
    }

    private <T> T observe(String operation, Object input, Work<T> call) throws Exception {
        var parent = scope.get();
        var current = new Scope(parent.executionId(), UUID.randomUUID().toString());
        scope.set(current);
        write(current, parent, operation, "entry", () -> values.valueToTree(input), 0);
        long start = System.nanoTime();
        try {
            T result = call.run();
            write(current, parent, operation, "result", () -> values.valueToTree(result), System.nanoTime() - start);
            return result;
        } catch (Exception failure) {
            write(current, parent, operation, "failure", () -> JSON.valueToTree(failure.toString()),
                    System.nanoTime() - start);
            throw failure;
        } finally {
            scope.set(parent);
        }
    }

    private void write(Scope current, Scope parent, String operation, String event,
                       Supplier<JsonNode> value, long nanos) {
        try {
            var entry = JSON.createObjectNode().put("executionId", current.executionId())
                    .put("callId", current.callId()).put("parentCallId", parent.callId())
                    .put("operationId", operation).put("event", event).put("elapsedNanos", nanos);
            entry.set("value", value.get());
            CALLS.info(JSON.writeValueAsString(entry));
        } catch (Exception failure) {
            System.err.println("Inspection failed: " + failure);
        }
    }
}
