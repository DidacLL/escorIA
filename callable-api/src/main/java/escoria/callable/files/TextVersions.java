package escoria.callable.files;

import java.util.List;

public record TextVersions(List<String> before, List<String> after) {
    public TextVersions {
        before = List.copyOf(before);
        after = List.copyOf(after);
    }
}
