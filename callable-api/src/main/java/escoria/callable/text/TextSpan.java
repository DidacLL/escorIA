package escoria.callable.text;

import java.util.Objects;

public record TextSpan(String sourceId, int start, int end, String text) {
    public TextSpan {
        Objects.requireNonNull(sourceId, "sourceId");
        Objects.requireNonNull(text, "text");
    }
}
