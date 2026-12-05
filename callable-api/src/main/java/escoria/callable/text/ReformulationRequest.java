package escoria.callable.text;

import java.util.Objects;

public record ReformulationRequest(String text, String purpose, String languageTag, int maxChars) {
    public ReformulationRequest {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(purpose, "purpose");
        Objects.requireNonNull(languageTag, "languageTag");
    }
}
