package escoria.callable.files;

import java.util.Objects;

public record DocumentPart(SourceRef source, String text) {
    public DocumentPart {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(text, "text");
    }
}
