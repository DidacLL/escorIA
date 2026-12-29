package escoria.operations.classification;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.protocol.InputHint;
import escoria.core.Operation;
import escoria.toolkit.ComputationalStateStore;

import java.io.IOException;
import java.io.Serializable;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Standalone rule-based text classifier backed by owner-editable keyword/regex rules stored in
 * {@link ComputationalStateStore}.
 *
 * <p>Kept standalone rather than inside {@code PreparedClassify} because human-authored rulesets
 * have a distinct lifecycle from models fitted on labeled examples ({@link NaiveBayesFit},
 * {@link VectorCentroidFit}) and are not interchangeable on the same fitted model artifact.
 */
@Describe(title = "Rule Classify", category = "Organize & Compare", value = "Categorizes text by matching it against your own saved keyword or pattern rules.")
public class RuleClassify extends Operation<RuleClassify.Input, RuleClassify.Result> {

    @Describe("Input text and name of the stored keyword/regex ruleset.")
    public record Input(
        @Describe("Input text to classify.") String text,
        @Describe(value = "Name of the stored ruleset artifact.", inputHint = InputHint.SHORT_TEXT) String rulesetName
    ) {}
    public record Result(String label, double score, boolean abstained) {}
    public record Rule(String label, String pattern, boolean regex) implements Serializable {}
    public record Ruleset(List<Rule> rules) implements Serializable {}

    public static final String KIND = "classify-rules";
    public static final String FORMAT = "classify-rules-v1";
    public static final ComputationalStateStore.Metadata METADATA =
            new ComputationalStateStore.Metadata(FORMAT, null, null);

    public RuleClassify(Core core) {
        super(core);
    }

    /** Persists a named ruleset for subsequent {@code RuleClassify} runs. */
    public static void saveRules(String rulesetName, List<Rule> rules) {
        saveRules(new ComputationalStateStore(), rulesetName, rules);
    }

    /** Persists a ruleset under an explicit application root. */
    public static void saveRules(Path root, String rulesetName, List<Rule> rules) {
        saveRules(ComputationalStateStore.forApplicationRoot(root), rulesetName, rules);
    }

    private static void saveRules(ComputationalStateStore store, String rulesetName, List<Rule> rules) {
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
            store.save(KIND, rulesetName, METADATA, new Ruleset(List.copyOf(rules)));
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot save classification rules " + rulesetName, failure);
        }
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        Objects.requireNonNull(input, "input");
        Ruleset ruleset;
        try {
            ruleset = ComputationalStateStore.forApplicationRoot(core.getRoot()).load(KIND, input.rulesetName(), METADATA, Ruleset.class);
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot load classification rules " + input.rulesetName(), failure);
        }
        if (ruleset.rules() == null) {
            throw new IllegalArgumentException("Invalid classification ruleset " + input.rulesetName());
        }
        if (input.text() == null || input.text().isBlank()) {
            return new Result("", 0.0, true);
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

        // Abstain on zero matches or conflicting rules that fire for multiple distinct labels.
        if (matchedLabels.size() == 1) {
            return new Result(matchedLabels.iterator().next(), 1.0, false);
        }
        return new Result("", 0.0, true);
    }
}
