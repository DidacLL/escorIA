package escoria.protocol;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.channels.GatheringByteChannel;
import java.nio.channels.ReadableByteChannel;
import java.nio.channels.WritableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Objects;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Local IPC framing and endpoint resolution between the resident Core and local clients.
 *
 * <p>Uses OS-native Unix domain sockets ({@code AF_UNIX}) scoped to the escorIA root directory
 * rather than a hardcoded TCP port. Each message is transmitted in a single framed write:
 * a 4-byte big-endian length prefix followed by that many UTF-8 JSON bytes. JSON conversion
 * happens strictly at the Core/client boundary, never during in-memory Operation execution.
 */
public class LocalProtocol {

    private static final String SOCKET_FILE_NAME = "core.sock";
    // Windows AF_UNIX sun_path limit is 108 bytes including null terminator; leave margin.
    private static final int MAX_UNIX_SOCKET_PATH_BYTES = 100;

    private static final ObjectMapper mapper =
        JsonMapper.builder().build();

    /** Returns the default {@code AF_UNIX} socket path for {@link ApplicationPaths#ROOT}. */
    public static Path defaultSocketPath() {
        return socketPath(ApplicationPaths.ROOT);
    }

    /**
     * Resolves the deterministic {@code AF_UNIX} socket path for the given escorIA root directory.
     *
     * <p>Places {@code core.sock} directly inside {@code root} whenever its path fits within the
     * OS Unix-domain socket path limit; otherwise maps the normalized root deterministically into
     * the system temporary directory so independent processes with the same root always agree.
     */
    public static Path socketPath(Path root) {
        Path normalized = Objects.requireNonNull(root, "root").toAbsolutePath().normalize();
        Path direct = normalized.resolve(SOCKET_FILE_NAME);
        if (direct.toString().getBytes(StandardCharsets.UTF_8).length <= MAX_UNIX_SOCKET_PATH_BYTES) {
            return direct;
        }
        String canonical = isWindows()
            ? normalized.toString().toLowerCase(Locale.ROOT)
            : normalized.toString();
        String hash = shortHash(canonical);
        return Path.of(System.getProperty("java.io.tmpdir")).resolve("escoria-" + hash + ".sock");
    }

    /** Reads one length-prefixed JSON message from a channel and decodes it as {@code type}. */
    public static <T> T read(
        ReadableByteChannel channel,
        Class<T> type
    ) throws IOException {
        ByteBuffer header = ByteBuffer.allocate(4);
        readFully(channel, header);
        header.flip();
        int length = header.getInt();
        if (length < 0) {
            throw new IOException("Invalid message length");
        }
        byte[] data = new byte[length];
        readFully(channel, ByteBuffer.wrap(data));
        return mapper.readValue(data, type);
    }

    /** Encodes {@code message} as UTF-8 JSON and writes length + payload in one framed transfer. */
    public static void write(
        WritableByteChannel channel,
        Object message
    ) throws IOException {
        byte[] data = mapper.writeValueAsBytes(message);
        if (channel instanceof GatheringByteChannel gathering) {
            ByteBuffer header = ByteBuffer.allocate(4);
            header.putInt(data.length).flip();
            ByteBuffer payload = ByteBuffer.wrap(data);
            ByteBuffer[] frames = { header, payload };
            while (header.hasRemaining() || payload.hasRemaining()) {
                gathering.write(frames);
            }
            return;
        }
        ByteBuffer frame = ByteBuffer.allocate(4 + data.length);
        frame.putInt(data.length);
        frame.put(data);
        frame.flip();
        while (frame.hasRemaining()) {
            channel.write(frame);
        }
    }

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

    /** Encodes {@code message} as UTF-8 JSON and writes length + payload in one single write call. */
    public static void write(
        OutputStream output,
        Object message
    ) throws IOException {
        byte[] data = mapper.writeValueAsBytes(message);
        byte[] frame = new byte[4 + data.length];
        frame[0] = (byte) (data.length >>> 24);
        frame[1] = (byte) (data.length >>> 16);
        frame[2] = (byte) (data.length >>> 8);
        frame[3] = (byte) data.length;
        System.arraycopy(data, 0, frame, 4, data.length);
        output.write(frame);
        output.flush();
    }

    private static void readFully(ReadableByteChannel channel, ByteBuffer buffer) throws IOException {
        while (buffer.hasRemaining()) {
            int n = channel.read(buffer);
            if (n < 0) {
                throw new EOFException("Connection closed while reading frame");
            }
        }
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    private static String shortHash(String input) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 8);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }
}
