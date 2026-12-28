package escoria.application;

import escoria.core.Core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LauncherTest {

    @TempDir Path tempDir;

    @Test
    void launchesCoreFirstWhenUnreachableThenOpensCompanion() throws Exception {
        Path coreExe = tempDir.resolve("escorIA-core.exe");
        Path companionExe = tempDir.resolve("escorIA-companion.exe");
        Path dashboardExe = tempDir.resolve("escorIA-dashboard.exe");
        Files.createFile(coreExe);
        Files.createFile(companionExe);
        Files.createFile(dashboardExe);

        var started = new ArrayList<Path>();
        var coreReady = new AtomicBoolean(false);

        boolean launched = Launcher.launch(
            tempDir,
            coreExe,
            companionExe,
            dashboardExe,
            false,
            false,
            coreReady::get,
            (exe, dir) -> {
                started.add(exe);
                if (exe.equals(coreExe)) {
                    coreReady.set(true);
                }
            },
            Duration.ofSeconds(2),
            Duration.ofMillis(10)
        );

        assertTrue(launched);
        assertEquals(java.util.List.of(coreExe, companionExe), started);
    }

    @Test
    void skipsCoreStartWhenAlreadyRunningAndSupportsDashboardAndCoreOnlyFlags() throws Exception {
        Path coreExe = tempDir.resolve("escorIA-core.exe");
        Path companionExe = tempDir.resolve("escorIA-companion.exe");
        Path dashboardExe = tempDir.resolve("escorIA-dashboard.exe");

        var started = new ArrayList<Path>();
        boolean launched = Launcher.launch(
            tempDir,
            coreExe,
            companionExe,
            dashboardExe,
            false,
            true,
            () -> true,
            (exe, dir) -> started.add(exe),
            Duration.ofSeconds(1),
            Duration.ofMillis(10)
        );
        assertTrue(launched);
        assertEquals(java.util.List.of(dashboardExe), started);

        started.clear();
        boolean coreOnly = Launcher.launch(
            tempDir,
            coreExe,
            companionExe,
            dashboardExe,
            true,
            false,
            () -> false,
            (exe, dir) -> started.add(exe),
            Duration.ofMillis(60),
            Duration.ofMillis(10)
        );
        assertTrue(coreOnly);
        assertEquals(java.util.List.of(coreExe), started);
    }

    @Test
    void fallsBackToDashboardWhenCompanionIsAbsentAndProbesLiveCore() throws Exception {
        Path dashboardExe = tempDir.resolve("escorIA-dashboard.exe");
        var started = new ArrayList<Path>();

        boolean launched = Launcher.launch(
            tempDir,
            null,
            null,
            dashboardExe,
            false,
            false,
            () -> true,
            (exe, dir) -> started.add(exe),
            Duration.ofSeconds(1),
            Duration.ofMillis(10)
        );
        assertTrue(launched);
        assertEquals(java.util.List.of(dashboardExe), started);

        var core = new Core(tempDir.resolve("live-core"));
        core.start();
        try {
            assertTrue(Launcher.probeCore(core.getSocketPath()));
        } finally {
            core.stop();
        }
        assertFalse(Launcher.probeCore(core.getSocketPath()));
    }
}
