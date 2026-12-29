package escoria.protocol;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.EOFException;
import tools.jackson.databind.json.JsonMapper;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LocalProtocolTest {
    @Test
    void readsConsecutiveFramesWithoutClosingTheChannel() throws IOException {
        var output = new ByteArrayOutputStream();
        var writer = Channels.newChannel(output);
        String large = "escorIA".repeat(20_000);
        var mapper = JsonMapper.builder().build();
        LocalProtocol.write(writer, new Request("first", mapper.valueToTree(large)));
        LocalProtocol.write(writer, new Request("second", null));
        var reader = Channels.newChannel(new ByteArrayInputStream(output.toByteArray()));
        var first = LocalProtocol.read(reader, Request.class);
        assertEquals("first", first.method());
        assertEquals(large, first.arguments().asString());
        assertEquals("second", LocalProtocol.read(reader, Request.class).method());
    }

    @Test
    void truncatedLargeAnnouncementDoesNotAllocateAnnouncedPayload() {
        byte[] header = ByteBuffer.allocate(Integer.BYTES).putInt(Integer.MAX_VALUE).array();
        var reader = Channels.newChannel(new ByteArrayInputStream(header));
        assertThrows(EOFException.class, () -> LocalProtocol.read(reader, Request.class));
    }
}
