package escoria.callable.files;

import java.util.List;

public record TextEdits(List<LineEdit> edits) {
    public TextEdits {
        edits = List.copyOf(edits);
    }
}
