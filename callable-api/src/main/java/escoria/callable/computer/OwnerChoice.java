package escoria.callable.computer;

import java.util.Objects;
import java.util.OptionalInt;

public record OwnerChoice(OptionalInt selectedIndex) {
    public OwnerChoice {
        Objects.requireNonNull(selectedIndex, "selectedIndex");
    }
}
