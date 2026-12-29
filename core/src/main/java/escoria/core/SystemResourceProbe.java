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

    record GpuSample(List<Gpu> gpus, boolean complete) {
        GpuSample {
            gpus = List.copyOf(gpus);
        }
    }

    interface GpuProbe {
        List<Gpu> read() throws IOException, InterruptedException;

        default GpuSample readSample() throws IOException, InterruptedException {
            return new GpuSample(read(), true);
        }
    }

    private static final long GPU_CACHE_NANOS = Duration.ofSeconds(5).toNanos();
    private static final long HOST_CACHE_NANOS = Duration.ofSeconds(1).toNanos();

    private final Path diskPath;
    private final GpuProbe gpuProbe;
    private final OperatingSystemMXBean os;
    private final SystemResources.Installed installed;
    private record GpuObservation(List<Gpu> gpus, long sampledAt, boolean attempted, boolean complete) {}
    private record HostObservation(SystemResources.Available available, long sampledAt) {}

    private volatile GpuObservation gpuObservation = new GpuObservation(List.of(), 0L, false, false);
    private volatile HostObservation hostObservation;
    private final Object observationLock = new Object();
    private Thread gpuWorker;
    private Thread hostWorker;
    private boolean closed;
    private final FileStore disk;

    SystemResourceProbe(Path diskPath) {
        this(diskPath, System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).startsWith("windows")
            ? new WindowsGpuProbe() : new NvidiaGpuProbe());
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
        // Initial host data is captured during Core startup. Refreshes can involve native OS
        // counters or a slow filesystem, so callers of read subsequently use cached observations.
        hostObservation = new HostObservation(readHost(), System.nanoTime());
    }

    SystemResources read() {
        var gpus = sampleGpus();
        return new SystemResources(installed, sampleHost(), gpus.gpus(), gpus.complete());
    }

    private SystemResources.Available readHost() {
        double load = os == null ? -1 : os.getCpuLoad();
        return new SystemResources.Available(
            load >= 0 && load <= 1 ? load : null,
            os == null ? null : measurement(os.getFreeMemorySize()),
            new SystemResources.Disk(diskPath.toString(), usableDiskSpace()));
    }

    private Long usableDiskSpace() {
        try {
            return disk == null ? null : measurement(disk.getUsableSpace());
        } catch (IOException unavailable) {
            return null;
        }
    }

    private SystemResources.Available sampleHost() {
        HostObservation current = hostObservation;
        if (System.nanoTime() - current.sampledAt() >= HOST_CACHE_NANOS) {
            synchronized (observationLock) {
                if (!closed && hostWorker == null && current == hostObservation) {
                    hostWorker = Thread.ofPlatform().daemon().name("escoria-host-probe").unstarted(this::refreshHost);
                    hostWorker.start();
                }
            }
        }
        return current.available();
    }

    private void refreshHost() {
        try {
            hostObservation = new HostObservation(readHost(), System.nanoTime());
        } finally {
            synchronized (observationLock) {
                hostWorker = null;
            }
        }
    }

    private GpuObservation sampleGpus() {
        GpuObservation current = gpuObservation;
        if (!current.attempted() || System.nanoTime() - current.sampledAt() >= GPU_CACHE_NANOS) {
            synchronized (observationLock) {
                if (!closed && gpuWorker == null && current == gpuObservation) {
                    // A driver utility can be slow or absent. Refresh on demand in a daemon
                    // worker; callers always receive the latest available observation immediately.
                    gpuWorker = Thread.ofPlatform().daemon().name("escoria-gpu-probe").unstarted(this::refreshGpus);
                    gpuWorker.start();
                }
            }
        }
        return current;
    }

    private void refreshGpus() {
        GpuSample sample = null;
        boolean wasInterrupted = false;
        try {
            sample = gpuProbe.readSample();
        } catch (IOException unavailable) {
            // A GPU driver utility is optional; preserve device identity without stale free VRAM.
        } catch (InterruptedException interrupted) {
            wasInterrupted = true;
            Thread.currentThread().interrupt();
        } finally {
            synchronized (observationLock) {
                if (sample != null) {
                    gpuObservation = new GpuObservation(sample.gpus(), System.nanoTime(), true, sample.complete());
                } else {
                    GpuObservation current = gpuObservation;
                    List<Gpu> retained = stripAvailableMemory(current.gpus());
                    gpuObservation = wasInterrupted
                        ? new GpuObservation(retained, current.sampledAt(), current.attempted(), false)
                        : new GpuObservation(retained, System.nanoTime(), true, false);
                }
                gpuWorker = null;
            }
        }
    }

    private static List<Gpu> stripAvailableMemory(List<Gpu> gpus) {
        if (gpus.isEmpty()) {
            return gpus;
        }
        return gpus.stream()
            .map(gpu -> gpu.freeMemoryBytes() == null ? gpu : new Gpu(
                gpu.id(),
                gpu.name(),
                gpu.totalMemoryBytes(),
                null,
                gpu.vendor(),
                gpu.computeCapability(),
                gpu.driverVersion()
            ))
            .toList();
    }

    @Override
    public void close() {
        synchronized (observationLock) {
            closed = true;
            if (gpuWorker != null) gpuWorker.interrupt();
            if (hostWorker != null) hostWorker.interrupt();
        }
    }

    private static Long measurement(long value) {
        return value < 0 ? null : value;
    }
}
