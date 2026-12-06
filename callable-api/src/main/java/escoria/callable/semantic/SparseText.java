package escoria.callable.semantic;

import java.util.List;

public record SparseText(List<String> terms) {
    public SparseText {
        terms = List.copyOf(terms);
    }
}
