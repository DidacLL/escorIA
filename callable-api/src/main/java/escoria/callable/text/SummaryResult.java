package escoria.callable.text;

import java.util.List;
import java.util.Objects;

public record SummaryResult(String text, List<TextSpan> excerpts) {
    public SummaryResult {
        Objects.requireNonNull(text, "text");
        excerpts = List.copyOf(excerpts);
    }
}
