package escoria.application;

import escoria.protocol.ApplicationPaths;
import escoria.protocol.CoreClient;
import escoria.protocol.LocalProtocol;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Unified user-facing entry point for an installed escorIA distribution.
 *
 * <p>Ensures the headless resident Core ({@code escorIA-core}) is running on the local loopback
 * endpoint and then opens the visible frontend ({@code escorIA-companion} by default, or
 * {@code escorIA-dashboard} with {@code --dashboard} or when Companion is absent), keeping Core,
 * Companion, and Dashboard completely independent OS processes.
 */
public final class Launcher {

    private static final Logger LOG = Logger.getLogger(Launcher.class.getName());
    private static final Duration STARTUP_TIMEOUT = Duration.ofSeconds(15);
    private static final Duration POLL_INTERVAL = Duration.ofMillis(150);

    @FunctionalInterface
    interface ProcessStarter {
        void start(Path executable, Path workingDirectory) throws IOException;
    }

    @FunctionalInterface
    interface CoreProbe {
        boolean isReachable();
    }

    private Launcher() {}

    public static void main(String[] args) throws IOException {
        List<String> flags = args == null ? List.of() : List.of(args);
        int fireIndex = flags.indexOf("--fire-trigger");
        if (fireIndex >= 0) {
            if (fireIndex + 1 >= flags.size()) {
                throw new IllegalArgumentException("--fire-trigger requires a Trigger UUID");
            }
            UUID triggerId = UUID.fromString(flags.get(fireIndex + 1).strip());
            String payload = fireIndex + 2 < flags.size() ? flags.get(fireIndex + 2) : null;
            Path appDir = resolveLauncherDirectory();
            Path coreExe = findExecutable(appDir, "escorIA-core");
            fireTrigger(
                ApplicationPaths.ROOT,
                LocalProtocol.defaultSocketPath(),
                coreExe,
                triggerId,
                payload,
                Launcher::startDetached,
                STARTUP_TIMEOUT,
                POLL_INTERVAL
            );
            return;
        }
        if (flags.contains("--core")) {
            Application.main(args);
            return;
        }

        Path appDir = resolveLauncherDirectory();
        Path coreExe = findExecutable(appDir, "escorIA-core");
        if (coreExe == null) {
            // Non-packaged development run: start Core directly in this JVM.
            Application.main(args);
            return;
        }

        boolean coreOnly = flags.contains("--core-only");
        boolean openDashboard = flags.contains("--dashboard");
        Path companionExe = findExecutable(appDir, "escorIA-companion");
        Path dashboardExe = findExecutable(appDir, "escorIA-dashboard");

        launch(
            ApplicationPaths.ROOT,
            coreExe,
            companionExe,
            dashboardExe,
            coreOnly,
            openDashboard,
            () -> probeCore(LocalProtocol.defaultSocketPath()),
            Launcher::startDetached,
            STARTUP_TIMEOUT,
            POLL_INTERVAL
        );
    }

    static boolean launch(
        Path workingDirectory,
        Path coreExecutable,
        Path companionExecutable,
        Path dashboardExecutable,
        boolean coreOnly,
        boolean openDashboard,
        CoreProbe probe,
        ProcessStarter starter,
        Duration startupTimeout,
        Duration pollInterval
    ) throws IOException {
        if (!probe.isReachable() && coreExecutable != null) {
            starter.start(coreExecutable, workingDirectory);
            waitForCore(probe, startupTimeout, pollInterval);
        }

        if (coreOnly) {
            return true;
        }

        Path frontend = openDashboard
            ? dashboardExecutable
            : (companionExecutable != null ? companionExecutable : dashboardExecutable);
        if (frontend == null) {
            return false;
        }
        starter.start(frontend, workingDirectory);
        return true;
    }

    static UUID fireTrigger(
        Path workingDirectory,
        Path socketPath,
        Path coreExecutable,
        UUID triggerId,
        Object payload,
        ProcessStarter starter,
        Duration startupTimeout,
        Duration pollInterval
    ) throws IOException {
        if (!probeCore(socketPath) && coreExecutable != null) {
            starter.start(coreExecutable, workingDirectory);
            waitForCore(() -> probeCore(socketPath), startupTimeout, pollInterval);
        }
        var client = new CoreClient();
        try {
            client.connect(socketPath);
            return client.fireTrigger(triggerId, payload);
        } finally {
            try {
                client.disconnect();
            } catch (IOException ignored) {}
        }
    }

    private static boolean waitForCore(CoreProbe probe, Duration timeout, Duration interval) {
        long deadlineNanos = System.nanoTime() + timeout.toNanos();
        long sleepMillis = Math.max(10L, interval.toMillis());
        while (System.nanoTime() < deadlineNanos) {
            if (probe.isReachable()) {
                return true;
            }
            try {
                Thread.sleep(sleepMillis);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return probe.isReachable();
            }
        }
        LOG.warning("Timed out waiting for escorIA Core to respond before opening frontend.");
        return probe.isReachable();
    }

    static boolean probeCore(Path socketPath) {
        var client = new CoreClient();
        try {
            client.connect(socketPath);
            client.getNotifications();
            return true;
        } catch (IOException | RuntimeException ignored) {
            return false;
        } finally {
            try {
                client.disconnect();
            } catch (IOException ignored) {
                // Already closed.
            }
        }
    }

    private static void startDetached(Path executable, Path workingDirectory) throws IOException {
        var builder = new ProcessBuilder(executable.toString())
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD);
        if (workingDirectory != null && Files.isDirectory(workingDirectory)) {
            builder.directory(workingDirectory.toFile());
        }
        try {
            builder.start();
        } catch (IOException failure) {
            LOG.log(Level.SEVERE, "Could not launch " + executable, failure);
            throw failure;
        }
    }

    private static Path resolveLauncherDirectory() {
        return ApplicationPaths.launcherDirectory();
    }

    static Path findExecutable(Path appDir, String baseName) {
        return ApplicationPaths.findExecutable(appDir, baseName);
    }
}
