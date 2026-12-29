package escoria.core;

import escoria.protocol.SystemResources.Gpu;
import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_CHAR;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

/**
 * Windows hardware GPU inventory acquired directly via DXGI 1.1 Panama FFM ({@code dxgi.dll}),
 * combined with on-demand NVIDIA driver observations for live free VRAM and CUDA compatibility.
 */
final class WindowsGpuProbe implements SystemResourceProbe.GpuProbe {

    private final NvidiaGpuProbe nvidia = new NvidiaGpuProbe();
    private List<Gpu> inventory;
    private List<Gpu> lastNvidia = List.of();
    private boolean checkNvidia = true;

    @Override
    public synchronized List<Gpu> read() throws IOException, InterruptedException {
        return readSample().gpus();
    }

    @Override
    public synchronized SystemResourceProbe.GpuSample readSample() throws IOException, InterruptedException {
        boolean inventoryKnown = inventory != null;
        IOException dxgiFailure = null;
        if (!inventoryKnown) {
            try {
                inventory = Dxgi.enumerateHardwareAdapters();
                inventoryKnown = true;
            } catch (IOException unavailable) {
                dxgiFailure = unavailable;
            } catch (LinkageError unavailable) {
                dxgiFailure = new IOException("DXGI hardware enumeration is unavailable.", unavailable);
            }
        }
        List<Gpu> knownInventory = inventory == null ? List.of() : inventory;
        List<Gpu> observed = List.of();
        IOException nvidiaFailure = null;
        if (checkNvidia) {
            try {
                observed = nvidia.read();
            } catch (IOException unavailable) {
                nvidiaFailure = unavailable;
            }
            if (inventoryKnown) {
                checkNvidia = !observed.isEmpty() || !lastNvidia.isEmpty()
                    || knownInventory.stream().anyMatch(gpu -> gpu.vendor() == Gpu.Vendor.NVIDIA);
            }
            if (!observed.isEmpty()) {
                lastNvidia = observed;
            } else {
                observed = lastNvidia.stream().map(gpu -> new Gpu(gpu.id(), gpu.name(), gpu.totalMemoryBytes(),
                    null, gpu.vendor(), gpu.computeCapability(), gpu.driverVersion())).toList();
            }
        }
        if (!inventoryKnown && observed.isEmpty()) {
            throw dxgiFailure != null ? dxgiFailure
                : nvidiaFailure != null ? nvidiaFailure
                : new IOException("Could not observe graphics hardware.");
        }
        // Only mark the observation complete when full DXGI hardware inventory succeeded.
        return new SystemResourceProbe.GpuSample(merge(knownInventory, observed), inventoryKnown);
    }

