package escoria.families;

import escoria.core.Family;

/** Finds an answer span in the supplied context. */
public interface TextExtract extends Family<TextExtract.Input, TextExtract.Result> {

    record Input(String context, String question) {}

    record Result(String answer, int start, int end, double score, boolean found) {}
}
