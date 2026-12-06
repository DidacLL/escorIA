package escoria.callable.text;

import java.util.List;
import java.util.Objects;

public record EvidenceRequest(List<TextPart> sources, String criterion, int maxMatches) {
    public EvidenceRequest {
        sources = List.copyOf(sources);
        Objects.requireNonNull(criterion, "criterion");
    }
}
