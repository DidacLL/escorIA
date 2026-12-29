package escoria.protocol;

import java.util.List;

/**
 * Read-only observations of Core's host. Sizes are in bytes and CPU load is a fraction in [0, 1].
 * A null measurement is unavailable. An empty GPU list means no devices were observed by the current probe. The initial asynchronous GPU observation may still be pending.
 * Host and GPU observations may be briefly cached to keep resource queries independent of native sampling.
 */
public record SystemResources(Installed installed, Available available, List<Gpu> gpus, boolean gpuObservationComplete) {

    public SystemResources {
        gpus = List.copyOf(gpus);
    }

    public SystemResources(Installed installed, Available available, List<Gpu> gpus) {
        this(installed, available, gpus, true);
    }

    /** Logical processors visible to the JVM and the memory total reported by the OS. */
    public record Installed(int logicalProcessors, Long memoryBytes) {}

    public record Available(Double cpuLoad, Long freeMemoryBytes, Disk disk) {}

    /** Space usable by Core on the filesystem containing the given directory. */
    public record Disk(String path, Long usableBytes) {}

    /** A reported accelerator and optional native compatibility information. */
    public record Gpu(String id, String name, Long totalMemoryBytes, Long freeMemoryBytes,
                      Vendor vendor, String computeCapability, String driverVersion) {
        public enum Vendor { NVIDIA, AMD, INTEL, OTHER }

        public Gpu {
            vendor = vendor == null ? Vendor.OTHER : vendor;
        }

        public Gpu(String id, String name, Long totalMemoryBytes, Long freeMemoryBytes) {
            this(id, name, totalMemoryBytes, freeMemoryBytes, Vendor.OTHER, null, null);
        }

        public Gpu(String id, String name, Long totalMemoryBytes, Long freeMemoryBytes, Vendor vendor) {
            this(id, name, totalMemoryBytes, freeMemoryBytes, vendor, null, null);
        }
    }
}
