package escoria.operations.classification;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.PreparedClassify;
import escoria.toolkit.ComputationalStateStore;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Classifies text against owner-editable keyword/regex rules stored in ComputationalStateStore. */
public class RuleClassify extends Operation<PreparedClassify.Input, PreparedClassify.Result>
        implements PreparedClassify {

    public record Rule(String label, String pattern, boolean regex) {}
    public record Ruleset(List<Rule> rules) {}

    public static final String KIND = "classify-rules";
    public static final String FORMAT = "classify-rules-v1";
    public static final ComputationalStateStore.Metadata METADATA =
            new ComputationalStateStore.Metadata(FORMAT, null, null);

    public RuleClassify(Core core) {
        super(core);
    }

    /** Persists a named ruleset for subsequent RuleClassify runs. */
    public static void saveRules(String modelName, List<Rule> rules) {
        if (rules == null) {
            throw new IllegalArgumentException("Rules are required.");
        }
        for (Rule rule : rules) {
            if (rule == null || rule.label() == null || rule.label().isBlank()
                    || rule.pattern() == null || rule.pattern().isEmpty()) {
                throw new IllegalArgumentException("Each rule requires a nonblank label and nonempty pattern.");
            }
            if (rule.regex()) {
                Pattern.compile(rule.pattern());
            }
        }
        try {
            new ComputationalStateStore().save(KIND, modelName, METADATA, new Ruleset(List.copyOf(rules)));
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot save classification rules " + modelName, failure);
        }
    }

    @Override
    public PreparedClassify.Result execute(PreparedClassify.Input input, Consumer<PreparedClassify.Result> output) {
        Objects.requireNonNull(input, "input");
        Ruleset ruleset;
        try {
            ruleset = new ComputationalStateStore().load(KIND, input.modelName(), METADATA, Ruleset.class);
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot load classification rules " + input.modelName(), failure);
        }
        if (ruleset.rules() == null) {
            throw new IllegalArgumentException("Invalid classification ruleset " + input.modelName());
        }
        if (input.text() == null || input.text().isBlank()) {
            return new PreparedClassify.Result("", 0.0, true);
        }

        String text = input.text();
        var matchedLabels = new LinkedHashSet<String>();
        for (Rule rule : ruleset.rules()) {
            if (rule == null || rule.label() == null || rule.label().isBlank()
                    || rule.pattern() == null || rule.pattern().isEmpty()) {
                continue;
            }
            boolean matched = rule.regex()
                    ? Pattern.compile(rule.pattern()).matcher(text).find()
                    : Pattern.compile(rule.pattern(),
                            Pattern.LITERAL | Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
                            .matcher(text).find();
            if (matched) {
                matchedLabels.add(rule.label());
            }
        }

        if (matchedLabels.size() == 1) {
            return new PreparedClassify.Result(matchedLabels.iterator().next(), 1.0, false);
        }
        return new PreparedClassify.Result("", 0.0, true);
    }
}
