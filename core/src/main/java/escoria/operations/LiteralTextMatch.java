package escoria.operations;

import java.util.ArrayList;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.logging.Logger;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextMatch;

/**
 * Deterministic literal substring implementation of {@link TextMatch}.
 * Publishes partial results as matches are found.
 */
public class LiteralTextMatch extends Operation<TextMatch.Input, TextMatch.Result> implements TextMatch {

    private static final Logger logger = Logger.getLogger(LiteralTextMatch.class.getName());

    public LiteralTextMatch(Core core) {
        super(core);
    }

    @Override
    public TextMatch.Result execute(TextMatch.Input input, Consumer<TextMatch.Result> output) {
        String text = input == null || input.text() == null ? "" : input.text();
        String pattern = input == null || input.pattern() == null ? "" : input.pattern();
        if (pattern.isEmpty()) {
            return new TextMatch.Result(false, new String[0]);
        }

        String haystack = input.ignoreCase() ? text.toLowerCase(Locale.ROOT) : text;
        String needle = input.ignoreCase() ? pattern.toLowerCase(Locale.ROOT) : pattern;

        var found = new ArrayList<String>();
        int index = 0;
        while ((index = haystack.indexOf(needle, index)) >= 0) {
            String slice = text.substring(index, index + pattern.length());
            found.add(slice);
            output.accept(new TextMatch.Result(true, found.toArray(String[]::new)));
            index += needle.length();
        }

        logger.info("LiteralTextMatch found " + found.size() + " match(es)");
        return new TextMatch.Result(!found.isEmpty(), found.toArray(String[]::new));
    }
}
