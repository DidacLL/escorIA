package escoria.dashboard;

import escoria.protocol.SystemResources;

/** CUDA device and driver version constraints for local runtime recommendations. */
record CudaCompatibility(String minimumComputeCapability, String maximumComputeCapability, String minimumDriverVersion) {
    boolean matches(SystemResources.Gpu gpu) {
        if (gpu.vendor() != SystemResources.Gpu.Vendor.NVIDIA) return false;
        if (minimumComputeCapability != null && !minimumComputeCapability.isBlank()
            && !versionAtLeast(gpu.computeCapability(), minimumComputeCapability)) return false;
        if (maximumComputeCapability != null && !maximumComputeCapability.isBlank()
            && !versionAtLeast(maximumComputeCapability, gpu.computeCapability())) return false;
        if (minimumDriverVersion != null && !minimumDriverVersion.isBlank()
            && !versionAtLeast(gpu.driverVersion(), minimumDriverVersion)) return false;
        return true;
    }

    static boolean versionAtLeast(String actual, String minimum) {
        if (actual == null || actual.isBlank() || minimum == null || minimum.isBlank()) return false;
        try {
            String[] a = actual.strip().split("\\.");
            String[] b = minimum.strip().split("\\.");
            for (int i = 0; i < Math.max(a.length, b.length); i++) {
                int left = i < a.length ? Integer.parseInt(a[i]) : 0;
                int right = i < b.length ? Integer.parseInt(b[i]) : 0;
                if (left != right) return left > right;
            }
            return true;
        } catch (NumberFormatException invalid) {
            return false;
        }
    }
}
