package escoria.callable.semantic;

import java.util.Objects;

public record TextCriterion(TextCriterionMode mode, String expression, boolean ignoreCase) {
    public TextCriterion {
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(expression, "expression");
    }
}
