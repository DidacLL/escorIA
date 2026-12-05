package escoria.callable.files;

import java.util.Objects;

public record LineEdit(LineRange before, LineRange after) {
    public LineEdit {
        Objects.requireNonNull(before, "before");
        Objects.requireNonNull(after, "after");
    }
}
