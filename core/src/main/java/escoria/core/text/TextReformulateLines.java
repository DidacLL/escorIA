package escoria.core.text;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.text.LineForm;
import escoria.callable.text.LineFormatRequest;
import escoria.callable.text.ReformulationResult;

import java.util.List;

/** Deterministic line stripping and list/paragraph formatting. */
final class TextReformulateLines extends Operation<LineFormatRequest, ReformulationResult> {
    TextReformulateLines(RuntimeBindings bindings) {
        super(bindings);
    }

    @Override
    protected ReformulationResult execute(LineFormatRequest input) {
        TextValidation.requireInput(input, "request");
        TextValidation.requireWellFormedUnicode(input.text(), "text");
        LineForm form = TextValidation.requireInput(input.form(), "form");

        List<String> items = input.text().lines()
                .map(String::strip)
                .filter(line -> !line.isEmpty())
                .toList();
        if (items.isEmpty()) {
            return new ReformulationResult("");
        }

        String formatted = switch (form) {
            case BULLETS -> {
                var builder = new StringBuilder();
                for (int i = 0; i < items.size(); i++) {
                    if (i > 0) {
                        builder.append('\n');
                    }
                    builder.append("- ").append(items.get(i));
                }
                yield builder.toString();
            }
            case NUMBERED -> {
                var builder = new StringBuilder();
                for (int i = 0; i < items.size(); i++) {
                    if (i > 0) {
                        builder.append('\n');
                    }
                    builder.append(i + 1).append(". ").append(items.get(i));
                }
                yield builder.toString();
            }
            case PARAGRAPH -> String.join(" ", items);
        };
        return new ReformulationResult(formatted);
    }
}
