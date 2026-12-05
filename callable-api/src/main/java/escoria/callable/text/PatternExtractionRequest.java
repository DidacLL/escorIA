package escoria.callable.text;

import java.util.List;
import java.util.Objects;

public record PatternExtractionRequest(
        List<TextPart> sources,
        String regex,
        int captureGroup,
        int maxMatches) {
    public PatternExtractionRequest {
        sources = List.copyOf(sources);
        Objects.requireNonNull(regex, "regex");
    }
}
