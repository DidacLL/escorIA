package escoria.core.computer;

import com.sun.management.OperatingSystemMXBean;
import escoria.callable.computer.ProcessInfo;
import escoria.callable.computer.ProcessSnapshot;
import escoria.callable.computer.ScreenInfo;
import escoria.callable.computer.SystemObservation;
import escoria.callable.computer.SystemRequest;
import escoria.callable.computer.VolumeObservation;
import escoria.core.files.LocalFiles;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;

public final class ComputerObservations {
    private ComputerObservations() {}

    public static ProcessSnapshot processes() {
        Instant timestamp = Instant.now();
        try (var processes = ProcessHandle.allProcesses()) {
            return new ProcessSnapshot(timestamp, processes.map(process -> {
                var info = process.info();
                return new ProcessInfo(process.pid(), info.command(), info.startInstant(), info.totalCpuDuration());
            }).sorted(Comparator.comparingLong(ProcessInfo::pid)).toList());
        }
    }

    public static SystemObservation system(SystemRequest request) {
        Instant timestamp = Instant.now();
        request.volumes().forEach(LocalFiles::requireAbsolute);
        var os = ManagementFactory.getPlatformMXBean(OperatingSystemMXBean.class);
        var total = os == null ? OptionalLong.empty() : nonnegative(os.getTotalMemorySize());
        var free = os == null ? OptionalLong.empty() : nonnegative(os.getFreeMemorySize());
        var volumes = request.volumes().stream().map(ComputerObservations::volume).toList();
        List<ScreenInfo> screens = List.of();
        Optional<String> screenProblem = Optional.empty();
        if (request.includeScreens()) {
            try {
                screens = DesktopAccess.screens();
                if (screens.isEmpty()) screenProblem = Optional.of("No screen devices found");
            } catch (UnsupportedOperationException | SecurityException unavailable) {
                screenProblem = Optional.of(unavailable.toString());
            }
        }
        return new SystemObservation(timestamp, System.getProperty("os.name"), System.getProperty("os.version"),
                System.getProperty("os.arch"), Runtime.getRuntime().availableProcessors(),
                total, free, volumes, screens, screenProblem);
    }

    private static VolumeObservation volume(Path path) {
        var total = OptionalLong.empty();
        var usable = OptionalLong.empty();
        var problems = new ArrayList<String>(2);
        try {
            var store = Files.getFileStore(path);
            try {
                total = nonnegative(store.getTotalSpace());
                if (total.isEmpty()) problems.add("Total space unavailable");
            } catch (IOException | UnsupportedOperationException | SecurityException failure) {
                problems.add("Total space: " + failure);
            }
            try {
                usable = nonnegative(store.getUsableSpace());
                if (usable.isEmpty()) problems.add("Usable space unavailable");
            } catch (IOException | UnsupportedOperationException | SecurityException failure) {
                problems.add("Usable space: " + failure);
            }
        } catch (IOException | UnsupportedOperationException | SecurityException failure) {
            problems.add(failure.toString());
        }
        var problem = problems.isEmpty() ? Optional.<String>empty() : Optional.of(String.join("; ", problems));
        return new VolumeObservation(path, total, usable, problem);
    }

    private static OptionalLong nonnegative(long bytes) {
        return bytes < 0 ? OptionalLong.empty() : OptionalLong.of(bytes);
    }
}
