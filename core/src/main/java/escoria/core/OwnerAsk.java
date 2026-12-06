package escoria.core;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.computer.OwnerQuestion;

final class OwnerAsk extends Operation<OwnerQuestion, String> {
    @FunctionalInterface
    interface RequestOwner {
        String ask(String prompt, Class<String> answerType) throws InterruptedException;
    }

    private final RequestOwner requestOwner;

    OwnerAsk(RuntimeBindings bindings, RequestOwner requestOwner) {
        super(bindings);
        this.requestOwner = requestOwner;
    }

    @Override
    protected String execute(OwnerQuestion input) throws InterruptedException {
        if (input.prompt().isBlank()) throw new IllegalArgumentException("The question must have a prompt");
        return requestOwner.ask(input.prompt(), String.class);
    }
}
