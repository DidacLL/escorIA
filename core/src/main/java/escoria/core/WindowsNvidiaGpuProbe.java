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

/** Optional NVIDIA driver observations for the first supported GPU environment. */
final class WindowsNvidiaGpuProbe implements SystemResourceProbe.GpuProbe {

    private static final int OUTPUT_LIMIT = 64 * 1024;
    private static final long BYTES_PER_MIB = 1024L * 1024L;

    @Override
    public List<Gpu> read() throws IOException, InterruptedException {
        var process = new ProcessBuilder(executable(), "--query-gpu=uuid,name,memory.total,memory.free",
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
            if (!process.waitFor(2, TimeUnit.SECONDS) || process.exitValue() != 0) {
                return List.of();
            }
            byte[] data = output.get(250, TimeUnit.MILLISECONDS);
            return data.length == OUTPUT_LIMIT ? List.of() : parse(new String(data, StandardCharsets.UTF_8));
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
        return "nvidia-smi.exe";
    }

    static List<Gpu> parse(String output) {
        return output.lines().map(WindowsNvidiaGpuProbe::parseRow)
            .filter(Objects::nonNull).toList();
    }

    private static Gpu parseRow(String line) {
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
            memoryBytes(line.substring(freeStart + 1)));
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
