package escoria.families;

import escoria.core.Family;

/** Reduces source text to a summary within the requested sentence budget. */
public interface TextSummarize extends Family<TextSummarize.Input, TextSummarize.Result> {

    /** A nonpositive sentence budget uses the default of three sentences. */
    record Input(String text, int maxSentences) {}

    record Result(String summary) {}
}
