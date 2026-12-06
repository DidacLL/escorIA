package escoria.callable.learning;

import java.util.List;

public record FitNbRequest(List<LabeledText> examples) {
    public FitNbRequest {
        examples = List.copyOf(examples);
    }
}
