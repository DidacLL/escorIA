package escoria.core;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import com.sun.management.OperatingSystemMXBean;
import escoria.protocol.SystemResources;
import escoria.protocol.SystemResources.Gpu;

/** Samples portable host metrics and uses an optional platform probe for GPUs. */
final class SystemResourceProbe {

    interface GpuProbe {
        List<Gpu> read() throws IOException, InterruptedException;
    }

    private static final long GPU_CACHE_NANOS = Duration.ofSeconds(5).toNanos();

    private final Path diskPath;
    private final GpuProbe gpuProbe;
    private final OperatingSystemMXBean os;
    private final SystemResources.Installed installed;
    private List<Gpu> cachedGpus;
    private long gpuSampleTime;

    SystemResourceProbe(Path diskPath) {
        this(diskPath, System.getProperty("os.name", "").startsWith("Windows")
            ? new WindowsNvidiaGpuProbe() : List::of);
    }

    SystemResourceProbe(Path diskPath, GpuProbe gpuProbe) {
        this.diskPath = diskPath.toAbsolutePath().normalize();
        this.gpuProbe = gpuProbe;
        var bean = ManagementFactory.getOperatingSystemMXBean();
        os = bean instanceof OperatingSystemMXBean extended ? extended : null;
        installed = new SystemResources.Installed(
            bean.getAvailableProcessors(), os == null ? null : measurement(os.getTotalMemorySize()));
    }

    SystemResources read() {
        var gpus = sampleGpus();
        double load = os == null ? -1 : os.getCpuLoad();
        var available = new SystemResources.Available(
            load >= 0 && load <= 1 ? load : null,
            os == null ? null : measurement(os.getFreeMemorySize()),
            new SystemResources.Disk(diskPath.toString(), usableDiskSpace()));
        return new SystemResources(installed, available, gpus);
    }

    private Long usableDiskSpace() {
        try {
            return measurement(Files.getFileStore(diskPath).getUsableSpace());
        } catch (IOException unavailable) {
            return null;
        }
    }

    private synchronized List<Gpu> sampleGpus() {
        if (cachedGpus == null || System.nanoTime() - gpuSampleTime >= GPU_CACHE_NANOS) {
            try {
                cachedGpus = List.copyOf(gpuProbe.read());
            } catch (IOException unavailable) {
                cachedGpus = List.of();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return List.of();
            }
            gpuSampleTime = System.nanoTime();
        }
        return cachedGpus;
    }

    private static Long measurement(long value) {
        return value < 0 ? null : value;
    }
}
