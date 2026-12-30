package escoria.application;

import escoria.protocol.ApplicationPaths;
import escoria.core.CoreServer;
import escoria.protocol.CoreClient;
import escoria.protocol.LocalProtocol;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import java.util.logging.Logger;

/** User-facing entry point for the installed escorIA application. */
public final class Launcher {

    private static final Logger LOG = Logger.getLogger(Launcher.class.getName());
    private static final Duration STARTUP_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration POLL_INTERVAL = Duration.ofMillis(150);
    private static final long PROBE_TIMEOUT_MILLIS = 750;
    private static final java.util.concurrent.ExecutorService PROBE_EXECUTOR =
        java.util.concurrent.Executors.newCachedThreadPool(action -> {
            var thread = new Thread(action, "escoria-core-probe");
            thread.setDaemon(true);
            return thread;
        });

    @FunctionalInterface
    interface ProcessStarter {
        void start(Path executable, Path workingDirectory, String... arguments) throws IOException;
    }

    @FunctionalInterface
    interface CoreProbe {
        boolean isReachable();
    }

    private Launcher() {}

    public static void main(String[] args) throws IOException {
        List<String> flags = args == null ? List.of() : List.of(args);
        int fireIndex = flags.indexOf(ApplicationPaths.FIRE_TRIGGER_ARGUMENT);
        if (fireIndex >= 0) {
            FireTriggerArgs parsed = parseFireTriggerArguments(flags);
            Path effectiveRoot = parsed.root().orElse(ApplicationPaths.ROOT);
            Path appDir = resolveLauncherDirectory();
            fireTrigger(
                effectiveRoot,
                LocalProtocol.socketPath(effectiveRoot),
                findExecutable(appDir, ApplicationPaths.CORE_LAUNCHER),
                parsed.triggerId(),
                parsed.payload(),
                Launcher::startDetached,
                STARTUP_TIMEOUT,
                POLL_INTERVAL
            );
            return;
        }
        if (flags.contains(ApplicationPaths.ROOT_ARGUMENT)) {
            throw new IllegalArgumentException(
                ApplicationPaths.ROOT_ARGUMENT + " is only supported with " + ApplicationPaths.FIRE_TRIGGER_ARGUMENT
                    + "; use -Descoria.root or ESCORIA_ROOT for application launches.");
        }
        if (flags.contains("--core")) {
            Application.main(args);
            return;
        }

        Path appDir = resolveLauncherDirectory();
        Path coreExe = findExecutable(appDir, ApplicationPaths.CORE_LAUNCHER);
        if (coreExe == null) {
            // Non-packaged development run: start Core directly in this JVM.
            Application.main(args);
            return;
        }

        boolean coreOnly = flags.contains(ApplicationPaths.CORE_ONLY_ARGUMENT);
        Path companionExe = findExecutable(appDir, ApplicationPaths.COMPANION_LAUNCHER);
        Path dashboardExe = findExecutable(appDir, ApplicationPaths.DASHBOARD_LAUNCHER);

        if (!launch(
            ApplicationPaths.ROOT,
            coreExe,
            companionExe,
            dashboardExe,
            flags,
            () -> probeCore(LocalProtocol.defaultSocketPath()),
            Launcher::startDetached,
            STARTUP_TIMEOUT,
            POLL_INTERVAL
        )) {
            String message = "Could not start escorIA. Check the logs in " + ApplicationPaths.LOGS + " and try opening it again.";
            if (!coreOnly && !java.awt.GraphicsEnvironment.isHeadless()) {
                javax.swing.JOptionPane.showMessageDialog(null, message, "escorIA", javax.swing.JOptionPane.ERROR_MESSAGE);
            }
            throw new IOException(message);
        }
    }

    record FireTriggerArgs(UUID triggerId, String payload, Optional<Path> root) {}

    static FireTriggerArgs parseFireTriggerArguments(List<String> flags) {
        int fireIndex = flags == null ? -1 : flags.indexOf(ApplicationPaths.FIRE_TRIGGER_ARGUMENT);
        if (fireIndex < 0 || fireIndex + 1 >= flags.size()) {
            throw new IllegalArgumentException("--fire-trigger requires a Trigger UUID");
        }
        Optional<Path> root = parseRootArgument(flags);
        int rootIndex = flags.indexOf(ApplicationPaths.ROOT_ARGUMENT);
        UUID triggerId = UUID.fromString(flags.get(fireIndex + 1).strip());
        String payload = null;
        int payloadIndex = fireIndex + 2;
        if (payloadIndex < flags.size() && payloadIndex != rootIndex) {
            payload = normalizeTriggerPayload(flags.get(payloadIndex));
        }
        return new FireTriggerArgs(triggerId, payload, root);
    }

    static Optional<Path> parseRootArgument(List<String> flags) {
        if (flags == null || flags.isEmpty()) {
            return Optional.empty();
        }
        int index = flags.indexOf(ApplicationPaths.ROOT_ARGUMENT);
        if (index < 0) {
            return Optional.empty();
        }
        if (index + 1 >= flags.size() || flags.get(index + 1) == null || flags.get(index + 1).isBlank()
                || ApplicationPaths.FIRE_TRIGGER_ARGUMENT.equals(flags.get(index + 1).strip())) {
            throw new IllegalArgumentException(ApplicationPaths.ROOT_ARGUMENT + " requires a directory path");
        }
        String raw = normalizeTriggerPayload(flags.get(index + 1).strip());
        return Optional.of(Path.of(raw).toAbsolutePath().normalize());
    }

