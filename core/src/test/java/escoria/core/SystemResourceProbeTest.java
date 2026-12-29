package escoria.core;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CompletableFuture;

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
    void samplesPortableResourcesAndSharesTheGpuObservationAcrossReads() throws Exception {
        var gpu = new Gpu("gpu-id", "Test device", 4096L, 2048L);
        var reads = new AtomicInteger();
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var probe = new SystemResourceProbe(directory, () -> {
            reads.incrementAndGet();
            entered.countDown();
            release.await();
            return List.of(gpu);
        })) {
            var first = CompletableFuture.supplyAsync(probe::read).get(1, TimeUnit.SECONDS);
            assertTrue(first.installed().logicalProcessors() > 0);
            assertEquals(directory.toAbsolutePath().normalize().toString(), first.available().disk().path());
            assertNotNull(first.available().disk().usableBytes());
            assertTrue(first.gpus().isEmpty());
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            for (int i = 0; i < 10; i++) {
                assertTrue(CompletableFuture.supplyAsync(probe::read).get(1, TimeUnit.SECONDS).gpus().isEmpty());
            }
            assertEquals(1, reads.get());
            release.countDown();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            while (probe.read().gpus().isEmpty() && System.nanoTime() < deadline) {
                Thread.sleep(5);
            }
            assertEquals(List.of(gpu), probe.read().gpus());
            assertEquals(1, reads.get());
        } finally {
            release.countDown();
        }
    }

    @Test
    void unavailableGpuOrDiskMeasurementsDoNotBlockTheSnapshot() {
        try (var probe = new SystemResourceProbe(directory.resolve("absent"), () -> {
            throw new IOException("Driver tool unavailable");
        })) {
            var snapshot = probe.read();
            assertTrue(snapshot.installed().logicalProcessors() > 0);
            assertTrue(snapshot.gpus().isEmpty());
            assertNull(snapshot.available().disk().usableBytes());
        }
    }

    @Test
    void keepsGpuMemoryInBytesAndDistinguishesZeroFromUnknown() {
        assertEquals(List.of(
            new Gpu("GPU-1", "NVIDIA first", 4294967296L, 0L, Gpu.Vendor.NVIDIA),
            new Gpu("GPU-2", "NVIDIA second, example", 8589934592L, null, Gpu.Vendor.NVIDIA)
        ), NvidiaGpuProbe.parse("""
            GPU-1, NVIDIA first, 4096, 0
            GPU-2, "NVIDIA second, example", 8192, [N/A]
            invalid line
            """));
    }

    @Test
    void windowsDxgiProbeMapsVendorIdsAndEnumeratesWithoutPowerShell() throws Exception {
        assertEquals(Gpu.Vendor.NVIDIA, WindowsGpuProbe.vendorForPciId(0x10DE));
        assertEquals(Gpu.Vendor.AMD, WindowsGpuProbe.vendorForPciId(0x1002));
        assertEquals(Gpu.Vendor.INTEL, WindowsGpuProbe.vendorForPciId(0x8086));
        assertEquals(Gpu.Vendor.OTHER, WindowsGpuProbe.vendorForPciId(0x1234));

        if (System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).startsWith("windows")) {
            long start = System.nanoTime();
            List<Gpu> gpus = new WindowsGpuProbe().read();
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            assertNotNull(gpus);
            for (Gpu gpu : gpus) {
                assertNotNull(gpu.id());
                assertTrue(!gpu.name().isBlank());
            }
            assertTrue(elapsedMs < 5000, "DXGI probe should complete rapidly, took " + elapsedMs + "ms");
        }
    }
}
