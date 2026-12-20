package escoria.operations;

import com.github.difflib.DiffUtils;
import com.github.difflib.algorithm.myers.MeyersDiffWithLinearSpace;
import escoria.core.Core;
import escoria.core.Operation;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Minimal insertions and deletions between the lines of two texts. */
public class LineDiff extends Operation<LineDiff.Input, LineDiff.Result> {

    public enum Kind { EQUAL, INSERT, DELETE }

    public record Edit(Kind kind, int originalLine, int revisedLine, String text) {}

    public record Input(String original, String revised) {}

    public record Result(int unchanged, int inserted, int deleted, List<Edit> edits) {}

    public LineDiff(Core core) {
        super(core);
    }

    @Override
    public Result execute(Input input, Consumer<Result> output) {
        List<String> original = input.original() == null ? List.of() : input.original().lines().toList();
        List<String> revised = input.revised() == null ? List.of() : input.revised().lines().toList();
        var deltas = DiffUtils.diff(original, revised, new MeyersDiffWithLinearSpace<>()).getDeltas();
        var edits = new ArrayList<Edit>();
        int oldIndex = 0;
        int newIndex = 0;
        int unchanged = 0;
        int inserted = 0;
        int deleted = 0;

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
