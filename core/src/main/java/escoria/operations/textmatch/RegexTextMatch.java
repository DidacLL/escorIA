package escoria.operations.textmatch;

import java.util.ArrayList;
import java.util.function.Consumer;
import java.util.logging.Logger;
import java.util.regex.Pattern;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextMatch;

/**
 * Regular-expression implementation of {@link TextMatch} using {@link Pattern}.
 */
public class RegexTextMatch extends Operation<TextMatch.Input, TextMatch.Result> implements TextMatch {

    private static final Logger logger = Logger.getLogger(RegexTextMatch.class.getName());

    public RegexTextMatch(Core core) {
        super(core);
    }

    @Override
    public TextMatch.Result execute(TextMatch.Input input, Consumer<TextMatch.Result> output) {
        String text = input == null || input.text() == null ? "" : input.text();
        String expression = input == null || input.pattern() == null ? "" : input.pattern();
        if (expression.isEmpty()) {
            return new TextMatch.Result(false, new String[0]);
        }

        int flags = input.ignoreCase() ? Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE : 0;
        var matcher = Pattern.compile(expression, flags).matcher(text);

        var found = new ArrayList<String>();
        while (matcher.find()) {
            found.add(matcher.group());
            output.accept(new TextMatch.Result(true, found.toArray(String[]::new)));
        }

        logger.info("RegexTextMatch found " + found.size() + " match(es)");
        return new TextMatch.Result(!found.isEmpty(), found.toArray(String[]::new));
    }
}
