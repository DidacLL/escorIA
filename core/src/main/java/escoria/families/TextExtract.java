package escoria.families;

import escoria.core.Family;

/** Finds an answer in supplied material and identifies its original source span. */
public interface TextExtract extends Family<TextExtract.Input, TextExtract.Result> {

    record Input(String context, String question) {}

    /** Offsets index the original Java string with an exclusive end. The score is method-specific. */
    record Result(String answer, int start, int end, double score, boolean found) {}
}
