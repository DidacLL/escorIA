package escoria.operations.comparison;

import com.github.difflib.DiffUtils;
import com.github.difflib.algorithm.DiffAlgorithmI;
import com.github.difflib.algorithm.myers.MeyersDiffWithLinearSpace;
import escoria.core.Core;
import escoria.core.Operation;
import escoria.families.TextDiff;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Minimal insertions and deletions between the lines of two texts. */
public class LineDiff extends Operation<TextDiff.Input, TextDiff.Result> implements TextDiff {

    public LineDiff(Core core) {
        super(core);
    }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        return compare(input.original(), input.revised());
    }

    /** Compares the lines of two texts. A null text is treated as empty. */
    public static Result compare(String originalText, String revisedText) {
        // Keep memory proportional to the input size even when most lines change.
        return compare(originalText, revisedText, new MeyersDiffWithLinearSpace<>());
    }

    static Result compare(String originalText, String revisedText, DiffAlgorithmI<String> algorithm) {
        List<String> original = originalText == null ? List.of() : originalText.lines().toList();
        List<String> revised = revisedText == null ? List.of() : revisedText.lines().toList();
        var deltas = DiffUtils.diff(original, revised, algorithm).getDeltas();
        var edits = new ArrayList<Edit>();
        int oldIndex = 0;
        int newIndex = 0;
        int unchanged = 0;
        int inserted = 0;
        int deleted = 0;

        // The library reports changes only. Fill in the unchanged lines between them.
        for (var delta : deltas) {
            while (oldIndex < delta.getSource().getPosition()) {
                edits.add(new Edit(Kind.EQUAL, oldIndex + 1, newIndex + 1, original.get(oldIndex)));
                oldIndex++;
                newIndex++;
                unchanged++;
            }
            for (String line : delta.getSource().getLines()) {
                edits.add(new Edit(Kind.DELETE, ++oldIndex, -1, line));
                deleted++;
            }
            for (String line : delta.getTarget().getLines()) {
                edits.add(new Edit(Kind.INSERT, -1, ++newIndex, line));
                inserted++;
            }
        }
        while (oldIndex < original.size()) {
            edits.add(new Edit(Kind.EQUAL, oldIndex + 1, newIndex + 1, original.get(oldIndex)));
            oldIndex++;
            newIndex++;
            unchanged++;
        }
        return new Result(unchanged, inserted, deleted, List.copyOf(edits));
    }
}
