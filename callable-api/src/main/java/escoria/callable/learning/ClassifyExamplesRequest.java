package escoria.callable.learning;

import java.util.List;
import java.util.Objects;

public record ClassifyExamplesRequest(String text, List<LabeledText> examples) {
    public ClassifyExamplesRequest {
        Objects.requireNonNull(text, "text");
        examples = List.copyOf(examples);
    }
}
