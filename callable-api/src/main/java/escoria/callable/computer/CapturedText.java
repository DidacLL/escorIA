package escoria.callable.computer;

import java.util.Objects;

public record CapturedText(String text, boolean complete, boolean decodingReplacement) {
    public CapturedText {
        Objects.requireNonNull(text, "text");
    }
}
