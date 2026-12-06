package escoria.callable.text;

import java.util.Objects;

public record LineFormatRequest(String text, LineForm form) {
    public LineFormatRequest {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(form, "form");
    }
}
