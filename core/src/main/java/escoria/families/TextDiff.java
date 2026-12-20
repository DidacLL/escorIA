package escoria.families;

import escoria.core.Family;

import java.util.List;

/** Finds a minimum set of line insertions and deletions between two texts. */
public interface TextDiff extends Family<TextDiff.Input, TextDiff.Result> {

    enum Kind { EQUAL, INSERT, DELETE }

    /** Line numbers are one-based. A line absent on one side has number -1. */
    record Edit(Kind kind, int originalLine, int revisedLine, String text) {}

    /** A null text is treated as empty. */
    record Input(String original, String revised) {}

    record Result(int unchanged, int inserted, int deleted, List<Edit> edits) {}
}
