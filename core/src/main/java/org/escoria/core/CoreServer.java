package org.escoria.core;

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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.escoria.protocol.LocalProtocol.*;

/** Serves one JSON request per local connection; the Core owns the work itself. */
public final class CoreServer implements AutoCloseable {
    private final Core core;
    private final ServerSocket server;
    private final ExecutorService clients = Executors.newVirtualThreadPerTaskExecutor();

    public CoreServer(Core core, int port) throws IOException {
        this.core = core;
        server = new ServerSocket(port, 50, InetAddress.getLoopbackAddress());
    }

    public int port() { return server.getLocalPort(); }

    public void serve() throws IOException {
        while (!server.isClosed()) {
            try {
                Socket socket = server.accept();
                clients.submit(() -> handle(socket));
            } catch (SocketException ex) {
                if (!server.isClosed()) throw ex;
            }
        }
    }

    private void handle(Socket socket) {
        try (socket;
             var in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
             var out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))) {
            String line = in.readLine();
            if (line == null) return;
            Response response;
            try {
                Request request = JSON.readValue(line, Request.class);
                response = Response.success(switch (request.action()) {
                    case "operations" -> core.available();
                    case "execute" -> core.execute(request.operation(), request.value());
                    case "executions" -> core.executions();
                    case "execution" -> core.execution(request.execution());
                    case "questions" -> core.questions();
                    case "answer" -> { core.answer(request.question(), request.value().asText()); yield "answered"; }
                    default -> throw new IllegalArgumentException("Unknown action: " + request.action());
                });
            } catch (Exception ex) {
                response = Response.failure(ex.toString());
            }
            out.write(JSON.writeValueAsString(response));
            out.newLine();
            out.flush();
        } catch (IOException ignored) {
            // A frontend can disconnect at any time without stopping its execution in the Core.
        }
    }

    @Override public void close() throws IOException {
        server.close();
        clients.shutdownNow();
    }
}
