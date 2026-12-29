package escoria.core;

import escoria.protocol.SystemResources.Gpu;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Windows hardware inventory acquired once, with on-demand NVIDIA driver memory observations. */
final class WindowsGpuProbe implements SystemResourceProbe.GpuProbe {
    private static final int OUTPUT_LIMIT = 64 * 1024;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final NvidiaGpuProbe nvidia = new NvidiaGpuProbe();
    private List<Gpu> inventory;
    private List<Gpu> lastNvidia = List.of();
    private boolean checkNvidia = true;

    @Override
    public List<Gpu> read() throws InterruptedException {
        boolean inventoryKnown = inventory != null;
        if (!inventoryKnown) {
            try {
                inventory = inventory();
                inventoryKnown = true;
            } catch (IOException unavailable) {
                // Retry hardware inventory on a subsequent sample rather than locking it empty.
            }
        }
        List<Gpu> knownInventory = inventory == null ? List.of() : inventory;
        List<Gpu> observed = List.of();
        if (checkNvidia) {
            try {
                observed = nvidia.read();
            } catch (IOException unavailable) {
                // Retain installed device information even when current memory is unavailable.
            }
            if (inventoryKnown) {
                checkNvidia = !observed.isEmpty() || !lastNvidia.isEmpty()
                    || knownInventory.stream().anyMatch(gpu -> gpu.vendor() == Gpu.Vendor.NVIDIA);
            }
            if (!observed.isEmpty()) {
                lastNvidia = observed;
            } else {
                observed = lastNvidia.stream().map(gpu -> new Gpu(gpu.id(), gpu.name(), gpu.totalMemoryBytes(),
                    null, gpu.vendor(), gpu.computeCapability(), gpu.driverVersion())).toList();
            }
        }
        return merge(knownInventory, observed);
    }

    /** Prefer the driver inventory for its active NVIDIA devices, retaining other vendors. */
    static List<Gpu> merge(List<Gpu> inventory, List<Gpu> nvidia) {
        if (nvidia.isEmpty()) return inventory;
        var result = new ArrayList<>(nvidia);
        for (Gpu gpu : inventory) {
            if (gpu.vendor() != Gpu.Vendor.NVIDIA) result.add(gpu);
        }
        return List.copyOf(result);
    }

    private static List<Gpu> inventory() throws IOException, InterruptedException {
        var process = new ProcessBuilder(powerShellExecutable(), "-NoProfile", "-NonInteractive", "-Command", """
            $ErrorActionPreference = 'Stop'
            $WarningPreference = 'SilentlyContinue'
            $ProgressPreference = 'SilentlyContinue'
            [Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)
            $devices = @(Get-CimInstance Win32_VideoController | ForEach-Object {
                $id = $_.PNPDeviceID
                # PCI/ACPI hardware devices exclude USB display endpoints and remote software displays.
                if ($id -like 'PCI\\VEN_*' -or $id -like 'ACPI\\*') {
                    $memory = $null
                    try {
                        $device = Get-ItemProperty -LiteralPath ('HKLM:\\SYSTEM\\CurrentControlSet\\Enum\\' + $id)
                        $driver = Get-ItemProperty -LiteralPath ('HKLM:\\SYSTEM\\CurrentControlSet\\Control\\Class\\' + $device.Driver)
                        $value = $driver.'HardwareInformation.qwMemorySize'
                        if ($value -is [long] -and $value -gt 0) {
                            $memory = $value
                        } elseif ($value -is [byte[]] -and $value.Length -ge 8) {
                            $parsed = [BitConverter]::ToInt64($value, 0)
                            if ($parsed -gt 0) { $memory = $parsed }
                        }
                    } catch { }
                    [pscustomobject]@{ id = $id; name = $_.Name; memory = $memory; driver = $_.DriverVersion }
                }
            })
            ConvertTo-Json -InputObject $devices -Compress
            """).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        var output = new FutureTask<>(() -> {
            try (var stream = process.getInputStream()) {
                return stream.readNBytes(OUTPUT_LIMIT);
            }
        });
        Thread.ofVirtual().name("Read Windows GPU inventory").start(output);
        try {
            if (!process.waitFor(8, TimeUnit.SECONDS) || process.exitValue() != 0) {
                throw new IOException("Windows GPU inventory was unavailable.");
            }
            byte[] data = output.get(250, TimeUnit.MILLISECONDS);
            if (data.length == OUTPUT_LIMIT) throw new IOException("Windows GPU inventory exceeded output limit.");
            return parse(new String(data, StandardCharsets.UTF_8));
        } catch (ExecutionException | TimeoutException unavailable) {
            throw new IOException("Could not read Windows GPU inventory.", unavailable);
        } finally {
            if (process.isAlive()) process.destroyForcibly();
            output.cancel(true);
        }
    }

    static List<Gpu> parse(String json) throws IOException {
        var devices = new LinkedHashMap<String, Gpu>();
        try {
            var entries = JSON.readTree(json);
            if (entries == null || !entries.isArray()) throw new IOException("Invalid Windows GPU inventory.");
            for (var entry : entries) {
                var id = entry.path("id");
                var name = entry.path("name");
                if (!id.isString() || !name.isString() || id.asString().isBlank() || name.asString().isBlank()) continue;
                String deviceId = id.asString();
                var memory = entry.path("memory");
                var driver = entry.path("driver");
                Gpu.Vendor vendor = vendor(deviceId);
                // Win32_VideoController.AdapterRAM is 32-bit and may wrap for modern GPUs.
                // Report only a driver-supplied 64-bit memory size, and leave available VRAM unknown.
                devices.putIfAbsent(deviceId.toUpperCase(Locale.ROOT), new Gpu(deviceId, name.asString(),
                    memory.isIntegralNumber() && memory.asLong() > 0 ? memory.asLong() : null, null, vendor, null,
                    vendor != Gpu.Vendor.NVIDIA && driver.isString() ? driver.asString() : null));
            }
        } catch (JacksonException invalid) {
            throw new IOException("Could not decode Windows GPU inventory.", invalid);
        }
        return List.copyOf(devices.values());
    }

    private static Gpu.Vendor vendor(String deviceId) {
        String id = deviceId.toUpperCase(Locale.ROOT);
        if (id.startsWith("PCI\\VEN_10DE&")) return Gpu.Vendor.NVIDIA;
        if (id.startsWith("PCI\\VEN_1002&") || id.startsWith("PCI\\VEN_1022&")) return Gpu.Vendor.AMD;
        if (id.startsWith("PCI\\VEN_8086&")) return Gpu.Vendor.INTEL;
        return Gpu.Vendor.OTHER;
    }

    private static String powerShellExecutable() {
        String windows = System.getenv("SystemRoot");
        if (windows != null && !windows.isBlank()) {
            var executable = Path.of(windows, "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
            if (Files.isRegularFile(executable)) return executable.toString();
        }
        return "powershell.exe";
    }
}