    static boolean launch(
        Path workingDirectory,
        Path coreExecutable,
        Path companionExecutable,
        Path dashboardExecutable,
        List<String> flags,
        CoreProbe probe,
        ProcessStarter starter,
        Duration startupTimeout,
        Duration pollInterval
    ) throws IOException {
        Path root = normalizeRoot(workingDirectory);
        if (!ensureCore(root, LocalProtocol.socketPath(root), coreExecutable,
            probe, starter, startupTimeout, pollInterval)) {
            return false;
        }

        if (flags.contains(ApplicationPaths.CORE_ONLY_ARGUMENT)) {
            return true;
        }

        boolean setup = flags.contains(ApplicationPaths.SETUP_ARGUMENT);
        boolean companion = flags.contains(ApplicationPaths.COMPANION_ARGUMENT) && !setup;
        Path frontend = companion ? companionExecutable : dashboardExecutable;
        if (frontend == null) {
            return false;
        }
        if (setup) {
            starter.start(frontend, root, ApplicationPaths.TRAY_ARGUMENT, ApplicationPaths.SETUP_ARGUMENT);
        } else if (companion) {
            starter.start(frontend, root);
        } else if (flags.contains(ApplicationPaths.OPERATION_ARGUMENT)) {
            int index = flags.indexOf(ApplicationPaths.OPERATION_ARGUMENT) + 1;
            if (index >= flags.size()) throw new IllegalArgumentException("Missing Operation class name.");
            starter.start(frontend, root, ApplicationPaths.TRAY_ARGUMENT, ApplicationPaths.OPERATION_ARGUMENT, flags.get(index));
        } else {
            starter.start(frontend, root, ApplicationPaths.TRAY_ARGUMENT);
        }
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
        Path root = normalizeRoot(workingDirectory);
        if (!ensureCore(root, socketPath, coreExecutable,
            () -> probeCore(socketPath), starter, startupTimeout, pollInterval)) {
            throw new IOException("Core did not respond before trigger activation.");
        }
        var client = new CoreClient();
        try {
            client.connect(socketPath);
            return client.fireTrigger(triggerId, payload);
        } finally {
            disconnect(client);
        }
    }

    private static boolean ensureCore(Path root, Path socketPath, Path coreExecutable,
                                      CoreProbe probe, ProcessStarter starter,
                                      Duration timeout, Duration interval) throws IOException {
        if (probe.isReachable()) return true;
        long deadline = System.nanoTime() + timeout.toNanos();
        // A previous or concurrent instance may be starting or draining. Wait for its actual
        // ownership to be resolved, then start only when no live instance owns the endpoint.
        while (CoreServer.isEndpointOwned(socketPath)) {
            if (probe.isReachable()) return true;
            if (System.nanoTime() >= deadline || Thread.currentThread().isInterrupted()) return false;
            try {
                Thread.sleep(Math.max(10L, interval.toMillis()));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        if (coreExecutable == null) return false;
        starter.start(coreExecutable, root);
        return waitForCore(probe, Duration.ofNanos(Math.max(0L, deadline - System.nanoTime())), interval);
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
                return false;
            }
        }
        LOG.warning("Timed out waiting for escorIA Core to respond.");
        return false;
    }

    static boolean probeCore(Path socketPath) {
        var client = new CoreClient();
        var probe = PROBE_EXECUTOR.submit(() -> {
            try {
                client.connect(socketPath);
                return client.ping();
            } catch (IOException | RuntimeException ignored) {
                return false;
            } finally {
                disconnect(client);
            }
        });
        try {
            return probe.get(PROBE_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        } catch (ExecutionException | TimeoutException unavailable) {
            return false;
        } finally {
            probe.cancel(true);
            disconnect(client);
        }
    }

    private static void disconnect(CoreClient client) {
        try {
            client.disconnect();
        } catch (IOException ignored) {
            // The connection may already have closed.
        }
    }

    static Process startDetached(Path executable, Path workingDirectory, String... arguments) throws IOException {
        var command = new ArrayList<String>();
        command.add(executable.toString());
        command.addAll(List.of(arguments));
        var builder = new ProcessBuilder(command)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD);
        Path root = normalizeRoot(workingDirectory);
        if (root != null) {
            builder.environment().put("ESCORIA_ROOT", root.toString());
            if (Files.isDirectory(root)) {
                builder.directory(root.toFile());
            }
        }
        try {
            return builder.start();
        } catch (IOException failure) {
            LOG.log(Level.SEVERE, "Could not launch " + executable, failure);
            throw failure;
        }
    }

    private static Path normalizeRoot(Path workingDirectory) {
        return workingDirectory == null ? null : workingDirectory.toAbsolutePath().normalize();
    }

    private static Path resolveLauncherDirectory() {
        return ApplicationPaths.launcherDirectory();
    }

    static Path findExecutable(Path appDir, String baseName) {
        return ApplicationPaths.findExecutable(appDir, baseName);
    }

    /** Repairs Windows Explorer's {@code "D:\"} -> {@code D:"} quoting on drive-root shell menu invocations. */
    static String normalizeTriggerPayload(String payload) {
        if (payload != null && java.io.File.separatorChar == '\\'
            && payload.length() == 3 && Character.isLetter(payload.charAt(0))
            && payload.charAt(1) == ':' && payload.charAt(2) == '"') {
            return payload.substring(0, 2) + "\\";
        }
        return payload;
    }
}
