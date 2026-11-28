package escoria.proof.callable.builtins;

import escoria.proof.callable.api.Operation;
import escoria.proof.callable.api.RuntimeBindings;

/**
 * Standalone built-in Operation: implements no family interface.
 */
public final class WordStatsOperation extends Operation<WordStatsRequest, WordStatsResult> {
    public WordStatsOperation(RuntimeBindings bindings) {
        super(bindings);
    }

    @Override
    protected WordStatsResult execute(WordStatsRequest input) {
        String trimmed = input.text() == null ? "" : input.text().trim();
        if (trimmed.isEmpty()) {
            reportEffect("counted 0 words");
            return new WordStatsResult(0, 0, "");
        }
        String[] words = trimmed.split("\\s+");
        String longest = "";
        for (String w : words) {
            if (w.length() > longest.length()) {
                longest = w;
            }
        }
        reportEffect("analyzed " + words.length + " words");
        return new WordStatsResult(words.length, trimmed.length(), longest);
    }
}
