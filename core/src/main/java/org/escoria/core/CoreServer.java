package org.escoria.core;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.escoria.protocol.LocalProtocol.*;

/** Serves the Core over local TCP; JSON conversion is confined to this boundary. */
public final class CoreServer implements AutoCloseable {
    private final Core core;
    private final ServerSocket server;
    private final ExecutorService connections = Executors.newVirtualThreadPerTaskExecutor();
    private final ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    private final Object frontendLock = new Object();
    private final Map<Socket, BufferedWriter> frontends = new LinkedHashMap<>();
    private final Map<String, Event> pendingEvents = new LinkedHashMap<>();
    private final Map<String, CompletableFuture<String>> answers = new LinkedHashMap<>();

    public CoreServer(Core core, int port) throws IOException {
        this.core = core;
        server = new ServerSocket(port, 50, InetAddress.getLoopbackAddress());
    }

    public int port() { return server.getLocalPort(); }

    /** Remains available independently of individual connections. */
    public void serve() throws IOException {
        while (!server.isClosed()) {
            try {
                Socket socket = server.accept();
                connections.submit(() -> serve(socket));
            } catch (SocketException ex) {
                if (!server.isClosed()) throw ex;
            }
        }
    }

    private void serve(Socket socket) {
        try (socket;
             var in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
             var out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))) {
            String line = in.readLine();
            if (line == null) return;
            Response response;
            try {
                Request request = json.readValue(line, Request.class);
                if ("register".equals(request.action())) {
                    register(socket, in, out);
                    return;
                }
                response = new Response(true, handle(request), null);
                // Serialize before writing, so conversion errors can be reported to the client.
                line = json.writeValueAsString(response);
            } catch (Exception ex) {
                line = json.writeValueAsString(new Response(false, null, stackTrace(ex)));
            }
            out.write(line);
            out.newLine();
            out.flush();
        } catch (IOException ignored) {
            // A disconnected frontend does not interrupt an Operation.
        }
    }

    private Object handle(Request request) throws ReflectiveOperationException {
        return switch (request.action()) {
            case "operations" -> core.operationClasses().stream().map(type -> {
                JavaType contract = contract(type);
                return new OperationInfo(type.getName(),
                        contract.containedTypeOrUnknown(0).toCanonical(),
                        contract.containedTypeOrUnknown(1).toCanonical(), interfaces(type), null);
            }).toList();
            case "execute" -> {
                Class<? extends Operation<?, ?>> type = core.operationClasses().stream()
                        .filter(candidate -> candidate.getName().equals(request.operation()))
                        .findFirst().orElseThrow(() -> new IllegalArgumentException("Unknown Operation: " + request.operation()));
                Object input = json.convertValue(request.input(), contract(type).containedTypeOrUnknown(0));
                Operation<?, ?> operation = type.getConstructor().newInstance();
                core.add(operation);
                yield execute(operation, input).toString();
            }
            case "execution" -> execution(UUID.fromString(request.execution()));
            case "executions" -> core.executions().keySet().stream().map(this::execution).toList();
            case "requestText" -> requestText((String) request.input());
            case "answer" -> { answer(request.id(), (String) request.input()); yield true; }
            case "publish" -> { broadcast(json.convertValue(request.input(), Event.class)); yield true; }
            default -> throw new IllegalArgumentException("Unknown request: " + request.action());
        };
    }

    /** Register a live frontend and replay text requests that still await an answer. */
    private void register(Socket socket, BufferedReader in, BufferedWriter out) throws IOException {
        try {
            synchronized (frontendLock) {
                write(out, new Response(true, true, null));
                frontends.put(socket, out);
                for (Event event : pendingEvents.values()) write(out, event);
            }
            // The connection stays open until that frontend disconnects.
            while (in.readLine() != null) { }
        } finally {
            synchronized (frontendLock) { frontends.remove(socket); }
        }
    }

    private String requestText(String text) {
        String id = UUID.randomUUID().toString();
        var answer = new CompletableFuture<String>();
        synchronized (frontendLock) {
            answers.put(id, answer);
            Event event = new Event(id, "text", text);
            pendingEvents.put(id, event);
            broadcast(event);
        }
        try {
            return answer.join();
        } finally {
            synchronized (frontendLock) {
                answers.remove(id);
                pendingEvents.remove(id);
            }
        }
    }

    private void answer(String id, String text) {
        synchronized (frontendLock) {
            CompletableFuture<String> answer = answers.get(id);
            if (answer == null || !answer.complete(text)) {
                throw new IllegalArgumentException("Unknown or answered request: " + id);
            }
            pendingEvents.remove(id);
            broadcast(new Event(id, "answered", null));
        }
    }

    /** Any local sender can publish an event without a frontend-specific dependency. */
    private void broadcast(Event event) {
        synchronized (frontendLock) {
            for (var entry : new ArrayList<>(frontends.entrySet())) {
                try {
                    write(entry.getValue(), event);
                } catch (IOException ex) {
                    frontends.remove(entry.getKey());
                    try { entry.getKey().close(); } catch (IOException ignored) { }
                }
            }
        }
    }

    private void write(BufferedWriter out, Object value) throws IOException {
        out.write(json.writeValueAsString(value));
        out.newLine();
        out.flush();
    }

    // Only the TCP boundary converts an untyped received value to an Operation's Java input type.
    @SuppressWarnings("unchecked")
    private <I, O> UUID execute(Operation<I, O> operation, Object input) {
        return core.execute(operation, (I) input);
    }

    /** Return the Java interfaces actually implemented, including inherited ones. */
    private static java.util.List<String> interfaces(Class<?> type) {
        Set<Class<?>> found = new LinkedHashSet<>();
        collectInterfaces(type, found);
        return found.stream().map(Class::getName).toList();
    }

    private static void collectInterfaces(Class<?> type, Set<Class<?>> found) {
        if (type == null) return;
        for (Class<?> item : type.getInterfaces()) {
            if (found.add(item)) collectInterfaces(item, found);
        }
        collectInterfaces(type.getSuperclass(), found);
    }

    private JavaType contract(Class<? extends Operation<?, ?>> type) {
        return json.getTypeFactory().constructType(type).findSuperType(Operation.class);
    }

    private Execution execution(UUID id) {
        CompletableFuture<?> future = core.execution(id);
        String operation = core.operation(id).getClass().getName();
        if (!future.isDone()) return new Execution(id.toString(), operation, "running", null, null);
        try {
            return new Execution(id.toString(), operation, "completed", future.join(), null);
        } catch (CompletionException ex) {
            // Report the original exception without choosing how an Operation handles failure.
            return new Execution(id.toString(), operation, "failed", null, stackTrace(ex.getCause()));
        }
    }

    private static String stackTrace(Throwable error) {
        var text = new StringWriter();
        error.printStackTrace(new PrintWriter(text));
        return text.toString();
    }

    @Override public void close() throws IOException {
        server.close();
        synchronized (frontendLock) {
            for (CompletableFuture<String> answer : answers.values()) {
                answer.completeExceptionally(new IOException("Core server stopped"));
            }
            for (Socket frontend : new ArrayList<>(frontends.keySet())) {
                try { frontend.close(); } catch (IOException ignored) { }
            }
            frontends.clear();
        }
        connections.shutdownNow();
    }
}
