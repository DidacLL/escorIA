package witness.protocol;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jdk8.Jdk8Module;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.io.*;
import java.net.*;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

import static java.nio.charset.StandardCharsets.UTF_8;

public final class Wire {
    public static final ObjectMapper JSON =
            new ObjectMapper().registerModules(new Jdk8Module(), new JavaTimeModule());
    public static final InetAddress LOOPBACK = InetAddress.getLoopbackAddress();

    public static Path data() {
        return Path.of(System.getenv("LOCALAPPDATA"), System.getenv("ESCORIA_WITNESS_RUN"));
    }

    public static void check(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }

    public static BufferedReader reader(Socket socket) throws IOException {
        return new BufferedReader(new InputStreamReader(socket.getInputStream(), UTF_8));
    }

    public static BufferedWriter writer(Socket socket) throws IOException {
        return new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), UTF_8));
    }

    public static void send(BufferedWriter writer, Object value) throws IOException {
        writer.write(JSON.writeValueAsString(value));
        writer.newLine();
        writer.flush();
    }

    public static JsonNode request(int port, String method, Object params) throws IOException {
        String id = UUID.randomUUID().toString();
        try (var socket = new Socket()) {
            socket.connect(new InetSocketAddress(LOOPBACK, port), 1000);
            socket.setSoTimeout(3000);
            send(writer(socket), Map.of("kind", "request", "id", id, "method", method, "params", params));
            JsonNode reply = JSON.readTree(reader(socket).readLine());
            check("response".equals(reply.path("kind").asText()) && id.equals(reply.path("id").asText()),
                    "response correlation");
            return reply;
        }
    }

    private Wire() {}
}
