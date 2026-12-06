package escoria.callable.text;

import java.util.List;

public record EvidenceResult(List<TextSpan> spans) {
    public EvidenceResult {
        spans = List.copyOf(spans);
    }
}
