package escoria.families;

import escoria.core.Core;
import escoria.core.Family;
import escoria.core.Operation;
import escoria.operations.textmatch.LiteralTextMatch;
import escoria.operations.textmatch.RegexTextMatch;

/**
 * Finds matches for a supplied search value in the given text.
 */
public interface TextMatch extends Family<TextMatch.Input, TextMatch.Result> {

    /**
     * Text match parameters.
     *
     * @param text       source text to search
     * @param pattern    search value interpreted by the selected implementation
     * @param ignoreCase whether matching is case-insensitive
     */
    record Input(String text, String pattern, boolean ignoreCase) {}

    /**
     * Text match outcome.
     *
     * @param matched whether at least one match was found
     * @param matches matched substrings in encounter order
     */
    record Result(boolean matched, String[] matches) {}

    /** Selects the fastest available implementation (plain literal substring matching). */
    static Class<? extends Operation<Input, Result>> fastest() {
        return LiteralTextMatch.class;
    }

    /** Selects the implementation with regular-expression support. */
    static Operation<Input, Result> best(Core core) {
        return new RegexTextMatch(core);
    }
}
