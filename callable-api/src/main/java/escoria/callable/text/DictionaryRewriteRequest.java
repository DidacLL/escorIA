package escoria.callable.text;

import java.util.Map;
import java.util.Objects;

public record DictionaryRewriteRequest(String text, Map<String, String> replacements) {
    public DictionaryRewriteRequest {
        Objects.requireNonNull(text, "text");
        replacements = Map.copyOf(replacements);
    }
}
