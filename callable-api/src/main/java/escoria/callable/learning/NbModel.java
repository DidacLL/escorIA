package escoria.callable.learning;

import java.util.List;

public record NbModel(List<NbLabel> labels) {
    public NbModel {
        labels = List.copyOf(labels);
    }
}
