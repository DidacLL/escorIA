package escoria.callable.computer;

import java.nio.file.Path;
import java.util.List;

public record SystemRequest(List<Path> volumes, boolean includeScreens) {
    public SystemRequest {
        volumes = List.copyOf(volumes);
    }
}
