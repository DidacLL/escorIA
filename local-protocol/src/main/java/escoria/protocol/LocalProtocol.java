package escoria.protocol;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

public class LocalProtocol {

    public static final int PORT = 8765;

    private static final ObjectMapper mapper =
        JsonMapper.builder().build();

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
