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
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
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
                response = new Response(true, handle(json.readValue(line, Request.class)), null);
                // Serialize before writing, so conversion errors can be reported to the client.
                line = json.writeValueAsString(response);
            } catch (Exception ex) {
                line = json.writeValueAsString(new Response(false, null, ex.toString()));
            }
            out.write(line);
            out.newLine();
            out.flush();
        } catch (IOException ignored) {
            // A disconnected frontend does not interrupt an Operation.
        }
    }

    private Object handle(Request request) {
        return switch (request.action()) {
            case "operations" -> core.operations().entrySet().stream().map(entry -> {
                JavaType contract = contract(entry.getValue());
                return new OperationInfo(entry.getKey(), contract.containedTypeOrUnknown(0).toCanonical(),
                        contract.containedTypeOrUnknown(1).toCanonical(), null);
            }).toList();
            case "execute" -> {
                Operation<?, ?> operation = core.operations().get(request.operation());
                if (operation == null) throw new IllegalArgumentException("Unknown Operation: " + request.operation());
                Object input = json.convertValue(request.input(), contract(operation).containedTypeOrUnknown(0));
                yield core.execute(request.operation(), input).toString();
            }
            case "execution" -> execution(UUID.fromString(request.execution()));
            case "executions" -> core.executions().keySet().stream().map(this::execution).toList();
            default -> throw new IllegalArgumentException("Unknown request: " + request.action());
        };
    }

    private JavaType contract(Operation<?, ?> operation) {
        return json.getTypeFactory().constructType(operation.getClass()).findSuperType(Operation.class);
    }

    private Execution execution(UUID id) {
        CompletableFuture<Object> future = core.execution(id);
        String operation = core.operation(id);
        if (!future.isDone()) return new Execution(id.toString(), operation, "running", null, null);
        try {
            return new Execution(id.toString(), operation, "completed", future.join(), null);
        } catch (CompletionException ex) {
            // Report the exception; Operation code determines its own behavior on failure.
            return new Execution(id.toString(), operation, "failed", null, ex.getCause().toString());
        }
    }

    @Override public void close() throws IOException {
        server.close();
        connections.shutdown();
    }
}
