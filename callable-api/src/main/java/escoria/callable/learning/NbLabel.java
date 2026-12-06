package escoria.callable.learning;

import java.util.Map;
import java.util.Objects;

public record NbLabel(String label, long documentCount, Map<String, Long> termCounts) {
    public NbLabel {
        Objects.requireNonNull(label, "label");
        termCounts = Map.copyOf(termCounts);
    }
}
