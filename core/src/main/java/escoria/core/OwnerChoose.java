package escoria.core;

import escoria.callable.Routine;
import escoria.callable.RuntimeBindings;
import escoria.callable.computer.OwnerChoice;
import escoria.callable.computer.OwnerChoiceRequest;
import escoria.callable.computer.OwnerQuestion;

import java.util.OptionalInt;

final class OwnerChoose extends Routine<OwnerChoiceRequest, OwnerChoice> {
    OwnerChoose(RuntimeBindings bindings) {
        super(bindings);
    }

    @Override
    protected OwnerChoice execute(OwnerChoiceRequest input) throws Exception {
        var alternatives = input.alternatives();
        if (input.prompt().isBlank() || alternatives.isEmpty()) {
            throw new IllegalArgumentException("A choice requires a prompt and at least one alternative");
        }

        var prompt = new StringBuilder(input.prompt());
        for (int i = 0; i < alternatives.size(); i++) {
            prompt.append('\n').append(i + 1).append(". ").append(alternatives.get(i));
        }
        prompt.append("\nAnswer 1–").append(alternatives.size()).append(", or 0 for no selection.");
        var answer = operations().require("owner.ask", OwnerQuestion.class, String.class)
                .call(new OwnerQuestion(prompt.toString())).trim();

        if (answer.matches("[0-9]+")) {
            try {
                int position = Integer.parseInt(answer);
                if (position >= 1 && position <= alternatives.size()) {
                    return new OwnerChoice(OptionalInt.of(position - 1));
                }
            } catch (NumberFormatException ignored) {
                // A number outside the integer range cannot designate an alternative.
            }
        }
        return new OwnerChoice(OptionalInt.empty());
    }
}
