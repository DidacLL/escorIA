package escoria.proof.callable.builtins;

import escoria.proof.callable.api.Operation;
import escoria.proof.callable.api.RuntimeBindings;
import java.io.IOException;

public final class ThrowingOperation extends Operation<String, String> {
    public static final IOException CHECKED = new IOException("checked-failure");
    public static final IllegalStateException RUNTIME = new IllegalStateException("runtime-failure");
    public static final AssertionError ERROR = new AssertionError("error-failure");

    public ThrowingOperation(RuntimeBindings bindings) {
        super(bindings);
    }

    @Override
    protected String execute(String input) throws Exception {
        return switch (input) {
            case "checked" -> throw CHECKED;
            case "runtime" -> throw RUNTIME;
            case "error" -> throw ERROR;
            default -> "ok:" + input;
        };
    }
}
