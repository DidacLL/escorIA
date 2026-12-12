package org.escoria.protocol;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import static org.escoria.protocol.LocalProtocol.*;

/** A connection is used only for one request; executions live in the Core. */
public final class CoreClient {
    private final int port;
    public CoreClient(int port) { this.port = port; }
    public Response request(Request request) throws IOException {
        try (var socket = new Socket(InetAddress.getLoopbackAddress(), port);
             var in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
             var out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))) {
            out.write(JSON.writeValueAsString(request)); out.newLine(); out.flush();
            String line = in.readLine();
            if (line == null) throw new EOFException("Core closed without a response");
            return JSON.readValue(line, Response.class);
        }
    }
}
