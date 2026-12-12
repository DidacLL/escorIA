package org.escoria.protocol;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

import static org.escoria.protocol.LocalProtocol.*;

/** A frontend can make independent requests without owning the Core's executions. */
public final class CoreClient {
    private final int port;

    public CoreClient(int port) {
        this.port = port;
    }

    public Response request(Request request) throws IOException {
        try (var socket = new Socket(InetAddress.getLoopbackAddress(), port);
             var in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
             var out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))) {
            out.write(JSON.writeValueAsString(request));
            out.newLine();
            out.flush();
            String line = in.readLine();
            if (line == null) throw new EOFException("Core closed without a response");
            return JSON.readValue(line, Response.class);
        }
    }
}
