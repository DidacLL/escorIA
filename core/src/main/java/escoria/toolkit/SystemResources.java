package escoria.toolkit;

import com.sun.management.OperatingSystemMXBean;

import java.lang.management.ManagementFactory;

/**
 * Lightweight local hardware telemetry helper used by adaptive Family selection strategies
 * ({@code adaptive(Core)}) to decide between lighter CPU algorithms and heavier neural/LLM paths.
 */
public final class SystemResources {

    private SystemResources() {}

    /** Recent system-wide CPU load in {@code [0.0, 1.0]}, or {@code -1.0} if unavailable. */
    public static double cpuLoad() {
        var bean = ManagementFactory.getOperatingSystemMXBean();
        if (bean instanceof OperatingSystemMXBean os) {
            return os.getCpuLoad();
        }
        return -1.0;
    }

    /** Currently free physical memory in MiB, or {@code -1} if unavailable. */
    public static long freeMemoryMiB() {
        var bean = ManagementFactory.getOperatingSystemMXBean();
        if (bean instanceof OperatingSystemMXBean os) {
            return os.getFreeMemorySize() / (1024L * 1024L);
        }
        return -1L;
    }

    /**
     * Returns {@code true} when CPU load exceeds 80% or free physical memory drops below
     * {@code minFreeMiB}.
     */
    public static boolean isUnderLoad(long minFreeMiB) {
        double cpu = cpuLoad();
        long free = freeMemoryMiB();
        return (cpu >= 0.80) || (free >= 0 && free < minFreeMiB);
    }
}
