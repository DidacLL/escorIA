package escoria.core.computer;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import escoria.callable.computer.ApplicationCatalog;
import escoria.callable.computer.ApplicationEntry;
import escoria.callable.computer.ApplicationRef;
import escoria.callable.computer.LaunchReceipt;
import escoria.callable.computer.ProgramCompletion;
import escoria.core.Settings;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.function.Consumer;

public final class ApplicationAccess {
    private static final String SETTINGS = "computerApplications";
    private static final String CONFIGURED = "configured-executable";
    private static final String SHELL = "windows-shell";
    private static final String SHELL_TARGET_VARIABLE = "ESCORIA_SHELL_TARGET";
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final String SHELL_SETUP = """
            $shell = New-Object -ComObject Shell.Application
            $folder = $shell.NameSpace('shell:AppsFolder')
            if ($null -eq $folder) { throw 'Windows Shell AppsFolder is unavailable' }
            """;
    private static final String SHELL_DISCOVER = """
            $rows = @(
                foreach ($item in $folder.Items()) {
                    try {
                        $name = $item.Name
                        $identity = $item.Path
                        if (-not [string]::IsNullOrWhiteSpace($name) -and
                            -not [string]::IsNullOrWhiteSpace($identity) -and -not $item.IsFolder) {
                            @{ name = $name; identity = $identity }
                        }
                    } catch { @{ problem = $_.Exception.Message } }
                }
            )
            ConvertTo-Json -InputObject $rows -Compress
            """;
    private static final String SHELL_LAUNCH = """
            $matchesInFolder = @($folder.Items() | Where-Object {
                [string]::Equals($_.Path, $env:ESCORIA_SHELL_TARGET, [StringComparison]::Ordinal)
            })
            if ($matchesInFolder.Count -ne 1) { throw 'Windows Shell application missing or ambiguous' }
            $item = $matchesInFolder[0]
            if ($item.Verbs().Count -eq 0) { throw 'Windows Shell application has no verb' }
            try { $item.InvokeVerb() } catch { [Console]::Error.WriteLine($_.Exception.Message); exit 2 }
            """;

    // Java 25 Desktop.browse on Windows invokes the default browser regardless of the URI's scheme.
    private static final String SHELL_OPEN_URI = """
            $info = [System.Diagnostics.ProcessStartInfo]::new()
            $info.FileName = $env:ESCORIA_SHELL_TARGET
            $info.UseShellExecute = $true
            $info.ErrorDialog = $false
            $handler = [System.Diagnostics.Process]::Start($info)
            if ($null -ne $handler) { $handler.Dispose() }
            """;

    private final Settings settings;

    public ApplicationAccess(Settings settings) {
        this.settings = settings;
        settings.register(SETTINGS, "computer-applications.json", JSON.createArrayNode(), false,
                ApplicationAccess::assessConfigured);
    }

