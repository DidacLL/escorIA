package escoria.operations.textmatch;

import java.util.ArrayList;
import java.util.function.Consumer;
import java.util.logging.Logger;
import java.util.regex.Pattern;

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

        // Match against the original text so case conversion cannot shift the match offsets.
        int flags = Pattern.LITERAL;
        if (input.ignoreCase()) {
            flags |= Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
        }
        var matcher = Pattern.compile(pattern, flags).matcher(text);
        var found = new ArrayList<String>();
        while (matcher.find()) {
            found.add(matcher.group());
            output.accept(new TextMatch.Result(true, found.toArray(String[]::new)));
        }

        logger.info("LiteralTextMatch found " + found.size() + " match(es)");
        return new TextMatch.Result(!found.isEmpty(), found.toArray(String[]::new));
    }
}
