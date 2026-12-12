package escoria.core.text;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.text.*;

import java.io.IOException;
import java.util.List;

import static escoria.core.text.TextOperations.*;

public final class GenerativeText {
    private GenerativeText() {}

    public static final class Abstractive extends Operation<SummaryRequest, SummaryResult> implements SummarizeText {
        private final LocalCompletion completion;
        public Abstractive(RuntimeBindings bindings, LocalCompletion completion) { super(bindings); this.completion = completion; }

        @Override protected SummaryResult execute(SummaryRequest input) throws Exception {
            validateSources(input.sources(), input.maxChars());
            validateText(input.focus());
            locale(input.languageTag());
            if (input.sources().stream().allMatch(part -> part.text().isBlank())) return new SummaryResult("", List.of());
            String prompt = "Summarize the supplied material in " + input.languageTag() + ". Preserve relevant facts, "
                    + "avoid adding unsupported facts, and give only the summary, at most " + input.maxChars()
                    + " characters.\nFocus (if supplied): " + input.focus() + "\nSources: " + sources(input.sources());
            return new SummaryResult(bounded(completion.complete(prompt, null), input.maxChars()), List.of());
        }
    }

    public static final class Generate extends Operation<ReformulationRequest, ReformulationResult> implements ReformulateText {
        private final LocalCompletion completion;
        public Generate(RuntimeBindings bindings, LocalCompletion completion) { super(bindings); this.completion = completion; }

        @Override protected ReformulationResult execute(ReformulationRequest input) throws Exception {
            validate(input);
            if (input.text().isBlank()) return new ReformulationResult("");
            String prompt = "Rewrite the supplied text in " + input.languageTag() + " for the specified purpose. "
                    + "Preserve the relevant facts, numbers, names, negation and uncertainty. Return only the rewritten text "
                    + "(at most " + input.maxChars() + " characters).\nPurpose: " + input.purpose()
                    + "\nText: " + input.text();
            return new ReformulationResult(bounded(completion.complete(prompt, null), input.maxChars()));
        }
    }

    private static java.util.Locale validate(ReformulationRequest input) {
        validateText(input.text());
        nonblank(input.purpose());
        if (input.maxChars() <= 0) throw new IllegalArgumentException("Expected a positive character bound");
        return locale(input.languageTag());
    }

    private static String sources(List<TextPart> sources) {
        var labels = JSON.createArrayNode();
        for (int i = 0; i < sources.size(); i++) {
            labels.addObject().put("source", Integer.toString(i + 1)).put("text", sources.get(i).text());
        }
        return labels.toString();
    }

    private static String bounded(String output, int maximum) throws IOException {
        validateText(output);
        if (output.length() > maximum) throw new IOException("Completion exceeds " + maximum + " UTF-16 code units");
        return output;
    }
}
