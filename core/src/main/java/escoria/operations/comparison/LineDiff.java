package escoria.operations.comparison;

import com.github.difflib.DiffUtils;
import com.github.difflib.algorithm.DiffAlgorithmI;
import com.github.difflib.algorithm.myers.MeyersDiffWithLinearSpace;
import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** Minimal insertions and deletions between the lines of two texts. */
@Describe(title = "Line Diff", category = "Documents & Media", value = "Shows which lines were added, removed, or kept unchanged between two versions of text.")
public class LineDiff extends Operation<LineDiff.Input, LineDiff.Result> {

    public enum Kind { EQUAL, INSERT, DELETE }

    /** Line numbers are one-based; absent lines use -1. */
    public record Edit(Kind kind, int originalLine, int revisedLine, String text) {}

    /** A null text is treated as empty. */
    @Describe("Two text versions to compare line by line.")
    public record Input(
        @Describe("Original text before changes.") String original,
        @Describe("Revised text after changes.") String revised
    ) {}

    public record Result(int unchanged, int inserted, int deleted, List<Edit> edits) {}

    public LineDiff(Core core) {
        super(core);
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        Objects.requireNonNull(input, "input must not be null");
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
