package escoria.protocol;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;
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

import tools.jackson.core.exc.JacksonIOException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Local IPC framing and endpoint resolution between the resident Core and local clients.
 *
 * <p>Uses OS-native Unix domain sockets ({@code AF_UNIX}) scoped to the escorIA root directory.
 * Each message is transmitted in a single framed gathering write: a 4-byte big-endian length
 * prefix followed by that many UTF-8 JSON bytes. JSON conversion happens strictly at the
 * Core/client boundary, never during in-memory Operation execution.
 */
public class LocalProtocol {

    private static final String SOCKET_FILE_NAME = "core.sock";
    private static final int EAGER_FRAME_BYTES = 64 * 1024;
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
        if (length <= EAGER_FRAME_BYTES) {
            byte[] data = new byte[length];
            readFully(channel, ByteBuffer.wrap(data));
            return mapper.readValue(data, type);
        }
        // Large messages are parsed directly from the frame, avoiding allocation based only on
        // an untrusted length header while preserving legitimate large computational payloads.
        var frame = new FrameInputStream(channel, length);
        try {
            T result = mapper.readValue(frame, type);
            frame.drain();
            return result;
        } catch (JacksonIOException failure) {
            if (failure.getCause() instanceof IOException io) {
                throw io;
            }
            drainQuietly(frame, failure);
            throw failure;
        } catch (RuntimeException failure) {
            drainQuietly(frame, failure);
            throw failure;
        }
    }

    private static void drainQuietly(FrameInputStream frame, Throwable primary) {
        try {
            frame.drain();
        } catch (IOException cleanup) {
            primary.addSuppressed(cleanup);
        }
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

    private static final class FrameInputStream extends InputStream {
        private final ReadableByteChannel channel;
        private int remaining;
        private final byte[] one = new byte[1];

        private FrameInputStream(ReadableByteChannel channel, int length) {
            this.channel = channel;
            this.remaining = length;
        }

        @Override
        public int read(byte[] destination, int offset, int count) throws IOException {
            Objects.checkFromIndexSize(offset, count, destination.length);
            if (count == 0) return 0;
            if (remaining == 0) return -1;
            var buffer = ByteBuffer.wrap(destination, offset, Math.min(count, remaining));
            int read;
            do {
                read = channel.read(buffer);
            } while (read == 0);
            if (read < 0) throw new EOFException("Connection closed while reading frame");
            remaining -= read;
            return read;
        }

        @Override
        public int read() throws IOException {
            return read(one, 0, 1) == -1 ? -1 : one[0] & 0xFF;
        }

        private void drain() throws IOException {
            if (remaining == 0) return;
            byte[] buffer = new byte[8192];
            while (remaining > 0) {
                read(buffer, 0, buffer.length);
            }
        }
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
