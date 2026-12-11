package escoria.core.files;

import com.github.difflib.DiffUtils;
import com.github.difflib.algorithm.myers.MeyersDiff;
import com.github.difflib.patch.DeltaType;
import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.files.IdentifyLineEdits;
import escoria.callable.files.LineEdit;
import escoria.callable.files.LineRange;
import escoria.callable.files.TextEdits;
import escoria.callable.files.TextVersions;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class MyersLineEdits extends Operation<TextVersions, TextEdits> implements IdentifyLineEdits {
    public MyersLineEdits(RuntimeBindings bindings) {
        super(bindings);
    }

    @Override
    protected TextEdits execute(TextVersions input) {
        requireLines(input.before());
        requireLines(input.after());
        var deltas = DiffUtils.diff(input.before(), input.after(), new MeyersDiff<>()).getDeltas();
        var ordered = deltas.stream()
                .filter(delta -> delta.getType() != DeltaType.EQUAL)
                .map(delta -> new LineEdit(
                        new LineRange(delta.getSource().getPosition(), delta.getSource().getPosition() + delta.getSource().size()),
                        new LineRange(delta.getTarget().getPosition(), delta.getTarget().getPosition() + delta.getTarget().size())))
                .sorted(Comparator.comparingInt((LineEdit edit) -> edit.before().startInclusive())
                        .thenComparingInt(edit -> edit.after().startInclusive()))
                .toList();

        var edits = new ArrayList<LineEdit>();
        for (LineEdit next : ordered) {
            if (!edits.isEmpty()) {
                LineEdit previous = edits.getLast();
                if (previous.before().endExclusive() == next.before().startInclusive()
                        && previous.after().endExclusive() == next.after().startInclusive()) {
                    edits.set(edits.size() - 1, new LineEdit(
                            new LineRange(previous.before().startInclusive(), next.before().endExclusive()),
                            new LineRange(previous.after().startInclusive(), next.after().endExclusive())));
                    continue;
                }
            }
            edits.add(next);
        }
        return new TextEdits(edits);
    }

    private static void requireLines(List<String> lines) {
        for (String line : lines) {
            if (line.indexOf('\n') >= 0 || line.indexOf('\r') >= 0) {
                throw new IllegalArgumentException("Version lines must not contain CR or LF");
            }
        }
    }
}
