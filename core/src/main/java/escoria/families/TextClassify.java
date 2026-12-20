package escoria.families;

import escoria.core.Family;

import java.util.List;

/** Classifies text against examples supplied by the caller. */
public interface TextClassify extends Family<TextClassify.Input, TextClassify.Result> {

    record Example(String text, String label) {}

    record Input(String text, List<Example> examples) {}

    /** The score describes the selected method's decision and is not a calibrated probability. */
    record Result(String label, double score, boolean abstained) {}
}