    public ApplicationCatalog discover() throws IOException, InterruptedException {
        var entries = new LinkedHashMap<ApplicationRef, ApplicationEntry>();
        var reasons = new ArrayList<String>();
        boolean anySourceSucceeded = false;
        if (isWindows()) {
            try {
                JsonNode rows = JSON.readTree(shell(SHELL_SETUP + SHELL_DISCOVER, Optional.empty()));
                if (rows == null || !rows.isArray()) throw new IOException("Expected a Shell application array");
                var shellEntries = new ArrayList<ApplicationEntry>();
                var shellProblems = new ArrayList<String>();
                for (JsonNode row : rows) {
                    if (row.has("problem")) {
                        shellProblems.add("Windows Shell item: " + requiredText(row, "problem"));
                    } else {
                        shellEntries.add(new ApplicationEntry(new ApplicationRef(SHELL, requiredText(row, "identity")),
                                requiredText(row, "name")));
                    }
                }
                shellEntries.forEach(entry -> entries.putIfAbsent(entry.ref(), entry));
                reasons.addAll(shellProblems);
                anySourceSucceeded = !shellEntries.isEmpty() || shellProblems.isEmpty();
            } catch (IOException | RuntimeException failure) {
                reasons.add("Windows Shell AppsFolder: " + failure.getMessage());
            }
        } else {
            reasons.add("Windows Shell AppsFolder is available only on Windows");
        }

        var configured = settings.assessment(SETTINGS);
        for (JsonNode row : configured.effective()) {
            var entry = new ApplicationEntry(new ApplicationRef(CONFIGURED, row.path("id").textValue()),
                    row.path("name").textValue());
            entries.put(entry.ref(), entry);
        }
        reasons.addAll(configured.problems());
        if (!anySourceSucceeded && entries.isEmpty() && !configured.problems().isEmpty()) {
            throw new IOException("Application discovery failed: " + String.join("; ", reasons));
        }
        return new ApplicationCatalog(entries.values().stream()
                .sorted(Comparator.comparing(ApplicationEntry::displayName, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(entry -> entry.ref().kind())
                        .thenComparing(entry -> entry.ref().identity()))
                .toList(), reasons);
    }

    public LaunchReceipt launch(ApplicationRef ref, Consumer<String> effect) throws IOException, InterruptedException {
        if (ref.identity().isBlank()) throw new IllegalArgumentException("Expected an application identity");
        return switch (ref.kind()) {
            case SHELL -> {
                try {
                    shell(SHELL_SETUP + SHELL_LAUNCH, Optional.of(ref.identity()));
                } catch (UncertainShellDispatch failure) {
                    effect.accept("Windows Shell dispatch outcome is uncertain for " + ref.identity());
                    throw failure;
                }
                effect.accept("Invoked Windows Shell default verb for " + ref.identity());
                yield new LaunchReceipt(ref, OptionalLong.empty());
            }
            case CONFIGURED -> {
                var configured = settings.assessment(SETTINGS);
                JsonNode row = null;
                for (var candidate : configured.effective()) {
                    if (ref.identity().equals(candidate.path("id").textValue())) {
                        row = candidate;
                        break;
                    }
                }
                if (row == null) {
                    throw new IOException("Configured application missing or invalid: " + ref.identity()
                            + (configured.problems().isEmpty() ? "" : ". " + String.join("; ", configured.problems())));
                }
                var process = command(row)
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .redirectError(ProcessBuilder.Redirect.DISCARD)
                        .start();
                effect.accept("Started configured application " + ref.identity() + " with PID " + process.pid());
                process.getOutputStream().close();
                yield new LaunchReceipt(ref, OptionalLong.of(process.pid()));
            }
            default -> throw new IllegalArgumentException("Unknown application reference kind: " + ref.kind());
        };
    }

    static void openWindowsUri(String uri, Consumer<String> effect) throws IOException, InterruptedException {
        try {
            shell(SHELL_OPEN_URI, Optional.of(uri));
        } catch (UncertainShellDispatch failure) {
            effect.accept("Windows Shell dispatch outcome is uncertain for " + uri);
            throw failure;
        }
    }

    private static String shell(String script, Optional<String> target) throws IOException, InterruptedException {
        if (!isWindows()) throw new UnsupportedOperationException("Windows Shell AppsFolder is unavailable");
        Path powershell = Path.of(System.getenv("SystemRoot"), "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
        String source = """
                $ErrorActionPreference = 'Stop'
                [Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)
                try {
                """ + script
                + "\n} catch { [Console]::Error.WriteLine($_.Exception.Message); exit 1 }";
        String command = Base64.getEncoder().encodeToString(source.getBytes(StandardCharsets.UTF_16LE));
        var builder = ProgramExecution.command(powershell,
                List.of("-NoLogo", "-NoProfile", "-NonInteractive", "-STA", "-EncodedCommand", command),
                Optional.empty());
        target.ifPresent(value -> builder.environment().put(SHELL_TARGET_VARIABLE, value));
        var result = ProgramExecution.run(builder, new byte[0], StandardCharsets.UTF_8, 30_000, ignored -> {});
        if (result.completion() == ProgramCompletion.TIMED_OUT) {
            throw new UncertainShellDispatch("Windows Shell helper timed out");
        }
        if (!result.stdout().complete() || !result.stderr().complete()
                || result.stdout().decodingReplacement() || result.stderr().decodingReplacement()) {
            throw new UncertainShellDispatch("Windows Shell helper output was incomplete or invalid UTF-8");
        }
        int code = result.exitCode().orElse(-1);
        if (code != 0) {
            String message = "Windows Shell helper exited with " + code + ": " + result.stderr().text().strip();
            if (code == 2) throw new UncertainShellDispatch(message);
            throw new IOException(message);
        }
        return result.stdout().text();
    }

    private static final class UncertainShellDispatch extends IOException {
        UncertainShellDispatch(String message) {
            super(message);
        }
    }

    private static Settings.Assessment assessConfigured(JsonNode saved) {
        var effective = JSON.createArrayNode();
        var problems = new ArrayList<String>();
        if (!saved.isArray()) {
            return new Settings.Assessment(effective, List.of("Computer applications must be a JSON array"));
        }
        Set<String> seen = new HashSet<>();
        Set<String> duplicate = new HashSet<>();
        for (JsonNode row : saved) {
            if (row.path("id").isTextual() && !seen.add(row.path("id").textValue())) {
                duplicate.add(row.path("id").textValue());
            }
        }
        for (int index = 0; index < saved.size(); index++) {
            var row = saved.get(index);
            try {
                String id = requiredText(row, "id");
                if (duplicate.contains(id)) throw new IllegalArgumentException("Duplicate application id: " + id);
                requiredText(row, "name");
                command(row);
                effective.add(row);
            } catch (IOException | IllegalArgumentException | SecurityException failure) {
                problems.add("Configured application " + (index + 1) + ": " + failure.getMessage());
            }
        }
        return new Settings.Assessment(effective, problems);
    }

    private static ProcessBuilder command(JsonNode row) throws IOException {
        Path executable = Path.of(requiredText(row, "executable"));
        var arguments = new ArrayList<String>();
        if (row.has("arguments")) {
            if (!row.get("arguments").isArray()) throw new IllegalArgumentException("Expected an argument array");
            for (JsonNode value : row.get("arguments")) {
                if (!value.isTextual()) throw new IllegalArgumentException("Expected text in argument array");
                arguments.add(value.textValue());
            }
        }
        Optional<Path> directory = row.hasNonNull("workingDirectory")
                ? Optional.of(Path.of(requiredText(row, "workingDirectory"))) : Optional.empty();
        return ProgramExecution.command(executable, arguments, directory);
    }

    private static String requiredText(JsonNode row, String name) {
        var value = row.path(name);
        if (!value.isTextual() || value.textValue().isBlank()) {
            throw new IllegalArgumentException("Expected nonblank text field " + name);
        }
        return value.textValue();
    }

    static boolean isWindows() {
        return System.getProperty("os.name").startsWith("Windows");
    }
}
