package escoria.operations.support;

import java.util.List;

import ai.onnxruntime.OrtProvider;
import escoria.protocol.SystemResources;
import escoria.protocol.SystemResources.Gpu;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OnnxAdaptiveHeadroomTest {

    private static final long MODEL_BYTES = 100;

    @Test
    void cpuChoiceUsesObservedMemoryAndCpuHeadroom() {
        assertTrue(OnnxTextEncoder.hasHeadroom(snapshot(4, 0.5, 200L), OrtProvider.CPU, MODEL_BYTES, 2));
        assertFalse(OnnxTextEncoder.hasHeadroom(snapshot(4, 0.5, 99L), OrtProvider.CPU, MODEL_BYTES, 2));
        assertFalse(OnnxTextEncoder.hasHeadroom(snapshot(4, 1.0, 200L), OrtProvider.CPU, MODEL_BYTES, 2));
        assertFalse(OnnxTextEncoder.hasHeadroom(snapshot(1, 0.5, 200L), OrtProvider.CPU, MODEL_BYTES, 2));
        assertTrue(OnnxTextEncoder.hasHeadroom(snapshot(2, null, null), OrtProvider.CPU, MODEL_BYTES, 2));
    }

    @Test
    void gpuMemoryOnlyInformsCudaWhenThereIsOneObservedDevice() {
        var constrained = new Gpu("first", "First", 1000L, 99L);
        var unknown = new Gpu("second", "Second", 1000L, null);
        var adequate = new Gpu("third", "Third", 1000L, 100L);
        assertFalse(OnnxTextEncoder.hasHeadroom(snapshot(4, 0.2, 200L, constrained),
            OrtProvider.CUDA, MODEL_BYTES, 2));
        assertTrue(OnnxTextEncoder.hasHeadroom(snapshot(4, 0.2, 200L, adequate),
            OrtProvider.CUDA, MODEL_BYTES, 2));
        assertTrue(OnnxTextEncoder.hasHeadroom(snapshot(4, 0.2, 200L, unknown),
            OrtProvider.CUDA, MODEL_BYTES, 2));
        assertTrue(OnnxTextEncoder.hasHeadroom(snapshot(4, 0.2, 200L, constrained, unknown),
            OrtProvider.CUDA, MODEL_BYTES, 2));
        assertTrue(OnnxTextEncoder.hasHeadroom(snapshot(4, 0.2, 200L, constrained),
            OrtProvider.DIRECT_ML, MODEL_BYTES, 2));
    }

    private static SystemResources snapshot(int processors, Double load, Long freeMemory, Gpu... devices) {
        return new SystemResources(new SystemResources.Installed(processors, 1000L),
            new SystemResources.Available(load, freeMemory, new SystemResources.Disk(".", null)),
            List.of(devices));
    }
}
