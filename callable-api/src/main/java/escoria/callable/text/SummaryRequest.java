package escoria.callable.text;

import java.util.List;
import java.util.Objects;

public record SummaryRequest(List<TextPart> sources, String focus, String languageTag, int maxChars) {
    public SummaryRequest {
        sources = List.copyOf(sources);
        Objects.requireNonNull(focus, "focus");
        Objects.requireNonNull(languageTag, "languageTag");
    }
}
