package escoria.families;

import escoria.core.Family;

/** Reduces source material to a summary. */
public interface TextSummarize extends Family<TextSummarize.Input, TextSummarize.Result> {

    record Input(String text, int maxSentences) {}

    record Result(String summary) {}
}
