package org.escoria.core;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.function.Consumer;

import static org.escoria.protocol.LocalProtocol.*;

/** Serves the resident application over local TCP; JSON is confined to this boundary. */
public final class CoreServer implements AutoCloseable {
    private final Core core;
    private final ServerSocket server;
    private final ExecutorService connections = Executors.newThreadPerTaskExecutor(
            Thread.ofPlatform().name("core-connection-", 0).factory());
    private final ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    private final Set<Socket> sockets = ConcurrentHashMap.newKeySet();

    public CoreServer(Core core, int port) throws IOException {
        this.core = core;
        server = new ServerSocket(port, 50, InetAddress.getLoopbackAddress());
    }
    public int port() { return server.getLocalPort(); }
    public void serve() throws IOException {
        while (!server.isClosed()) {
            try {
                Socket socket = server.accept();
                sockets.add(socket);
                connections.submit(() -> serve(socket));
            }
            catch (SocketException ex) { if (!server.isClosed()) throw ex; }
        }
    }
    private void serve(Socket socket) {
        try (socket;
             var in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
             var out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))) {
            String line = in.readLine();
            if (line == null) return;
            try {
                Request request = json.readValue(line, Request.class);
                if ("register".equals(request.action())) { register(socket, in, out); return; }
                line = json.writeValueAsString(new Response(true, handle(request), null));
            } catch (Exception ex) { line = json.writeValueAsString(new Response(false, null, stackTrace(ex))); }
            out.write(line); out.newLine(); out.flush();
        } catch (IOException ignored) { /* Disconnecting a frontend does not interrupt work. */ }
        finally { sockets.remove(socket); }
    }
    private Object handle(Request request) throws ReflectiveOperationException, IOException {
        return switch (request.action()) {
            case "operations" -> core.operations();
            case "execute" -> {
                var type = core.operationClass(request.operation());
                JavaType contract = json.getTypeFactory().constructType(type).findSuperType(Operation.class);
                Object input = json.convertValue(request.input(), contract.containedTypeOrUnknown(0));
                yield execute(core.createOperation(request.operation()), input).toString();
            }
            case "execution" -> execution(UUID.fromString(request.execution()), true);
            case "executions" -> core.executions().stream().map(id -> execution(id, false)).toList();
            case "compile" -> {
                var diagnostics = new StringWriter();
                boolean compiled = core.compile(request.operation(), (String) request.input(), diagnostics);
                yield java.util.Map.of("compiled", compiled, "diagnostics", diagnostics.toString());
            }
            case "routines" -> core.routines();
            case "routine" -> core.routine(request.operation());
            case "saveRoutine" -> { core.saveRoutine(json.convertValue(request.input(), Routine.class)); yield true; }
            case "compileRoutine" -> {
                var diagnostics = new StringWriter();
                boolean compiled = core.compileRoutine(request.operation(), diagnostics);
                yield java.util.Map.of("compiled", compiled, "diagnostics", diagnostics.toString());
            }
            case "reply" -> { core.reply(request.id(), request.input()); yield true; }
            default -> throw new IllegalArgumentException("Unknown request: " + request.action());
        };
    }

    /** Each frontend has its own writer. Enqueueing never waits for a socket write. */
    private void register(Socket socket, BufferedReader in, BufferedWriter out) throws IOException {
        write(out, new Response(true, true, null));
        var events = new LinkedBlockingQueue<Event>();
        Consumer<Event> listener = events::add;
        core.addInteractionListener(listener);
        Future<?> writer = null;
        try {
            writer = connections.submit(() -> {
                try {
                    while (!Thread.currentThread().isInterrupted()) write(out, events.take());
                } catch (IOException | InterruptedException ignored) {
                    try { socket.close(); } catch (IOException ignoredClose) { }
                    Thread.currentThread().interrupt();
                }
            });
            while (in.readLine() != null) { }
        } finally {
            core.removeInteractionListener(listener);
            if (writer != null) writer.cancel(true);
        }
    }
    private void write(BufferedWriter out, Object value) throws IOException {
        out.write(json.writeValueAsString(value)); out.newLine(); out.flush();
    }
    @SuppressWarnings("unchecked")
    private <I, O> UUID execute(Operation<I, O> operation, Object input) { return core.execute(operation, (I) input); }
    private Execution execution(UUID id, boolean includeResult) {
        CompletableFuture<?> future = core.execution(id);
        String operation = core.operation(id);
        if (!future.isDone()) return new Execution(id.toString(), operation, "running", null, null);
        if (!includeResult) return new Execution(id.toString(), operation, future.isCompletedExceptionally() ? "failed" : "completed", null, null);
        try { return new Execution(id.toString(), operation, "completed", future.join(), null); }
        catch (CompletionException ex) { return new Execution(id.toString(), operation, "failed", null, stackTrace(ex.getCause())); }
    }
    private static String stackTrace(Throwable error) {
        var text = new StringWriter(); error.printStackTrace(new PrintWriter(text)); return text.toString();
    }
    @Override public void close() throws IOException {
        server.close();
        for (Socket socket : sockets) try { socket.close(); } catch (IOException ignored) { }
        connections.shutdownNow();
    }
}
