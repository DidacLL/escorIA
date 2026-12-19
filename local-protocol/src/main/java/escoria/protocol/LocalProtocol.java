package escoria.protocol;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Wire framing for local loopback TCP communication between Core and frontends.
 *
 * <p>Each message is a 4-byte big-endian length prefix followed by that many UTF-8 JSON bytes.
 * JSON conversion happens strictly here and at the Core/client boundary, never during computation.
 */
public class LocalProtocol {

    /** Default loopback TCP port listened on by {@code CoreServer}. */
    public static final int PORT = 8765;

    private static final ObjectMapper mapper =
        JsonMapper.builder().build();

    /** Reads one length-prefixed JSON message from {@code input} and decodes it as {@code type}. */
    public static <T> T read(
        InputStream input,
        Class<T> type
    ) throws IOException {

        var stream = new DataInputStream(input);

        int length = stream.readInt();

        if (length < 0) {
            throw new IOException("Invalid message length");
        }

        byte[] data = new byte[length];
        stream.readFully(data);

        return mapper.readValue(data, type);
    }

    /** Encodes {@code message} as UTF-8 JSON and writes it with a 4-byte length prefix. */
    public static void write(
        OutputStream output,
        Object message
    ) throws IOException {

        byte[] data = mapper.writeValueAsBytes(message);

        var stream = new DataOutputStream(output);

        stream.writeInt(data.length);
        stream.write(data);
        stream.flush();
    }
}
