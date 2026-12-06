package escoria.callable.learning;

import java.util.Objects;

public record ClassifyNbRequest(String text, NbModel model) {
    public ClassifyNbRequest {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(model, "model");
    }
}
