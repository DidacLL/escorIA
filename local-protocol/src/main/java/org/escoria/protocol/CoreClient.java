package org.escoria.protocol;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import static org.escoria.protocol.LocalProtocol.*;

/** Communicates with a running Core. Each request is independent of its executions. */
public final class CoreClient {
    private final int port;
    private final ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    public CoreClient(int port) {
        this.port = port;
    }

    /** Sends Java request values and reads a Java response, converting only at the connection. */
    public Response request(Request request) throws IOException {
        try (var socket = new Socket(InetAddress.getLoopbackAddress(), port);
             var in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
             var out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))) {
            out.write(json.writeValueAsString(request));
            out.newLine();
            out.flush();
            String line = in.readLine();
            if (line == null) throw new EOFException("Core closed without a response");
            return json.readValue(line, Response.class);
        }
    }

    /** Register a frontend to receive messages until the returned socket is closed. */
    public Socket register(Consumer<Event> listener) throws IOException {
        Socket socket = new Socket(InetAddress.getLoopbackAddress(), port);
        try {
            var in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            var out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
            out.write(json.writeValueAsString(new Request("register", null, null, null)));
            out.newLine();
            out.flush();
            String line = in.readLine();
            if (line == null) throw new EOFException("Core closed without registering the frontend");
            Response response = json.readValue(line, Response.class);
            if (!response.success()) throw new IOException(response.error());
            Thread.ofVirtual().start(() -> {
                try (socket; in; out) {
                    String event;
                    while ((event = in.readLine()) != null) listener.accept(json.readValue(event, Event.class));
                } catch (IOException ignored) {
                    // Closing a frontend or stopping the Core ends this connection.
                }
            });
            return socket;
        } catch (IOException | RuntimeException ex) {
            socket.close();
            throw ex;
        }
    }

    /** Send an asynchronous request to the active frontends. */
    public CompletableFuture<Object> request(String type, Object value) {
        var reply = new CompletableFuture<Object>();
        Thread.ofVirtual().start(() -> {
            try {
                Response response = request(new Request("request", null, null, new Event(null, type, value)));
                if (!response.success()) throw new IOException(response.error());
                reply.complete(response.value());
            } catch (IOException | RuntimeException ex) {
                reply.completeExceptionally(ex);
            }
        });
        return reply;
    }

    /** Reply to a server-initiated request using its event id. */
    public void reply(String id, Object value) throws IOException {
        Response response = request(new Request("reply", null, null, id, value));
        if (!response.success()) throw new IOException(response.error());
    }

    /** Publish another kind of message to the active frontends. */
    public void publish(String type, Object value) throws IOException {
        Response response = request(new Request("publish", null, null, new Event(null, type, value)));
        if (!response.success()) throw new IOException(response.error());
    }

    /** Converts a returned value to the Java type expected by the caller. */
    public <T> T convert(Object value, Class<T> type) {
        return json.convertValue(value, type);
    }
}
