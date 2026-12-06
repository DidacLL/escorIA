package escoria.callable.files;

import java.util.List;

public record DiscoverFilesResult(
        List<FileInfo> entries,
        List<FileProblem> problems,
        boolean limitReached) {
    public DiscoverFilesResult {
        entries = List.copyOf(entries);
        problems = List.copyOf(problems);
    }
}
