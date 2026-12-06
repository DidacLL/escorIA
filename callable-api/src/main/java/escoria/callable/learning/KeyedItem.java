package escoria.callable.learning;

import java.util.Objects;

public record KeyedItem(String id, String key) {
    public KeyedItem {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(key, "key");
    }
}
