package escoria.callable.files;

import java.util.List;

public record DocumentTextResult(List<DocumentPart> parts) {
    public DocumentTextResult {
        parts = List.copyOf(parts);
    }
}
