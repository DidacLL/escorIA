package escoria.core;

import escoria.protocol.CoreClient;
import escoria.protocol.LocalProtocol;

import java.net.BindException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalIpcTransportTest {

    @TempDir Path tempDir;

    @Test
    void defaultCoreUsesUnixDomainSocketWithNoTcpPortAndCleansUpOnStop() throws Exception {
        Path root = tempDir.resolve("app");
        var core = new Core(root);
        core.start();
        Path socketPath = core.getSocketPath();
        try {
            assertNotNull(socketPath);
            assertTrue(Files.exists(socketPath), "AF_UNIX socket file should exist while Core is running");
            assertTrue(CoreServer.isEndpointOwned(socketPath));

            var client = new CoreClient();
            client.connect(socketPath);
            try {
                assertTrue(client.ping());
                assertFalse(client.getOperations().isEmpty());
                var document = client.getOperations().stream()
                    .filter(op -> op.className().equals("escoria.operations.document.DocumentTextExtract")).findFirst().orElseThrow();
                assertEquals(escoria.protocol.InputHint.FILE, document.inputType().fields().getFirst().inputHint());
                assertFalse(document.routine());
                var routine = client.getOperations().stream()
                    .filter(op -> op.className().equals("escoria.routines.extraction.LocateAndExtractRoutine")).findFirst().orElseThrow();
                assertTrue(routine.routine());
                var runId = client.run(
                    "escoria.operations.similarity.EditDistanceSimilarity",
                    Map.of("left", "escorIA", "right", "escoria"),
                    "ipc-test"
                );
                assertNotNull(runId);
            } finally {
                client.disconnect();
            }
        } finally {
            core.stop();
        }
        assertFalse(Files.exists(socketPath), "AF_UNIX socket file should be deleted on clean Core stop");
        assertFalse(CoreServer.isEndpointOwned(socketPath));
    }

    @Test
    void duplicateCoreFailsFastAndStaleSocketFileIsRecovered() throws Exception {
        Path root = tempDir.resolve("dup");
        var first = new Core(root);
        first.start();
        Path socketPath = first.getSocketPath();
        try {
            var duplicate = new Core(root);
            assertThrows(BindException.class, duplicate::start);
            assertTrue(Files.exists(socketPath));
            var client = new CoreClient();
            client.connect(socketPath);
            try {
                assertNotNull(client.getOperations());
            } finally {
                client.disconnect();
            }
            duplicate.stop();
            assertTrue(Files.exists(socketPath));
        } finally {
            first.stop();
        }

        // Simulate a stale core.sock file left behind after a hard kill.
        Files.createDirectories(socketPath.getParent());
        Files.writeString(socketPath, "stale");
        assertTrue(Files.exists(socketPath));

        var recovered = new Core(root);
        recovered.start();
        try {
            var client = new CoreClient();
            client.connect(recovered.getSocketPath());
            try {
                assertNotNull(client.getNotifications());
            } finally {
                client.disconnect();
            }
        } finally {
            recovered.stop();
        }
        assertFalse(Files.exists(socketPath));
    }

    @Test
    void deepRootPathFallsBackDeterministicallyUnderUnixPathLimit() throws Exception {
        Path deepRoot = tempDir
            .resolve("a_very_deep_nested_folder_segment_one_1234567890")
            .resolve("a_very_deep_nested_folder_segment_two_1234567890")
            .resolve("a_very_deep_nested_folder_segment_three_1234567890");
        Path resolved1 = LocalProtocol.socketPath(deepRoot);
        Path resolved2 = LocalProtocol.socketPath(deepRoot);
        assertEquals(resolved1, resolved2);
        assertTrue(resolved1.toString().length() <= 100, "Fallback path must fit Windows AF_UNIX limit: " + resolved1);

        var core = new Core(deepRoot);
        core.start();
        try {
            var client = new CoreClient();
            client.connect(core.getSocketPath());
            try {
                assertNotNull(client.getTriggers());
            } finally {
                client.disconnect();
            }
        } finally {
            core.stop();
        }
        assertFalse(Files.exists(resolved1));
    }

    @Test
    void unixDomainSocketHandlesLargePayloadAndLowLatencyRoundTrips() throws Exception {
        Path root = tempDir.resolve("perf");
        var core = new Core(root);
        core.start();
        try {
            var client = new CoreClient();
            client.connect(core.getSocketPath());
            try {
                // Warm up JVM & Jackson
                for (int i = 0; i < 30; i++) {
                    client.getNotifications();
                }

                // Measure 200 sequential round-trips over AF_UNIX single-buffer framing
                long[] samplesNs = new long[200];
                for (int i = 0; i < samplesNs.length; i++) {
                    long start = System.nanoTime();
                    client.getNotifications();
                    samplesNs[i] = System.nanoTime() - start;
                }
                Arrays.sort(samplesNs);
                double medianUs = samplesNs[samplesNs.length / 2] / 1_000.0;
                double p95Us = samplesNs[(int) (samplesNs.length * 0.95)] / 1_000.0;
                System.out.printf("AF_UNIX round-trip (n=200): median=%.1f us, p95=%.1f us%n", medianUs, p95Us);
                // Should never hit TCP Nagle/Delayed-ACK 40ms+ stalls
                assertTrue(p95Us < 20_000.0, "Expected sub-20ms p95 round-trip, got " + p95Us + " us");

                // Large 2 MiB payload check
                String big = "x".repeat(2 * 1024 * 1024);
                var runId = client.run(
                    "escoria.operations.similarity.ExactNormalizedSimilarity",
                    Map.of("left", big, "right", big),
                    "large-payload"
                );
                assertNotNull(runId);
            } finally {
                client.disconnect();
            }
        } finally {
            core.stop();
        }
    }
}
