package escoria.application;

import escoria.core.Core;

import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.ServerSocketChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LauncherTest {

    @TempDir Path tempDir;

    @Test
    void startsCoreThenOpensDashboardInTrayMode() throws Exception {
        Path coreExe = tempDir.resolve("escorIA-core.exe");
        Path companionExe = tempDir.resolve("escorIA-companion.exe");
        Path dashboardExe = tempDir.resolve("escorIA-dashboard.exe");
        var started = new ArrayList<Path>();
        var flags = new ArrayList<List<String>>();
        var coreReady = new AtomicBoolean(false);

        boolean launched = Launcher.launch(
            tempDir, coreExe, companionExe, dashboardExe, List.of(),
            coreReady::get,
            (exe, dir, args) -> {
                started.add(exe);
                flags.add(List.of(args));
                if (exe.equals(coreExe)) coreReady.set(true);
            },
            Duration.ofSeconds(2), Duration.ofMillis(10)
        );

        assertTrue(launched);
        assertEquals(List.of(coreExe, dashboardExe), started);
        assertEquals(List.of(List.of(), List.of("--tray")), flags);
    }

    @Test
    void alreadyRunningCoreCanOpenCompanionOrDashboardIndependently() throws Exception {
        Path coreExe = tempDir.resolve("escorIA-core.exe");
        Path companionExe = tempDir.resolve("escorIA-companion.exe");
        Path dashboardExe = tempDir.resolve("escorIA-dashboard.exe");
        var started = new ArrayList<Path>();
        Launcher.ProcessStarter starter = (exe, dir, args) -> started.add(exe);

        assertTrue(Launcher.launch(tempDir, coreExe, companionExe, dashboardExe,
            List.of("--companion"), () -> true, starter, Duration.ofSeconds(1), Duration.ofMillis(10)));
        assertTrue(Launcher.launch(tempDir, coreExe, companionExe, dashboardExe,
            List.of(), () -> true, starter, Duration.ofSeconds(1), Duration.ofMillis(10)));
        assertTrue(Launcher.launch(tempDir, coreExe, companionExe, dashboardExe,
            List.of("--core-only"), () -> true, starter, Duration.ofSeconds(1), Duration.ofMillis(10)));
        assertEquals(List.of(companionExe, dashboardExe), started);
    }

    @Test
    void setupOpensDashboardWithExplicitSetupCommand() throws Exception {
        Path coreExe = tempDir.resolve("escorIA-core.exe");
        Path dashboardExe = tempDir.resolve("escorIA-dashboard.exe");
        var flags = new ArrayList<List<String>>();
        assertTrue(Launcher.launch(tempDir, coreExe, null, dashboardExe, List.of("--setup"),
            () -> true, (exe, dir, args) -> {
                assertEquals(dashboardExe, exe);
                flags.add(List.of(args));
            }, Duration.ofSeconds(1), Duration.ofMillis(10)));
        assertTrue(Launcher.launch(tempDir, coreExe, null, dashboardExe, List.of("--show-operation", "owner.Route"),
            () -> true, (exe, dir, args) -> {
                assertEquals(dashboardExe, exe);
                flags.add(List.of(args));
            }, Duration.ofSeconds(1), Duration.ofMillis(10)));
        assertEquals(List.of(List.of("--tray", "--setup"), List.of("--tray", "--show-operation", "owner.Route")), flags);
    }

    @Test
    void failedCoreStartupDoesNotLaunchFrontendOrClaimSuccess() throws Exception {
        Path coreExe = tempDir.resolve("escorIA-core.exe");
        Path dashboardExe = tempDir.resolve("escorIA-dashboard.exe");
        var started = new ArrayList<Path>();
        boolean launched = Launcher.launch(tempDir, coreExe, null, dashboardExe,
            List.of(), () -> false, (exe, dir, args) -> started.add(exe),
            Duration.ofMillis(60), Duration.ofMillis(10));
        assertFalse(launched);
        assertEquals(List.of(coreExe), started);
    }

    @Test
    void probesLiveCoreAndBoundsProbeOfEndpointThatDoesNotRespond() throws Exception {
        var core = new Core(tempDir.resolve("live-core"));
        core.start();
        try {
            assertTrue(Launcher.probeCore(core.getSocketPath()));
        } finally {
            core.stop();
        }
        assertFalse(Launcher.probeCore(core.getSocketPath()));

        Path socket = core.getSocketPath();
        try (var server = ServerSocketChannel.open(StandardProtocolFamily.UNIX)) {
            server.bind(UnixDomainSocketAddress.of(socket));
            long begin = System.nanoTime();
            assertFalse(Launcher.probeCore(socket));
            assertTrue(System.nanoTime() - begin < Duration.ofSeconds(4).toNanos());
        } finally {
            Files.deleteIfExists(socket);
        }
    }

    @Test
    void parsesExplicitRootArgumentToAbsolutePath() {
        Path expected = tempDir.resolve("custom-root").toAbsolutePath().normalize();
        assertEquals(
            expected,
            Launcher.parseRootArgument(List.of("--root", expected.toString(), "--fire-trigger", "id", "path")).orElseThrow()
        );
        assertTrue(Launcher.parseRootArgument(List.of("--fire-trigger", "id")).isEmpty());

        var triggerId = java.util.UUID.randomUUID();
        var afterFire = Launcher.parseFireTriggerArguments(
            List.of("--fire-trigger", triggerId.toString(), "--root", expected.toString()));
        assertEquals(triggerId, afterFire.triggerId());
        assertEquals(expected, afterFire.root().orElseThrow());
        assertEquals(null, afterFire.payload());

        var withPayload = Launcher.parseFireTriggerArguments(
            List.of("--root", expected.toString(), "--fire-trigger", triggerId.toString(), "doc.pdf"));
        assertEquals("doc.pdf", withPayload.payload());
        assertEquals(expected, withPayload.root().orElseThrow());
    }
}
