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
import static org.junit.jupiter.api.Assertions.assertFalse;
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

    @Test
    void windowsGpuMergeMatchesByUnambiguousNameWithoutPositionalGuessing() {
        var dxgiRtx = new Gpu("DXGI-1", "NVIDIA GeForce RTX 3080", 10L * 1024 * 1024 * 1024, null, Gpu.Vendor.NVIDIA);
        var dxgiQuadro = new Gpu("DXGI-2", "NVIDIA Quadro P400", 2L * 1024 * 1024 * 1024, null, Gpu.Vendor.NVIDIA);
        var dxgiIntel = new Gpu("DXGI-3", "Intel UHD Graphics", 128L * 1024 * 1024, null, Gpu.Vendor.INTEL);

        var nvRtx = new Gpu("GPU-RTX", "NVIDIA GeForce RTX 3080", null, 8L * 1024 * 1024 * 1024,
            Gpu.Vendor.NVIDIA, "8.6", "572.0");
        var nvOther = new Gpu("GPU-T4", "NVIDIA Tesla T4", 16L * 1024 * 1024 * 1024, 15L * 1024 * 1024 * 1024,
            Gpu.Vendor.NVIDIA, "7.5", "572.0");

        List<Gpu> merged = WindowsGpuProbe.merge(List.of(dxgiRtx, dxgiQuadro, dxgiIntel), List.of(nvRtx, nvOther));
        assertEquals(4, merged.size());
        // Exact unambiguous name match enriches total VRAM from DXGI.
        assertEquals("GPU-RTX", merged.get(0).id());
        assertEquals(10L * 1024 * 1024 * 1024, merged.get(0).totalMemoryBytes());
        assertEquals(8L * 1024 * 1024 * 1024, merged.get(0).freeMemoryBytes());
        // Unmatched DXGI NVIDIA adapter is preserved rather than discarded or overwritten by position.
        assertEquals(dxgiQuadro, merged.get(1));
        assertEquals(dxgiIntel, merged.get(2));
        // Unmatched NVIDIA observation is retained separately without attributing Quadro's DXGI identity.
        assertEquals(nvOther, merged.get(3));
    }

    @Test
    void failedGpuRefreshStripsStaleFreeVramAndDoesNotMarkObservationComplete() throws Exception {
        var initial = new Gpu("GPU-1", "Test GPU", 8192L, 4096L, Gpu.Vendor.NVIDIA, "8.6", "572.0");
        var attempts = new AtomicInteger();
        var failed = new CountDownLatch(1);
        try (var probe = new SystemResourceProbe(directory, () -> {
            if (attempts.incrementAndGet() == 1) {
                return List.of(initial);
            }
            failed.countDown();
            throw new IOException("Driver query failed");
        })) {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            while (!probe.read().gpuObservationComplete() && System.nanoTime() < deadline) {
                Thread.sleep(5);
            }
            var first = probe.read();
            assertTrue(first.gpuObservationComplete());
            assertEquals(4096L, first.gpus().getFirst().freeMemoryBytes());
        }

        // An immediate failure on first probe must never mark gpuObservationComplete = true.
        var initialFailure = new CountDownLatch(1);
        try (var failingProbe = new SystemResourceProbe(directory, () -> {
            initialFailure.countDown();
            throw new IOException("Probe failed");
        })) {
            failingProbe.read();
            assertTrue(initialFailure.await(2, TimeUnit.SECONDS));
            Thread.sleep(50);
            var afterFailure = failingProbe.read();
            assertFalse(afterFailure.gpuObservationComplete());
            assertTrue(afterFailure.gpus().isEmpty());
        }

        // A partial observation preserves known devices without marking full inventory complete.
        var partialSampled = new CountDownLatch(1);
        try (var partialProbe = new SystemResourceProbe(directory, new SystemResourceProbe.GpuProbe() {
            @Override
            public List<Gpu> read() {
                return List.of(initial);
            }

            @Override
            public SystemResourceProbe.GpuSample readSample() {
                partialSampled.countDown();
                return new SystemResourceProbe.GpuSample(List.of(initial), false);
            }
        })) {
            partialProbe.read();
            assertTrue(partialSampled.await(2, TimeUnit.SECONDS));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            while (partialProbe.read().gpus().isEmpty() && System.nanoTime() < deadline) {
                Thread.sleep(5);
            }
            var snapshot = partialProbe.read();
            assertEquals(List.of(initial), snapshot.gpus());
            assertFalse(snapshot.gpuObservationComplete());
        }
    }
}
