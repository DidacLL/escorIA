package escoria.core.computer;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import escoria.callable.NoInput;
import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.computer.ApplicationCatalog;
import escoria.callable.computer.ApplicationEntry;
import escoria.callable.computer.ApplicationRef;
import escoria.callable.computer.LaunchReceipt;
import escoria.callable.computer.ProgramCompletion;
import escoria.core.Settings;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;

public final class ApplicationOperations {
    public static final String SETTINGS_GROUP = "computerApplications";
    private static final String SHELL = "windows-shell";
    private static final String CONFIGURED = "configured-executable";
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final String COMMON_SCRIPT = """
            $ErrorActionPreference = 'Stop'
            $ProgressPreference = 'SilentlyContinue'
            [Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)
            try {
                $shell = New-Object -ComObject Shell.Application
                $folder = $shell.NameSpace('shell:AppsFolder')
                if ($null -eq $folder) { throw 'Windows Shell AppsFolder did not resolve' }
                $items = $folder.Items()
                if ($null -eq $items) { throw 'Windows Shell AppsFolder did not return its items' }
            """;
    private static final String SCRIPT_END = """
            } catch {
                [Console]::Error.WriteLine($_.Exception.Message)
                exit 1
            }
            """;
    private static final String DISCOVER_SCRIPT = COMMON_SCRIPT + """
                $entries = @(foreach ($item in $items) {
                    try {
                        $identity = [string]$item.Path
                        $name = [string]$item.Name
                        if (-not $item.IsFolder -and -not [string]::IsNullOrWhiteSpace($identity) -and
                                -not [string]::IsNullOrWhiteSpace($name)) {
                            @{identity = $identity; name = $name}
                        }
                    } catch {
                        [Console]::Error.WriteLine('Could not inspect Shell item: ' + $_.Exception.Message)
                    }
                })
                ConvertTo-Json -InputObject $entries -Depth 3 -Compress
            """ + SCRIPT_END;
    private static final String LAUNCH_SCRIPT = COMMON_SCRIPT + """
                $matches = @(foreach ($item in $items) {
                    if (-not $item.IsFolder -and
                            [string]::Equals([string]$item.Path, $env:ESCORIA_SHELL_ID, [StringComparison]::Ordinal)) {
                        $item
                    }
                })
                if ($matches.Count -ne 1) { throw 'Shell identity is missing or ambiguous in AppsFolder' }
                [void]$matches[0].InvokeVerb()
            """ + SCRIPT_END;

    private ApplicationOperations() {}

    public static void registerSettings(Settings settings) {
        settings.register(SETTINGS_GROUP, "computer-applications.json", JSON.createArrayNode(), false,
                ApplicationOperations::assess);
    }

    private static Settings.Assessment assess(JsonNode saved) {
        if (!saved.isArray()) {
            return new Settings.Assessment(JSON.nullNode(), List.of("Computer applications must be an array"));
        }
        var entries = JSON.createArrayNode();
        var counts = new HashMap<String, Integer>();
        saved.forEach(row -> {
            var id = row.path("id");
            if (id.isTextual()) counts.merge(id.textValue(), 1, Integer::sum);
        });

        var problems = new ArrayList<String>();
        int index = 0;
        for (JsonNode row : saved) {
            index++;
            try {
                String id = field(row, "id");
                if (counts.get(id) != 1) throw new IllegalArgumentException("Duplicate id: " + id);
                field(row, "name");
                configuredCommand(row);
                entries.add(row);
            } catch (IOException | IllegalArgumentException | SecurityException invalid) {
                problems.add("Application entry " + index + ": " + invalid.getMessage());
            }
        }
        return new Settings.Assessment(!saved.isEmpty() && entries.isEmpty() ? JSON.nullNode() : entries, problems);
    }

    public static final class Discover extends Operation<NoInput, ApplicationCatalog> {
        private final Settings settings;

        public Discover(RuntimeBindings bindings, Settings settings) {
            super(bindings);
            this.settings = settings;
        }

        @Override
        protected ApplicationCatalog execute(NoInput input) throws Exception {
            var entries = new LinkedHashMap<ApplicationRef, ApplicationEntry>();
            var problems = new ArrayList<String>();
            boolean shellSucceeded = false;
            if (RunProgram.WINDOWS) {
                try {
                    var shell = shell(DISCOVER_SCRIPT, null);
                    var rows = JSON.readTree(shell.stdout().text());
                    if (rows == null || !rows.isArray()) throw new IOException("Expected an array of Shell items");
                    for (JsonNode row : rows) {
                        try {
                            add(entries, SHELL, field(row, "identity"), field(row, "name"));
                        } catch (IllegalArgumentException invalid) {
                            problems.add("Windows Shell: " + invalid.getMessage());
                        }
                    }
                    if (!shell.stderr().text().isBlank()) {
                        problems.add("Windows Shell: " + shell.stderr().text().strip());
                    }
                    shellSucceeded = true;
                } catch (IOException | IllegalArgumentException | SecurityException unavailable) {
                    problems.add("Windows Shell: " + unavailable.getMessage());
                }
            }

            var configured = settings.assessed(SETTINGS_GROUP);
            for (String problem : configured.problems()) problems.add("Configured applications: " + problem);
            if (configured.effective().isArray()) {
                for (JsonNode row : configured.effective()) {
                    add(entries, CONFIGURED, field(row, "id"), field(row, "name"));
                }
            } else if (!shellSucceeded) {
                throw new IOException("Application discovery failed: " + String.join("; ", problems));
            }

            var ordered = entries.values().stream().sorted(
                    Comparator.comparing(ApplicationEntry::displayName, String.CASE_INSENSITIVE_ORDER)
                            .thenComparing(ApplicationEntry::displayName)
                            .thenComparing(entry -> entry.ref().kind())
                            .thenComparing(entry -> entry.ref().identity())).toList();
            return new ApplicationCatalog(ordered, problems);
        }
    }

