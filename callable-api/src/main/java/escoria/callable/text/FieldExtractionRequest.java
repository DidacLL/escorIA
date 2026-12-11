package escoria.callable.text;

import java.util.List;
import java.util.Objects;

public record FieldExtractionRequest(List<TextPart> sources, String field, int maxMatches) {
    public FieldExtractionRequest {
        sources = List.copyOf(sources);
        Objects.requireNonNull(field, "field");
    }
}
