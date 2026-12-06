package escoria.callable.computer;

import java.util.List;

public record ApplicationCatalog(List<ApplicationEntry> entries, List<String> incompleteSources) {
    public ApplicationCatalog {
        entries = List.copyOf(entries);
        incompleteSources = List.copyOf(incompleteSources);
    }
}
