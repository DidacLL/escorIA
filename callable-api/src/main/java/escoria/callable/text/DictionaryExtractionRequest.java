package escoria.callable.text;

import java.util.List;
import java.util.Objects;

public record DictionaryExtractionRequest(List<TextPart> sources, String key, int maxMatches) {
    public DictionaryExtractionRequest {
        sources = List.copyOf(sources);
        Objects.requireNonNull(key, "key");
    }
}
