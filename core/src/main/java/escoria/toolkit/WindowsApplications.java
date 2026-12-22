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
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.TimeUnit;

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
        String systemRoot = System.getenv("SystemRoot");
        if (systemRoot == null || systemRoot.isBlank()) {
            throw new IOException("Windows SystemRoot is unavailable.");
        }
        var powershell = Path.of(systemRoot, "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
        var output = Files.createTempFile("escoria-start-apps-", ".json");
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
                    process.destroyForcibly().waitFor(1, TimeUnit.SECONDS);
                }
            }
        } finally {
            Files.deleteIfExists(output);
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

    private static final class Shell32 {
        private static final MethodHandle EXECUTE = Linker.nativeLinker().downcallHandle(
            SymbolLookup.libraryLookup("shell32.dll", Arena.global())
                .find("ShellExecuteW").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT)
        );
    }
}
