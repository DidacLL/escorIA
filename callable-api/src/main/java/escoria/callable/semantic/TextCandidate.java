package escoria.callable.semantic;

import java.util.List;
import java.util.Objects;

public record TextCandidate(String id, String text, List<String> aliases) {
    public TextCandidate {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(text, "text");
        aliases = List.copyOf(aliases);
    }
}
