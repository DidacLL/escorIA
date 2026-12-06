package escoria.protocol;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.EOFException;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static escoria.protocol.LocalProtocol.*;
import static org.junit.jupiter.api.Assertions.*;

class LocalProtocolTest {
    private Socket frontendSocket;
    private Socket coreSocket;
    private LocalProtocol frontend;
    private LocalProtocol core;

    @BeforeEach
    void connect() throws IOException {
        var loopback = InetAddress.getLoopbackAddress();
        try (var listener = new ServerSocket(0, 1, loopback)) {
            frontendSocket = new Socket(loopback, listener.getLocalPort());
            coreSocket = listener.accept();
        }
        frontendSocket.setSoTimeout(5000);
        coreSocket.setSoTimeout(5000);
        frontend = new LocalProtocol(frontendSocket);
        core = new LocalProtocol(coreSocket);
    }

    @AfterEach
    void disconnect() throws IOException {
        try {
            coreSocket.close();
        } finally {
            frontendSocket.close();
        }
    }

    @Test
    void preservesIdsAcrossAnEventAndReversedReplies() throws IOException {
        ObjectNode params = JsonNodeFactory.instance.objectNode().put("text", "línia\n📁");
        frontend.write(request("r1", "operation.invoke", params));
        frontend.write(request("r2", "execution.inspect", params));
        ObjectNode first = core.read();
        ObjectNode second = core.read();
        assertEquals(params, requireObject(first, "params"));
        assertEquals("execution.inspect", requireText(second, "method"));
        ObjectNode data = JsonNodeFactory.instance.objectNode().put("executionId", "e1");
        core.write(failure(requireText(second, "id"), "Unknown execution"));
        core.write(event("execution.changed", data));
        core.write(success(requireText(first, "id"), data));
        coreSocket.shutdownOutput();

        ObjectNode failed = frontend.read();
        assertEquals("r2", failed.path("id").textValue());
        assertTrue(failed.path("ok").isBoolean());
        assertFalse(failed.path("ok").booleanValue());
        assertEquals("Unknown execution", failed.path("error").path("message").textValue());
        ObjectNode notification = frontend.read();
        assertEquals("execution.changed", requireText(notification, "name"));
        assertEquals(data, requireObject(notification, "data"));
        ObjectNode result = frontend.read();
        assertEquals("r1", requireText(result, "id"));
        assertTrue(result.path("ok").booleanValue());
        assertEquals(data, requireObject(result, "result"));
        assertNull(frontend.read());
    }

    @Test
    void consumesOneTerminatedUtf8ObjectAtATime() throws IOException {
        var output = frontendSocket.getOutputStream();
        byte[] wire = "{\"id\":\"🚀\"}\r\n[]\n{} {}\n{\"id\":1,\"id\":2}\n".getBytes(StandardCharsets.UTF_8);
        for (byte value : wire) {
            output.write(value);
        }
        output.write(new byte[]{'{', '"', (byte) 0xff, '"', ':', '1', '}', '\n'});
        output.write("{}".getBytes(StandardCharsets.UTF_8));
        frontendSocket.shutdownOutput();
        assertEquals("🚀", requireText(core.read(), "id"));
        assertThrows(IOException.class, core::read); // array
        assertThrows(IOException.class, core::read); // two objects
        assertThrows(IOException.class, core::read); // ambiguous ID
        assertThrows(CharacterCodingException.class, core::read);
        assertThrows(EOFException.class, core::read);
    }

    @Test
    void concurrentWritesRemainWholeFrames() throws Exception {
        String text = "é".repeat(8192);
        Set<String> ids = new HashSet<>();
        try (var writers = Executors.newVirtualThreadPerTaskExecutor()) {
            var writes = new ArrayList<Future<Void>>();
            for (int i = 0; i < 16; i++) {
                String id = "r" + i;
                writes.add(writers.submit(() -> {
                    core.write(success(id, JsonNodeFactory.instance.textNode(text)));
                    return null;
                }));
            }
            for (int i = 0; i < writes.size(); i++) {
                ObjectNode message = frontend.read();
                assertEquals(text, requireText(message, "result"));
                assertTrue(ids.add(requireText(message, "id")));
            }
            for (var write : writes) {
                write.get();
            }
        }
    }
}
