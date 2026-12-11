package escoria.callable.text;

import java.util.List;
import java.util.Objects;

public record LiteralExtractionRequest(List<TextPart> sources, String expression, int maxMatches) {
    public LiteralExtractionRequest {
        sources = List.copyOf(sources);
        Objects.requireNonNull(expression, "expression");
    }
}
