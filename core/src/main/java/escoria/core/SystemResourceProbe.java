package escoria.core;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.FileStore;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import com.sun.management.OperatingSystemMXBean;
import escoria.protocol.SystemResources;
import escoria.protocol.SystemResources.Gpu;

/** Samples portable host metrics and uses an optional platform probe for GPUs. */
final class SystemResourceProbe implements AutoCloseable {

    interface GpuProbe {
        List<Gpu> read() throws IOException, InterruptedException;
    }

    private static final long GPU_CACHE_NANOS = Duration.ofSeconds(5).toNanos();

    private final Path diskPath;
    private final GpuProbe gpuProbe;
    private final OperatingSystemMXBean os;
    private final SystemResources.Installed installed;
    private record GpuObservation(List<Gpu> gpus, long sampledAt) {}

    private volatile GpuObservation gpuObservation = new GpuObservation(List.of(), 0L);
    private final Object gpuLock = new Object();
    private Thread gpuWorker;
    private boolean closed;
    private final FileStore disk;

    SystemResourceProbe(Path diskPath) {
        this(diskPath, new NvidiaGpuProbe());
    }

    SystemResourceProbe(Path diskPath, GpuProbe gpuProbe) {
        this.diskPath = diskPath.toAbsolutePath().normalize();
        this.gpuProbe = gpuProbe;
        FileStore detected = null;
        try {
            detected = Files.getFileStore(this.diskPath);
        } catch (IOException unavailable) {
            // The Core root may have no observable file store.
        }
        disk = detected;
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
            return disk == null ? null : measurement(disk.getUsableSpace());
        } catch (IOException unavailable) {
            return null;
        }
    }

    private List<Gpu> sampleGpus() {
        GpuObservation current = gpuObservation;
        if (current.sampledAt() == 0L || System.nanoTime() - current.sampledAt() >= GPU_CACHE_NANOS) {
            synchronized (gpuLock) {
                if (!closed && gpuWorker == null && current == gpuObservation) {
                    // A driver utility can be slow or absent. Refresh on demand in a daemon
                    // worker; callers always receive the latest available observation immediately.
                    gpuWorker = Thread.ofPlatform().daemon().name("escoria-gpu-probe").unstarted(this::refreshGpus);
                    gpuWorker.start();
                }
            }
        }
        return current.gpus();
    }

    private void refreshGpus() {
        List<Gpu> gpus = List.of();
        try {
            gpus = List.copyOf(gpuProbe.read());
        } catch (IOException unavailable) {
            // A GPU driver utility is optional.
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } finally {
            synchronized (gpuLock) {
                gpuObservation = new GpuObservation(gpus, System.nanoTime());
                gpuWorker = null;
            }
        }
    }

    @Override
    public void close() {
        synchronized (gpuLock) {
            closed = true;
            if (gpuWorker != null) {
                gpuWorker.interrupt();
            }
        }
    }

    private static Long measurement(long value) {
        return value < 0 ? null : value;
    }
}
