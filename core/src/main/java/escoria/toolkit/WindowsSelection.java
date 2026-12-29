package escoria.toolkit;

import java.awt.GraphicsEnvironment;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.HashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Queries Windows UI Automation and Win32 Edit controls using a lazy-started, bounded
 * persistent {@code powershell.exe -STA} helper process.
 */
enum WindowsSelection implements DesktopSelection {
    INSTANCE;

    private static final Duration WORKER_STARTUP_TIMEOUT = Duration.ofSeconds(8);
    private static final Duration QUERY_TIMEOUT = Duration.ofSeconds(4);
    private static final Duration IDLE_TIMEOUT = Duration.ofSeconds(45);
    private static final int RESPONSIVE_TIMEOUT_MS = 200;
    private static final int WIN32_EDIT_TIMEOUT_MS = 100;
    private static final long LAZY_UIA_RETRY_DELAY_MS = 250L;

    private static final ScheduledExecutorService IDLE_EXECUTOR = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "windows-selection-idle");
        thread.setDaemon(true);
        return thread;
    });

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(INSTANCE::shutdownWorker, "windows-selection-shutdown"));
    }

    private final Object workerLock = new Object();
    private Worker worker;
    private ScheduledFuture<?> idleShutdownTask;
    private long idleGeneration;

    @Override
    public Optional<String> underPointer() throws IOException, InterruptedException {
        if (GraphicsEnvironment.isHeadless() || WindowsDesktop.INSTANCE.isDown(MouseButtons.Button.LEFT)) {
            return Optional.empty();
        }
        var point = WindowsDesktop.INSTANCE.physicalPointer();
        var result = runQuery("POINT " + point.x + " " + point.y);
        if (!result.hasText()) {
            return Optional.empty();
        }
        if (!point.equals(WindowsDesktop.INSTANCE.physicalPointer())
            || WindowsDesktop.INSTANCE.isDown(MouseButtons.Button.LEFT)) {
            return Optional.empty();
        }
        return Optional.of(result.text());
    }

    @Override
    public Optional<Origin> currentOrigin() throws IOException, InterruptedException {
        if (GraphicsEnvironment.isHeadless()) {
            return Optional.empty();
        }
        if (Thread.interrupted()) {
            throw new InterruptedException();
        }
        return WindowsAppWindows.foregroundWindow().map(WindowsSelection::originOf);
    }

    @Override
    public Optional<Selection> fromOrigin(Origin origin) throws IOException, InterruptedException {
        Objects.requireNonNull(origin, "Selection origin must not be null.");
        if (GraphicsEnvironment.isHeadless() || origin.windowHandle() == 0) {
            return Optional.empty();
        }
        if (Thread.interrupted()) {
            throw new InterruptedException();
        }
        var candidateOpt = WindowsAppWindows.windowForHandle(origin.windowHandle());
        if (candidateOpt.isEmpty()) {
            return Optional.empty();
        }
        var candidate = candidateOpt.get();
        if (origin.processId() > 0 && candidate.window().processId() != origin.processId()) {
            return Optional.empty();
        }
        if (!WindowsAppWindows.responsiveForSelection(candidate, RESPONSIVE_TIMEOUT_MS)) {
            return Optional.empty();
        }
        boolean isForeground = WindowsAppWindows.foreground(candidate);
        var text = extractFromWindow(candidate, isForeground);
        if (text.isEmpty()) {
            return Optional.empty();
        }
        var refreshed = WindowsAppWindows.windowForHandle(origin.windowHandle());
        if (refreshed.isEmpty()
                || refreshed.get().threadId() != candidate.threadId()
                || refreshed.get().window().processId() != candidate.window().processId()) {
            return Optional.empty();
        }
        return Optional.of(new Selection(text.get(), originOf(refreshed.get())));
    }

    @Override
    public Optional<Selection> recoverSelection(long... excludedProcessIds)
        throws IOException, InterruptedException {
        if (GraphicsEnvironment.isHeadless()) {
            return Optional.empty();
        }
        if (Thread.interrupted()) {
            throw new InterruptedException();
        }
        var excluded = new HashSet<Long>();
        if (excludedProcessIds != null) {
            for (long pid : excludedProcessIds) {
                if (pid > 0) {
                    excluded.add(pid);
                }
            }
        }
        var foreground = WindowsAppWindows.foregroundWindow();
        if (foreground.isEmpty()) {
            return Optional.empty();
        }
        var candidate = foreground.get();
        if (excluded.contains(candidate.window().processId())) {
            for (var window : WindowsAppWindows.visibleWindows()) {
                if (!excluded.contains(window.window().processId()) && !WindowsAppWindows.minimized(window)) {
                    return fromOrigin(originOf(window));
                }
            }
            return Optional.empty();
        }
        return fromOrigin(originOf(candidate));
    }

    private Optional<String> extractFromWindow(WindowsAppWindows.Candidate candidate, boolean isForeground)
        throws IOException, InterruptedException {
        long hwnd = WindowsAppWindows.handleValue(candidate);
        long hwndFocus = WindowsAppWindows.focusControlHandle(candidate);

        IOException uiaFailure = null;
        try {
            var focusResult = runQuery("FOCUS " + hwnd + " " + hwndFocus + " " + (isForeground ? 1 : 0));
            if (focusResult.isPassword()) {
                return Optional.empty();
            }
            if (focusResult.hasText()) {
                return Optional.of(focusResult.text());
            }
        } catch (IOException failure) {
            uiaFailure = failure;
        }

        // Classic Edit and RichEdit controls remain accessible through Win32 even if
        // UI Automation is unavailable. Their independent password check remains mandatory.
        if (hwndFocus != 0) {
            var win32Edit = WindowsAppWindows.readWin32EditSelection(hwndFocus, WIN32_EDIT_TIMEOUT_MS);
            if (win32Edit.isPassword()) {
                return Optional.empty();
            }
            if (win32Edit.text() != null && !win32Edit.text().isBlank()) {
                return Optional.of(win32Edit.text());
            }
        }

        if (uiaFailure == null) {
            try {
                var treeResult = runQuery("TREE " + hwnd);
                if (treeResult.hasText()) {
                    return Optional.of(treeResult.text());
                }

                // A Chromium accessibility provider can become available only after the first UIA lookup.
                // Keep this compatibility retry bounded to one additional query.
                if (isLazyUiaHost(hwnd)) {
                    Thread.sleep(LAZY_UIA_RETRY_DELAY_MS);
                    var retryResult = runQuery("TREE " + hwnd);
                    if (retryResult.hasText()) {
                        return Optional.of(retryResult.text());
                    }
                }
            } catch (IOException failure) {
                uiaFailure = failure;
            }
        }

        if (hwndFocus == 0) {
            var childSelection = WindowsAppWindows.readWin32EditChildSelection(hwnd, WIN32_EDIT_TIMEOUT_MS);
            if (childSelection.isPresent()) {
                return childSelection;
            }
        }
        if (uiaFailure != null) {
            throw uiaFailure;
        }
        return Optional.empty();
    }

    private static boolean isLazyUiaHost(long hwnd) throws IOException {
        return WindowsAppWindows.windowClassName(hwnd).startsWith("Chrome_WidgetWin");
    }

    private QueryResult runQuery(String command) throws IOException, InterruptedException {
        if (Thread.interrupted()) {
            throw new InterruptedException();
        }
        synchronized (workerLock) {
            cancelIdleShutdownLocked();
            Worker active = ensureWorkerLocked();
            try {
                String line = active.exchange(command, QUERY_TIMEOUT);
                QueryResult parsed = parseReply(line);
                scheduleIdleShutdownLocked();
                return parsed;
            } catch (TimeoutException timeout) {
                // Slow or hung UIA provider: tear down the worker so late stdout bytes cannot corrupt future calls.
                discardWorkerLocked();
                throw new IOException("Windows UI Automation selection query timed out.", timeout);
            } catch (InterruptedException interrupted) {
                discardWorkerLocked();
                throw interrupted;
            } catch (IOException | RuntimeException failure) {
                discardWorkerLocked();
                if (failure instanceof IOException io) {
                    throw io;
                }
                throw new IOException("Windows UI Automation selection helper failed.", failure);
            }
        }
    }

    private Worker ensureWorkerLocked() throws IOException, InterruptedException {
        if (worker != null && worker.isAlive()) {
            return worker;
        }
        discardWorkerLocked();
        Worker started = Worker.start(WORKER_STARTUP_TIMEOUT);
        worker = started;
        return started;
    }

    private void cancelIdleShutdownLocked() {
        idleGeneration++;
        if (idleShutdownTask != null) {
            idleShutdownTask.cancel(false);
            idleShutdownTask = null;
        }
    }

    private void scheduleIdleShutdownLocked() {
        cancelIdleShutdownLocked();
        long generation = idleGeneration;
        idleShutdownTask = IDLE_EXECUTOR.schedule(() -> shutdownIfIdle(generation), IDLE_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
    }

    private void shutdownIfIdle(long generation) {
        synchronized (workerLock) {
            if (generation != idleGeneration) return;
            idleShutdownTask = null;
            discardWorkerLocked();
        }
    }

    private void shutdownWorker() {
        synchronized (workerLock) {
            cancelIdleShutdownLocked();
            discardWorkerLocked();
        }
    }

    private void discardWorkerLocked() {
        if (worker != null) {
            worker.close();
            worker = null;
        }
    }

    private static QueryResult parseReply(String line) throws IOException {
        if (line == null) {
            throw new IOException("Windows UI Automation helper closed unexpectedly.");
        }
        if ("OK".equals(line)) {
            return QueryResult.EMPTY;
        }
        if ("PWD".equals(line)) {
            return QueryResult.PASSWORD;
        }
        if (line.startsWith("OK ")) {
            String encoded = line.substring(3).strip();
            if (encoded.isEmpty()) {
                return QueryResult.EMPTY;
            }
            try {
                String decoded = new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
                return decoded.isBlank() ? QueryResult.EMPTY : new QueryResult(false, decoded);
            } catch (IllegalArgumentException invalidBase64) {
                throw new IOException("Could not decode the Windows UI Automation selection.", invalidBase64);
            }
        }
        if (line.startsWith("ERR ")) {
            String detail = "";
            try {
                detail = new String(Base64.getDecoder().decode(line.substring(4).strip()), StandardCharsets.UTF_8);
            } catch (IllegalArgumentException ignored) {
                detail = "unreadable error payload";
            }
            throw new IOException("Windows UI Automation selection lookup failed: " + detail);
        }
        throw new IOException("Unexpected Windows UI Automation helper response framing.");
    }

    private static Origin originOf(WindowsAppWindows.Candidate candidate) {
        long pid = candidate.window().processId();
        return new Origin(
            WindowsAppWindows.handleValue(candidate),
            pid,
            candidate.window().title(),
            WindowsAppWindows.processName(pid));
    }

    private record QueryResult(boolean isPassword, String text) {
        static final QueryResult EMPTY = new QueryResult(false, null);
        static final QueryResult PASSWORD = new QueryResult(true, null);

        boolean hasText() {
            return text != null && !text.isBlank();
        }
    }

    private static final class Worker implements AutoCloseable {
        private final Process process;
        private final BufferedWriter stdin;
        private final BufferedReader stdout;

        private Worker(Process process, BufferedWriter stdin, BufferedReader stdout) {
            this.process = process;
            this.stdin = stdin;
            this.stdout = stdout;
        }

        static Worker start(Duration startupTimeout) throws IOException, InterruptedException {
            var powershell = WindowsDesktop.powerShellExecutable();
            String encoded = Base64.getEncoder().encodeToString(Script.SOURCE.getBytes(StandardCharsets.UTF_16LE));
            Process process = new ProcessBuilder(
                powershell.toString(),
                "-NoLogo", "-NoProfile", "-NonInteractive", "-STA",
                "-EncodedCommand", encoded)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start();

            var stdin = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
            var stdout = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
            Worker worker = new Worker(process, stdin, stdout);
            try {
                String ready = worker.readLineBounded(startupTimeout);
                if (!"READY".equals(ready) || !process.isAlive()) {
                    throw new IOException("Windows UI Automation helper failed to initialize.");
                }
                return worker;
            } catch (TimeoutException timeout) {
                worker.close();
                throw new IOException("Windows UI Automation helper startup timed out.", timeout);
            } catch (IOException | InterruptedException | RuntimeException failure) {
                worker.close();
                throw failure;
            }
        }

        boolean isAlive() {
            return process.isAlive();
        }

        String exchange(String command, Duration timeout)
            throws IOException, InterruptedException, TimeoutException {
            if (!process.isAlive()) {
                throw new IOException("Windows UI Automation helper exited with code " + process.exitValue() + ".");
            }
            stdin.write(command);
            stdin.newLine();
            stdin.flush();
            String reply = readLineBounded(timeout);
            if (!process.isAlive()) {
                throw new IOException("Windows UI Automation helper exited unexpectedly.");
            }
            return reply;
        }

        private String readLineBounded(Duration timeout)
            throws IOException, InterruptedException, TimeoutException {
            var readTask = new FutureTask<>(stdout::readLine);
            Thread.startVirtualThread(readTask);
            try {
                return readTask.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
            } catch (TimeoutException timeoutEx) {
                readTask.cancel(true);
                throw timeoutEx;
            } catch (InterruptedException interrupted) {
                readTask.cancel(true);
                throw interrupted;
            } catch (ExecutionException execution) {
                if (execution.getCause() instanceof IOException io) {
                    throw io;
                }
                throw new IOException("Could not read Windows UI Automation helper response.", execution.getCause());
            }
        }

        @Override
        public void close() {
            // A timed-out read can still own the BufferedReader monitor while blocked in the pipe.
            // Kill this helper before closing the Java streams to unblock the reader.
            if (process.isAlive()) {
                process.destroyForcibly();
            }
            try {
                stdin.close();
            } catch (IOException ignored) {}
            try {
                stdout.close();
            } catch (IOException ignored) {}
        }
    }

    private static final class Script {
        private static final String SOURCE = load();

        private static String load() {
            try (var resource = WindowsSelection.class.getResourceAsStream("windows-selection.ps1")) {
                if (resource == null) {
                    throw new IllegalStateException("Windows selection helper is missing.");
                }
                return new String(resource.readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException failure) {
                throw new IllegalStateException("Could not load the Windows selection helper.", failure);
            }
        }
    }
}
