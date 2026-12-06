package escoria.callable.computer;

import java.util.Objects;

public record DispatchReceipt(String target) {
    public DispatchReceipt {
        Objects.requireNonNull(target, "target");
    }
}
