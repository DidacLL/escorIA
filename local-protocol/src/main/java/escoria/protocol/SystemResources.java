package escoria.protocol;

import java.util.List;

/**
 * Read-only observations of Core's host. Sizes are in bytes and CPU load is a fraction in [0, 1].
 * A null measurement is unavailable. An empty GPU list means no devices were observed by the current probe.
 * Host and GPU observations may be briefly cached to keep resource queries independent of native sampling.
 */
public record SystemResources(Installed installed, Available available, List<Gpu> gpus) {

    public SystemResources {
        gpus = List.copyOf(gpus);
    }

    /** Logical processors visible to the JVM and the memory total reported by the OS. */
    public record Installed(int logicalProcessors, Long memoryBytes) {}

    public record Available(Double cpuLoad, Long freeMemoryBytes, Disk disk) {}

    /** Space usable by Core on the filesystem containing the given directory. */
    public record Disk(String path, Long usableBytes) {}

    /** The probe's stable device ID pairs the reported capacity with available memory. */
    public record Gpu(String id, String name, Long totalMemoryBytes, Long freeMemoryBytes) {}
}