    public static final class Launch extends Operation<ApplicationRef, LaunchReceipt> {
        private final Settings settings;

        public Launch(RuntimeBindings bindings, Settings settings) {
            super(bindings);
            this.settings = settings;
        }

        @Override
        protected LaunchReceipt execute(ApplicationRef input) throws Exception {
            if (input.identity().isBlank() || input.identity().indexOf('\0') >= 0) {
                throw new IllegalArgumentException("Expected a nonempty application identity");
            }
            if (SHELL.equals(input.kind())) {
                if (!RunProgram.WINDOWS) throw new UnsupportedOperationException("Windows Shell is unavailable");
                shell(LAUNCH_SCRIPT, input.identity());
                reportEffect("Requested Windows Shell dispatch of " + input.identity());
                return new LaunchReceipt(input, OptionalLong.empty());
            }
            if (!CONFIGURED.equals(input.kind())) {
                throw new IllegalArgumentException("Unknown application reference kind: " + input.kind());
            }
            var configured = settings.assessed(SETTINGS_GROUP);
            for (JsonNode row : configured.effective()) {
                if (input.identity().equals(field(row, "id"))) {
                    var process = configuredCommand(row).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                            .redirectError(ProcessBuilder.Redirect.DISCARD).start();
                    reportEffect("Started configured application " + input.identity() + " as PID " + process.pid());
                    process.getOutputStream().close();
                    return new LaunchReceipt(input, OptionalLong.of(process.pid()));
                }
            }
            String problems = String.join("; ", configured.problems());
            throw new IllegalArgumentException("Unavailable configured application: " + input.identity()
                    + (problems.isEmpty() ? "" : " (" + problems + ")"));
        }
    }

    private static ProcessBuilder configuredCommand(JsonNode row) throws IOException {
        var arguments = new ArrayList<String>();
        if (row.has("arguments")) {
            JsonNode supplied = row.get("arguments");
            if (!supplied.isArray()) throw new IllegalArgumentException("Expected an argument array");
            for (JsonNode argument : supplied) {
                if (!argument.isTextual()) throw new IllegalArgumentException("Expected an argument string");
                arguments.add(argument.textValue());
            }
        }
        var directory = row.hasNonNull("workingDirectory")
                ? Optional.of(Path.of(field(row, "workingDirectory"))) : Optional.<Path>empty();
        return RunProgram.command(Path.of(field(row, "executable")), arguments, directory);
    }

    private static void add(LinkedHashMap<ApplicationRef, ApplicationEntry> entries, String kind, String identity,
                            String name) {
        var ref = new ApplicationRef(kind, identity);
        entries.putIfAbsent(ref, new ApplicationEntry(ref, name));
    }

    private static String field(JsonNode row, String name) {
        var value = row.path(name);
        if (!value.isTextual() || value.textValue().isBlank()) {
            throw new IllegalArgumentException("Expected a nonempty " + name);
        }
        return value.textValue();
    }

    private static escoria.callable.computer.ProgramResult shell(String script, String identity) throws Exception {
        String systemRoot = System.getenv("SystemRoot");
        if (systemRoot == null || systemRoot.isBlank()) throw new IOException("SystemRoot is unavailable");
        Path powershell = Path.of(systemRoot, "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
        String encoded = Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
        var builder = RunProgram.command(powershell,
                List.of("-NoProfile", "-NonInteractive", "-STA", "-EncodedCommand", encoded), Optional.empty());
        if (identity != null) builder.environment().put("ESCORIA_SHELL_ID", identity);
        var result = RunProgram.run(builder, ByteBuffer.allocate(0), StandardCharsets.UTF_8, 60_000, ignored -> {});
        if (result.completion() == ProgramCompletion.TIMED_OUT) {
            throw new IOException("Windows Shell helper timed out");
        }
        if (!result.stdout().complete() || !result.stderr().complete()
                || result.stdout().decodingReplacement() || result.stderr().decodingReplacement()) {
            throw new IOException("Windows Shell helper returned incomplete or invalid UTF-8 output");
        }
        if (result.exitCode().orElse(-1) != 0) {
            throw new IOException("Windows Shell helper exited with code " + result.exitCode().orElse(-1)
                    + ": " + result.stderr().text().strip());
        }
        return result;
    }
}