    /**
     * Merge DXGI hardware inventory with active NVIDIA driver observations, associating entries
     * only when supported by an unambiguous normalized name match across both sources. Unmatched
     * DXGI adapters and unmatched NVIDIA observations are both retained without guessing identity
     * by enumeration position.
     */
    static List<Gpu> merge(List<Gpu> inventory, List<Gpu> nvidia) {
        if (nvidia.isEmpty()) {
            return inventory;
        }
        if (inventory.isEmpty()) {
            return List.copyOf(nvidia);
        }
        var dxgiNvidiaIndices = new ArrayList<Integer>();
        var dxgiNameCounts = new LinkedHashMap<String, Integer>();
        for (int i = 0; i < inventory.size(); i++) {
            Gpu gpu = inventory.get(i);
            if (gpu.vendor() == Gpu.Vendor.NVIDIA) {
                dxgiNvidiaIndices.add(i);
                String normalized = normalizeGpuName(gpu.name());
                if (!normalized.isEmpty()) {
                    dxgiNameCounts.merge(normalized, 1, Integer::sum);
                }
            }
        }
        if (dxgiNvidiaIndices.isEmpty()) {
            var result = new ArrayList<Gpu>(nvidia.size() + inventory.size());
            result.addAll(nvidia);
            result.addAll(inventory);
            return List.copyOf(result);
        }

        var nvidiaNameCounts = new LinkedHashMap<String, Integer>();
        for (Gpu gpu : nvidia) {
            String normalized = normalizeGpuName(gpu.name());
            if (!normalized.isEmpty()) {
                nvidiaNameCounts.merge(normalized, 1, Integer::sum);
            }
        }

        Gpu[] matchedForSlot = new Gpu[dxgiNvidiaIndices.size()];
        var unmatchedNvidia = new ArrayList<Gpu>();
        for (Gpu nvGpu : nvidia) {
            String targetName = normalizeGpuName(nvGpu.name());
            if (!targetName.isEmpty()
                    && dxgiNameCounts.getOrDefault(targetName, 0) == 1
                    && nvidiaNameCounts.getOrDefault(targetName, 0) == 1) {
                for (int slot = 0; slot < dxgiNvidiaIndices.size(); slot++) {
                    Gpu dxgiGpu = inventory.get(dxgiNvidiaIndices.get(slot));
                    if (targetName.equals(normalizeGpuName(dxgiGpu.name()))) {
                        matchedForSlot[slot] = enrichFromDxgi(nvGpu, dxgiGpu);
                        break;
                    }
                }
            } else {
                unmatchedNvidia.add(nvGpu);
            }
        }

        var result = new ArrayList<Gpu>(inventory.size() + unmatchedNvidia.size());
        int nvSlot = 0;
        for (int i = 0; i < inventory.size(); i++) {
            Gpu gpu = inventory.get(i);
            if (gpu.vendor() == Gpu.Vendor.NVIDIA) {
                Gpu replacement = matchedForSlot[nvSlot++];
                result.add(replacement != null ? replacement : gpu);
            } else {
                result.add(gpu);
            }
        }
        result.addAll(unmatchedNvidia);
        return List.copyOf(result);
    }

    private static Gpu enrichFromDxgi(Gpu nvidiaGpu, Gpu dxgiGpu) {
        if (nvidiaGpu.totalMemoryBytes() != null || dxgiGpu.totalMemoryBytes() == null) {
            return nvidiaGpu;
        }
        return new Gpu(
            nvidiaGpu.id(),
            nvidiaGpu.name(),
            dxgiGpu.totalMemoryBytes(),
            nvidiaGpu.freeMemoryBytes(),
            nvidiaGpu.vendor(),
            nvidiaGpu.computeCapability(),
            nvidiaGpu.driverVersion()
        );
    }

