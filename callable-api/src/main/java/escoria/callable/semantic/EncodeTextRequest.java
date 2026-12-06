package escoria.callable.semantic;

import java.util.Objects;

public record EncodeTextRequest(String text, E5Role role) {
    public EncodeTextRequest {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(role, "role");
    }
}
