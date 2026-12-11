package escoria.callable.learning;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

public record NbLabel(String label, long documentCount, Map<String, Long> termCounts) {
    public NbLabel {
        Objects.requireNonNull(label, "label");
        var sorted = new TreeMap<String, Long>();
        termCounts.forEach((term, count) -> sorted.put(term, Objects.requireNonNull(count, "term count")));
        termCounts = Collections.unmodifiableMap(sorted);
    }
}