    private static String normalizeGpuName(String name) {
        return name == null ? "" : name.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    static Gpu.Vendor vendorForPciId(int vendorId) {
        return switch (vendorId) {
            case 0x10DE -> Gpu.Vendor.NVIDIA;
            case 0x1002, 0x1022 -> Gpu.Vendor.AMD;
            case 0x8086 -> Gpu.Vendor.INTEL;
            default -> Gpu.Vendor.OTHER;
        };
    }

    /** Lazy DXGI 1.1 FFM bindings so class loading stays safe on non-Windows hosts. */
    private static final class Dxgi {
        private static final int DXGI_ERROR_NOT_FOUND = 0x887A0002;
        private static final int DXGI_ADAPTER_FLAG_SOFTWARE = 0x00000002;
        private static final int DESCRIPTION_CHARS = 128;

        // IID_IDXGIFactory1 = {770aae78-f26f-4dba-a829-253c83d1b387}
        private static final byte[] IID_IDXGI_FACTORY1 = {
            (byte) 0x78, (byte) 0xAE, (byte) 0x0A, (byte) 0x77,
            (byte) 0x6F, (byte) 0xF2,
            (byte) 0xBA, (byte) 0x4D,
            (byte) 0xA8, (byte) 0x29, (byte) 0x25, (byte) 0x3C, (byte) 0x83, (byte) 0xD1, (byte) 0xB3, (byte) 0x87
        };

        private static final boolean SIXTY_FOUR_BIT = ADDRESS.byteSize() == 8;
        private static final MemoryLayout SIZE_T_LAYOUT = SIXTY_FOUR_BIT ? JAVA_LONG : JAVA_INT;

        private static final MemoryLayout ADAPTER_DESC1_LAYOUT = SIXTY_FOUR_BIT
            ? MemoryLayout.structLayout(
                MemoryLayout.sequenceLayout(DESCRIPTION_CHARS, JAVA_CHAR).withName("Description"),
                JAVA_INT.withName("VendorId"),
                JAVA_INT.withName("DeviceId"),
                JAVA_INT.withName("SubSysId"),
                JAVA_INT.withName("Revision"),
                SIZE_T_LAYOUT.withName("DedicatedVideoMemory"),
                SIZE_T_LAYOUT.withName("DedicatedSystemMemory"),
                SIZE_T_LAYOUT.withName("SharedSystemMemory"),
                JAVA_INT.withName("AdapterLuidLow"),
                JAVA_INT.withName("AdapterLuidHigh"),
                JAVA_INT.withName("Flags"),
                MemoryLayout.paddingLayout(4)
            )
            : MemoryLayout.structLayout(
                MemoryLayout.sequenceLayout(DESCRIPTION_CHARS, JAVA_CHAR).withName("Description"),
                JAVA_INT.withName("VendorId"),
                JAVA_INT.withName("DeviceId"),
                JAVA_INT.withName("SubSysId"),
                JAVA_INT.withName("Revision"),
                SIZE_T_LAYOUT.withName("DedicatedVideoMemory"),
                SIZE_T_LAYOUT.withName("DedicatedSystemMemory"),
                SIZE_T_LAYOUT.withName("SharedSystemMemory"),
                JAVA_INT.withName("AdapterLuidLow"),
                JAVA_INT.withName("AdapterLuidHigh"),
                JAVA_INT.withName("Flags")
            );

        private static final long OFFSET_VENDOR_ID =
            ADAPTER_DESC1_LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement("VendorId"));
        private static final long OFFSET_DEVICE_ID =
            ADAPTER_DESC1_LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement("DeviceId"));
        private static final long OFFSET_DEDICATED_VRAM =
            ADAPTER_DESC1_LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement("DedicatedVideoMemory"));
        private static final long OFFSET_LUID_LOW =
            ADAPTER_DESC1_LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement("AdapterLuidLow"));
        private static final long OFFSET_LUID_HIGH =
            ADAPTER_DESC1_LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement("AdapterLuidHigh"));
        private static final long OFFSET_FLAGS =
            ADAPTER_DESC1_LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement("Flags"));

        private static final int VTABLE_RELEASE = 2;
        private static final int VTABLE_ENUM_ADAPTERS1 = 12;
        private static final int VTABLE_GET_DESC1 = 10;

        private static final Linker LINKER = Linker.nativeLinker();
        private static final SymbolLookup DXGI = SymbolLookup.libraryLookup("dxgi.dll", Arena.global());
        private static final MethodHandle CREATE_DXGI_FACTORY1 = LINKER.downcallHandle(
            DXGI.find("CreateDXGIFactory1").orElseThrow(),
            FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS)
        );
        private static final MethodHandle COM_RELEASE = LINKER.downcallHandle(
            FunctionDescriptor.of(JAVA_INT, ADDRESS)
        );
        private static final MethodHandle ENUM_ADAPTERS1 = LINKER.downcallHandle(
            FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, ADDRESS)
        );
        private static final MethodHandle GET_DESC1 = LINKER.downcallHandle(
            FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS)
        );

        static List<Gpu> enumerateHardwareAdapters() throws IOException {
            var adapters = new LinkedHashMap<String, Gpu>();
            try (var arena = Arena.ofConfined()) {
                MemorySegment iid = arena.allocate(IID_IDXGI_FACTORY1.length, 4);
                iid.copyFrom(MemorySegment.ofArray(IID_IDXGI_FACTORY1));
                MemorySegment factoryOut = arena.allocate(ADDRESS);
                int hr = (int) CREATE_DXGI_FACTORY1.invokeExact(iid, factoryOut);
                if (hr < 0) {
                    throw new IOException("CreateDXGIFactory1 failed (HRESULT 0x" + Integer.toHexString(hr) + ")");
                }
                MemorySegment factory = factoryOut.get(ADDRESS, 0);
                if (factory.equals(MemorySegment.NULL)) {
                    return List.of();
                }
                try {
                    MemorySegment adapterOut = arena.allocate(ADDRESS);
                    MemorySegment desc = arena.allocate(ADAPTER_DESC1_LAYOUT);
                    MemorySegment enumFn = vtableMethod(factory, VTABLE_ENUM_ADAPTERS1);
                    for (int index = 0; index < 64; index++) {
                        int enumHr = (int) ENUM_ADAPTERS1.invokeExact(enumFn, factory, index, adapterOut);
                        if (enumHr == DXGI_ERROR_NOT_FOUND) break;
                        if (enumHr < 0) {
                            throw new IOException("IDXGIFactory1.EnumAdapters1 failed at index " + index
                                + " (HRESULT 0x" + Integer.toHexString(enumHr) + ")");
                        }
                        MemorySegment adapter = adapterOut.get(ADDRESS, 0);
                        if (adapter.equals(MemorySegment.NULL)) continue;
                        try {
                            MemorySegment descFn = vtableMethod(adapter, VTABLE_GET_DESC1);
                            if ((int) GET_DESC1.invokeExact(descFn, adapter, desc) < 0) continue;
                            int flags = desc.get(JAVA_INT, OFFSET_FLAGS);
                            if ((flags & DXGI_ADAPTER_FLAG_SOFTWARE) != 0) continue;

                            String name = readNullTerminatedUtf16(desc, DESCRIPTION_CHARS).strip();
                            if (name.isEmpty()) continue;

                            int vendorId = desc.get(JAVA_INT, OFFSET_VENDOR_ID);
                            int deviceId = desc.get(JAVA_INT, OFFSET_DEVICE_ID);
                            long luidLow = Integer.toUnsignedLong(desc.get(JAVA_INT, OFFSET_LUID_LOW));
                            long luidHigh = Integer.toUnsignedLong(desc.get(JAVA_INT, OFFSET_LUID_HIGH));
                            long vram = SIXTY_FOUR_BIT
                                ? desc.get(JAVA_LONG, OFFSET_DEDICATED_VRAM)
                                : Integer.toUnsignedLong(desc.get(JAVA_INT, OFFSET_DEDICATED_VRAM));

                            String id = String.format(Locale.ROOT, "DXGI\\VEN_%04X&DEV_%04X&LUID_%08X_%08X",
                                vendorId & 0xFFFF, deviceId & 0xFFFF, luidHigh, luidLow);
                            adapters.putIfAbsent(id, new Gpu(
                                id,
                                name,
                                vram > 0 ? vram : null,
                                null,
                                vendorForPciId(vendorId),
                                null,
                                null
                            ));
                        } finally {
                            release(adapter);
                        }
                    }
                } finally {
                    release(factory);
                }
            } catch (IOException | RuntimeException | Error failure) {
                throw failure;
            } catch (Throwable failure) {
                throw new IOException("Could not enumerate Windows DXGI graphics adapters.", failure);
            }
            return List.copyOf(adapters.values());
        }

        private static MemorySegment vtableMethod(MemorySegment comObject, int slot) {
            MemorySegment vtable = comObject.reinterpret(ADDRESS.byteSize()).get(ADDRESS, 0)
                .reinterpret((long) (slot + 1) * ADDRESS.byteSize());
            return vtable.getAtIndex(ADDRESS, slot);
        }

        private static void release(MemorySegment comObject) {
            if (comObject == null || comObject.equals(MemorySegment.NULL)) return;
            try {
                int ignored = (int) COM_RELEASE.invokeExact(vtableMethod(comObject, VTABLE_RELEASE), comObject);
            } catch (Throwable ignored) {
                // Best-effort COM release.
            }
        }

        private static String readNullTerminatedUtf16(MemorySegment segment, int maxChars) {
            int len = 0;
            while (len < maxChars && segment.getAtIndex(JAVA_CHAR, len) != 0) {
                len++;
            }
            if (len == 0) return "";
            char[] chars = new char[len];
            MemorySegment.copy(segment, JAVA_CHAR, 0, chars, 0, len);
            return new String(chars);
        }
    }
}
