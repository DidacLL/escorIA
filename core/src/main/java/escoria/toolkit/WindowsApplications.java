package escoria.toolkit;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Discovers Start menu entries and dispatches their IDs through the Windows shell. */
final class WindowsApplications implements DesktopApplications {

    private static final JsonMapper JSON = JsonMapper.builder()
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
        .build();

    @Override
    public List<Application> discover() throws IOException, InterruptedException {
        var powershell = WindowsDesktop.powerShellExecutable();
        var output = Files.createTempFile("escoria-start-apps-", ".json");
        Throwable primary = null;
        try {
            var process = new ProcessBuilder(powershell.toString(), "-NoProfile", "-NonInteractive", "-Command", """
                $ErrorActionPreference = 'Stop'
                $WarningPreference = 'SilentlyContinue'
                $ProgressPreference = 'SilentlyContinue'
                [Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)
                ConvertTo-Json -InputObject @(Get-StartApps | Select-Object AppID, Name) -Compress
                """)
                .redirectErrorStream(true)
                .redirectOutput(output.toFile())
                .start();
            try {
                if (!process.waitFor(20, TimeUnit.SECONDS)) {
                    throw new IOException("Windows Start menu discovery timed out.");
                }
                String result = Files.readString(output, StandardCharsets.UTF_8);
                if (process.exitValue() != 0) {
                    throw new IOException("Windows Start menu discovery failed: " + result.strip());
                }
                return parseEntries(result);
            } finally {
                if (process.isAlive()) {
                    try {
                        process.destroyForcibly().waitFor(1, TimeUnit.SECONDS);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                }
            }
        } catch (IOException | InterruptedException | RuntimeException | Error failure) {
            primary = failure;
            throw failure;
        } finally {
            ToolkitFiles.cleanupTemporary(output, primary);
        }
    }

    static List<Application> parseEntries(String result) throws IOException {
        JsonNode entries;
        try {
            entries = JSON.readTree(result);
        } catch (JacksonException invalid) {
            throw new IOException("Windows Start menu discovery returned invalid JSON.", invalid);
        }
        if (entries == null || !entries.isArray()) {
            throw new IOException("Windows Start menu discovery did not return an application list.");
        }
        var applications = new LinkedHashMap<String, Application>();
        for (var entry : entries) {
            var id = entry.path("AppID");
            var name = entry.path("Name");
            if (id.isString() && name.isString() && !id.asString().isBlank() && !name.asString().isBlank()) {
                applications.putIfAbsent(id.asString(), new Application(id.asString(), name.asString()));
            }
        }
        return List.copyOf(applications.values());
    }

    @Override
    public void launch(Application application) throws IOException {
        try (var arena = Arena.ofConfined()) {
            var verb = arena.allocateFrom("open", StandardCharsets.UTF_16LE);
            var target = arena.allocateFrom("shell:AppsFolder\\" + application.id(), StandardCharsets.UTF_16LE);
            var receipt = (MemorySegment) Shell32.EXECUTE.invokeExact(MemorySegment.NULL, verb, target,
                MemorySegment.NULL, MemorySegment.NULL, 1);
            if (Long.compareUnsigned(receipt.address(), 32) <= 0) {
                throw new IOException("Windows could not dispatch " + application.title()
                    + " (ShellExecuteW code " + receipt.address() + ").");
            }
        } catch (IOException | RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IOException("Could not request application launch.", failure);
        }
    }

    @Override
    public Handoff handoff(Application application, Predicate<Window> target, Duration timeout)
        throws IOException, InterruptedException {
        Objects.requireNonNull(application);
        Objects.requireNonNull(target);
        long waitNanos = timeout.toNanos();
        if (waitNanos <= 0) throw new IllegalArgumentException("Handoff timeout must be positive.");
        if (Thread.interrupted()) throw new InterruptedException();

        var candidates = matching(target);
        boolean launched = candidates.isEmpty();
        if (launched) launch(application);

        long started = System.nanoTime();
        if (launched) candidates = matching(target);
        WindowsAppWindows.Candidate restoreRequested = null;
        WindowsAppWindows.Candidate activationRequested = null;
        boolean wasReady = false;
        while (true) {
            if (Thread.interrupted()) throw new InterruptedException();
            if (candidates.size() > 1) return new Handoff(HandoffStatus.AMBIGUOUS, launched);

            long remaining = waitNanos - (System.nanoTime() - started);
            if (remaining <= 0) {
                var status = wasReady ? HandoffStatus.FOCUS_NOT_VERIFIED : HandoffStatus.WINDOW_NOT_READY;
                return new Handoff(status, launched);
            }

            if (!candidates.isEmpty()) {
                var candidate = candidates.getFirst();
                int probeMillis = (int) Math.clamp(TimeUnit.NANOSECONDS.toMillis(remaining), 1, 100);
                if (WindowsAppWindows.responsive(candidate, probeMillis)) {
                    if (WindowsAppWindows.minimized(candidate)) {
                        if (!sameWindow(candidate, restoreRequested)) {
                            WindowsAppWindows.requestFocus(candidate, true);
                            restoreRequested = candidate;
                        }
                    } else {
                        wasReady = true;
                        if (WindowsAppWindows.foreground(candidate)) {
                            return new Handoff(HandoffStatus.FOCUSED, launched);
                        }
                        if (!sameWindow(candidate, activationRequested)) {
                            WindowsAppWindows.requestFocus(candidate, false);
                            activationRequested = candidate;
                            if (WindowsAppWindows.foreground(candidate)) {
                                return new Handoff(HandoffStatus.FOCUSED, launched);
                            }
                        }
                    }
                }
            }

            remaining = waitNanos - (System.nanoTime() - started);
            if (remaining > 0) {
                TimeUnit.NANOSECONDS.sleep(Math.min(remaining, TimeUnit.MILLISECONDS.toNanos(50)));
                candidates = matching(target);
            }
        }
    }

    private static List<WindowsAppWindows.Candidate> matching(Predicate<Window> target) throws IOException {
        return WindowsAppWindows.visibleWindows().stream().filter(candidate -> target.test(candidate.window())).toList();
    }

    private static boolean sameWindow(WindowsAppWindows.Candidate first, WindowsAppWindows.Candidate second) {
        return second != null && first.handle().equals(second.handle()) && first.threadId() == second.threadId()
            && first.window().processId() == second.window().processId();
    }


    private static final class Shell32 {
        private static final MethodHandle EXECUTE = Linker.nativeLinker().downcallHandle(
            SymbolLookup.libraryLookup("shell32.dll", Arena.global())
                .find("ShellExecuteW").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT)
        );
    }
}
