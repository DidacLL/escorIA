package escoria.proof.callable.builtins;

import escoria.proof.callable.api.Operation;
import escoria.proof.callable.api.RuntimeBindings;

public final class OwnerInputOperation extends Operation<OwnerPrompt, String> {
    private final OwnerPromptBridge bridge;

    public OwnerInputOperation(RuntimeBindings bindings, OwnerPromptBridge bridge) {
        super(bindings);
        this.bridge = bridge;
    }

    @Override
    protected String execute(OwnerPrompt input) throws Exception {
        String answer = bridge.requestOwner(input.prompt(), String.class);
        reportEffect("received owner reply");
        return answer;
    }
}
