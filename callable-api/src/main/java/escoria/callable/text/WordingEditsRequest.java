package escoria.callable.text;

import java.util.List;
import java.util.Objects;

public record WordingEditsRequest(String text, List<WordingEdit> edits) {
    public WordingEditsRequest {
        Objects.requireNonNull(text, "text");
        edits = List.copyOf(edits);
    }
}
