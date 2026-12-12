package org.escoria.core;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import static org.escoria.protocol.LocalProtocol.*;

public final class CoreServer implements AutoCloseable {
    private final Core core;
    private final ServerSocket server;
    private final ExecutorService clients = Executors.newVirtualThreadPerTaskExecutor();
    public CoreServer(Core core,int port) throws IOException { this.core=core; server=new ServerSocket(port,50,InetAddress.getLoopbackAddress()); }
    public int port() { return server.getLocalPort(); }
    public void serve() throws IOException {
        while (!server.isClosed()) {
            try { Socket socket=server.accept(); clients.submit(() -> handle(socket)); }
            catch (SocketException e) { if (!server.isClosed()) throw e; }
        }
    }
    private void handle(Socket socket) {
        try (socket; var in=new BufferedReader(new InputStreamReader(socket.getInputStream(),StandardCharsets.UTF_8)); var out=new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(),StandardCharsets.UTF_8))) {
            Response response;
            try {
                String line=in.readLine(); if(line==null) return;
                Request request=JSON.readValue(line,Request.class);
                response=Response.success(switch(request.action()) {
                    case "operations" -> core.available();
                    case "execute" -> core.execute(request.operation(),request.value());
                    case "executions" -> core.executions();
                    case "execution" -> core.execution(request.execution());
                    case "questions" -> core.questions();
                    case "answer" -> { core.answer(request.question(),request.value().asText()); yield "answered"; }
                    default -> throw new IllegalArgumentException("Unknown action " + request.action());
                });
            } catch (Exception e) { response=Response.failure(e.toString()); }
            out.write(JSON.writeValueAsString(response)); out.newLine(); out.flush();
        } catch (IOException ignored) { /* A disconnected frontend does not affect execution. */ }
    }
    public void close() throws IOException { server.close(); clients.shutdownNow(); }
}
