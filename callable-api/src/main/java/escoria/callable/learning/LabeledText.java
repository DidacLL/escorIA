package escoria.callable.learning;

import java.util.Objects;

public record LabeledText(String label, String text) {
    public LabeledText {
        Objects.requireNonNull(label, "label");
        Objects.requireNonNull(text, "text");
    }
}
