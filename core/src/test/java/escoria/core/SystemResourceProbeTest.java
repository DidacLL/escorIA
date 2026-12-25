package escoria.core;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import escoria.protocol.SystemResources.Gpu;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SystemResourceProbeTest {

    @TempDir Path directory;

    @Test
    void samplesPortableResourcesAndSharesTheGpuObservationAcrossReads() {
        var gpu = new Gpu("gpu-id", "Test device", 4096L, 2048L);
        var reads = new AtomicInteger();
        var probe = new SystemResourceProbe(directory, () -> {
            reads.incrementAndGet();
            return List.of(gpu);
        });

        var first = probe.read();
        assertTrue(first.installed().logicalProcessors() > 0);
        assertEquals(directory.toAbsolutePath().normalize().toString(), first.available().disk().path());
        assertNotNull(first.available().disk().usableBytes());
        assertEquals(List.of(gpu), first.gpus());
        assertEquals(first.gpus(), probe.read().gpus());
        assertEquals(1, reads.get());
    }

    @Test
    void unavailableGpuOrDiskMeasurementsDoNotBlockTheSnapshot() {
        var probe = new SystemResourceProbe(directory.resolve("absent"), () -> {
            throw new IOException("Driver tool unavailable");
        });

        var snapshot = probe.read();
        assertTrue(snapshot.installed().logicalProcessors() > 0);
        assertTrue(snapshot.gpus().isEmpty());
        assertNull(snapshot.available().disk().usableBytes());
    }

    @Test
    void keepsGpuMemoryInBytesAndDistinguishesZeroFromUnknown() {
        assertEquals(List.of(
            new Gpu("GPU-1", "NVIDIA first", 4294967296L, 0L),
            new Gpu("GPU-2", "NVIDIA second, example", 8589934592L, null)
        ), WindowsNvidiaGpuProbe.parse("""
            GPU-1, NVIDIA first, 4096, 0
            GPU-2, "NVIDIA second, example", 8192, [N/A]
            invalid line
            """));
    }
}
