package escoria.dashboard;

import escoria.protocol.CoreClient;
import escoria.protocol.LocalProtocol;
import escoria.protocol.Request;
import escoria.protocol.Response;
import javafx.application.Platform;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class CoreRequestTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @TempDir Path temp;

    @BeforeAll
    static void startFx() throws InterruptedException {
        try {
            var ready = new CountDownLatch(1);
            Platform.startup(ready::countDown);
            assertTrue(ready.await(10, TimeUnit.SECONDS));
        } catch (IllegalStateException alreadyRunning) {
            // Toolkit started by another Dashboard test.
        }
    }

    @Test
    void blockedInspectionDoesNotDelayInteractiveRequestsAndOldQueuedTasksAreInvalidated() throws Exception {
        Path socket = LocalProtocol.socketPath(temp);
        var inspectionStarted = new CountDownLatch(1);
        var releaseInspection = new CountDownLatch(1);
        try (var server = ServerSocketChannel.open(StandardProtocolFamily.UNIX)) {
            server.bind(UnixDomainSocketAddress.of(socket));
            var acceptor = new Thread(() -> {
                while (server.isOpen()) {
                    try {
                        var client = server.accept();
                        var worker = new Thread(() -> serve(client, inspectionStarted, releaseInspection));
                        worker.setDaemon(true);
                        worker.start();
                    } catch (IOException stopped) {
                        return;
                    }
                }
            });
            acceptor.setDaemon(true);
            acceptor.start();
            CoreRequest.useSocket(socket);

            var slow = CoreRequest.createInspection(CoreClient::getRunSummaries);
            CoreRequest.execute(slow);
            assertTrue(inspectionStarted.await(5, TimeUnit.SECONDS));

            var queuedOldScope = CoreRequest.createInspection(CoreClient::getOperations);
            CoreRequest.execute(queuedOldScope);
            var interactive = CoreRequest.create(CoreClient::ping);
            CoreRequest.execute(interactive);
            assertTrue(interactive.get(5, TimeUnit.SECONDS));
            assertFalse(slow.isDone(), "The blocked history request must still be waiting");

            long generation = CoreRequest.connectionGeneration();
            CoreRequest.close();
            assertTrue(CoreRequest.connectionGeneration() > generation);
            assertThrows(ExecutionException.class, () -> slow.get(5, TimeUnit.SECONDS));
            assertThrows(ExecutionException.class, () -> queuedOldScope.get(5, TimeUnit.SECONDS));

            var reconnected = CoreRequest.create(CoreClient::ping);
            CoreRequest.execute(reconnected);
            assertTrue(reconnected.get(5, TimeUnit.SECONDS));
        } finally {
            releaseInspection.countDown();
            CoreRequest.useDefault();
            Files.deleteIfExists(socket);
        }
    }

    private static void serve(SocketChannel client, CountDownLatch inspectionStarted,
                              CountDownLatch releaseInspection) {
        try (client) {
            while (client.isOpen()) {
                var request = LocalProtocol.read(client, Request.class);
                Response response;
                if ("getRunSummaries".equals(request.method())) {
                    inspectionStarted.countDown();
                    releaseInspection.await();
                    response = new Response(JSON.valueToTree(List.of()), null);
                } else if (Request.PING.equals(request.method())) {
                    response = new Response(JSON.valueToTree(true), null);
                } else {
                    response = new Response(JSON.valueToTree(List.of()), null);
                }
                LocalProtocol.write(client, response);
            }
        } catch (IOException expectedDisconnect) {
            // Client closed on connection reset.
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
    }
}
