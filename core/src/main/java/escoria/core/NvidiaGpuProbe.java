package escoria.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import escoria.protocol.SystemResources.Gpu;

/** Optional NVIDIA driver observations through the platform-installed nvidia-smi utility. */
final class NvidiaGpuProbe implements SystemResourceProbe.GpuProbe {

    private static final int OUTPUT_LIMIT = 64 * 1024;
    private static final long BYTES_PER_MIB = 1024L * 1024L;

    @Override
    public SystemResourceProbe.GpuSample readSample() throws IOException, InterruptedException {
        // An NVIDIA-only utility cannot establish a complete inventory of non-NVIDIA graphics adapters.
        return new SystemResourceProbe.GpuSample(read(), false);
    }

    List<Gpu> read() throws IOException, InterruptedException {
        // Compatibility fields are available on current drivers. Older drivers can still
        // provide the original capacity observation even if that query is unsupported.
        List<Gpu> detailed = read("uuid,name,memory.total,memory.free,compute_cap,driver_version", true);
        if (detailed != null) {
            return detailed;
        }
        List<Gpu> basic = read("uuid,name,memory.total,memory.free", false);
        if (basic != null) {
            return basic;
        }
        throw new IOException("nvidia-smi exited without GPU observations.");
    }

    private List<Gpu> read(String fields, boolean detailed) throws IOException, InterruptedException {
        var process = new ProcessBuilder(executable(), "--query-gpu=" + fields,
            "--format=csv,noheader,nounits")
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start();
        var output = new FutureTask<>(() -> {
            try (var stream = process.getInputStream()) {
                return stream.readNBytes(OUTPUT_LIMIT);
            }
        });
        Thread.ofVirtual().name("Read GPU observations").start(output);
        try {
            if (!process.waitFor(2, TimeUnit.SECONDS)) {
                throw new IOException("Timed out reading NVIDIA GPU observations.");
            }
            if (process.exitValue() != 0) return null;
            byte[] data = output.get(250, TimeUnit.MILLISECONDS);
            if (data.length == OUTPUT_LIMIT) {
                throw new IOException("NVIDIA GPU observations exceeded output limit.");
            }
            return parse(new String(data, StandardCharsets.UTF_8), detailed);
        } catch (ExecutionException | TimeoutException unavailable) {
            throw new IOException("Could not read NVIDIA GPU observations.", unavailable);
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
            }
            output.cancel(true);
        }
    }

    private static String executable() {
        String root = System.getenv("SystemRoot");
        if (root != null && !root.isBlank()) {
            var executable = Path.of(root, "System32", "nvidia-smi.exe");
            if (Files.isRegularFile(executable)) {
                return executable.toString();
            }
        }
        return "nvidia-smi";
    }

    static List<Gpu> parse(String output) {
        return parse(output, false);
    }

    private static List<Gpu> parse(String output, boolean detailed) {
        return output.lines().map(line -> parseRow(line, detailed))
            .filter(Objects::nonNull).toList();
    }

    private static Gpu parseRow(String line, boolean detailed) {
        String driver = null;
        String capability = null;
        if (detailed) {
            int last = line.lastIndexOf(',');
            int previous = line.lastIndexOf(',', last - 1);
            if (previous < 0 || last <= previous) return null;
            driver = availableValue(line.substring(last + 1));
            capability = availableValue(line.substring(previous + 1, last));
            line = line.substring(0, previous);
        }
        // The UUID and memory fields have no commas. Keep the whole name between them.
        int idEnd = line.indexOf(',');
        int freeStart = line.lastIndexOf(',');
        int totalStart = line.lastIndexOf(',', freeStart - 1);
        if (idEnd < 0 || totalStart <= idEnd) {
            return null;
        }
        String id = line.substring(0, idEnd).strip();
        String name = line.substring(idEnd + 1, totalStart).strip();
        if (id.isEmpty() || name.isEmpty()) {
            return null;
        }
        if (name.length() >= 2 && name.startsWith("\"") && name.endsWith("\"")) {
            name = name.substring(1, name.length() - 1).replace("\"\"", "\"");
        }
        return new Gpu(id, name, memoryBytes(line.substring(totalStart + 1, freeStart)),
            memoryBytes(line.substring(freeStart + 1)), Gpu.Vendor.NVIDIA, capability, driver);
    }

    private static String availableValue(String text) {
        String value = text.strip();
        return value.isBlank() || value.startsWith("[") ? null : value;
    }

    private static Long memoryBytes(String text) {
        try {
            long mib = Long.parseLong(text.strip());
            return mib < 0 ? null : Math.multiplyExact(mib, BYTES_PER_MIB);
        } catch (NumberFormatException | ArithmeticException unavailable) {
            return null;
        }
    }
}
