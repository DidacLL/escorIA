package escoria.callable.text;

import java.util.Map;
import java.util.Objects;

public record TemplateRequest(String template, Map<String, String> values) {
    public TemplateRequest {
        Objects.requireNonNull(template, "template");
        values = Map.copyOf(values);
    }
}
