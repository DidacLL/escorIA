package escoria.callable.text;

import java.util.Objects;

public record TextPart(String sourceId, String text) {
    public TextPart {
        Objects.requireNonNull(sourceId, "sourceId");
        Objects.requireNonNull(text, "text");
    }
}
