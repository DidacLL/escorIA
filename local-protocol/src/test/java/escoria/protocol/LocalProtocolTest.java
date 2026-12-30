package escoria.protocol;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.EOFException;
import tools.jackson.databind.json.JsonMapper;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalProtocolTest {
    @TempDir Path temp;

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

    @Test
    void failedRequestDoesNotDisconnectAReplacementConnection() throws Exception {
        Path oldPath = temp.resolve("old.sock");
        Path nextPath = temp.resolve("next.sock");
        var oldServer = ServerSocketChannel.open(java.net.StandardProtocolFamily.UNIX);
        var nextServer = ServerSocketChannel.open(java.net.StandardProtocolFamily.UNIX);
        oldServer.bind(UnixDomainSocketAddress.of(oldPath));
        nextServer.bind(UnixDomainSocketAddress.of(nextPath));
        var oldRequestRead = new CountDownLatch(1);
        var nextRequestRead = new CountDownLatch(1);
        var serverFailure = new AtomicReference<Throwable>();
        var client = new CoreClient();
        try {
            Thread oldPeer = new Thread(() -> {
                try (SocketChannel peer = oldServer.accept()) {
                    LocalProtocol.read(peer, Request.class);
                    oldRequestRead.countDown();
                    // The client replaces this channel; closing the accepted peer makes its
                    // in-flight response read fail after the replacement has been installed.
                    Thread.sleep(100);
                } catch (Throwable failure) {
                    serverFailure.compareAndSet(null, failure);
                }
            });
            Thread nextPeer = new Thread(() -> {
                try (SocketChannel peer = nextServer.accept()) {
                    LocalProtocol.read(peer, Request.class);
                    nextRequestRead.countDown();
                    LocalProtocol.write(peer, new Response(JsonMapper.builder().build().valueToTree(true), null));
                } catch (Throwable failure) {
                    serverFailure.compareAndSet(null, failure);
                }
            });
            oldPeer.start();
            nextPeer.start();
            client.connect(oldPath);
            var requestFailure = new AtomicReference<Throwable>();
            Thread request = new Thread(() -> {
                try {
                    client.ping();
                } catch (Throwable failure) {
                    requestFailure.set(failure);
                }
            });
            request.start();
            assertTrue(oldRequestRead.await(5, TimeUnit.SECONDS));
            client.connect(nextPath);
            request.join(5_000);
            assertTrue(requestFailure.get() instanceof IOException);
            assertTrue(client.ping(), "The replacement socket must remain connected after the old request fails");
            assertTrue(nextRequestRead.await(5, TimeUnit.SECONDS));
            oldPeer.join(5_000);
            nextPeer.join(5_000);
            assertNull(serverFailure.get());
        } finally {
            client.disconnect();
            oldServer.close();
            nextServer.close();
        }
    }
}
