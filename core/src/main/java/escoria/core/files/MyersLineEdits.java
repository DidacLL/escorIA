package escoria.core.files;

import com.github.difflib.DiffUtils;
import com.github.difflib.algorithm.myers.MeyersDiff;
import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.files.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class MyersLineEdits extends Operation<TextVersions, TextEdits> implements IdentifyLineEdits {
    public MyersLineEdits(RuntimeBindings bindings) { super(bindings); }

    @Override
    protected TextEdits execute(TextVersions input) {
        validate(input.before());
        validate(input.after());
        var deltas = DiffUtils.diff(input.before(), input.after(), new MeyersDiff<>()).getDeltas();
        var ordered = deltas.stream().map(delta -> {
            var before = delta.getSource();
            var after = delta.getTarget();
            return new LineEdit(new LineRange(before.getPosition(), before.getPosition() + before.size()),
                    new LineRange(after.getPosition(), after.getPosition() + after.size()));
        }).sorted(Comparator.comparingInt((LineEdit edit) -> edit.before().startInclusive())
                .thenComparingInt(edit -> edit.after().startInclusive())).toList();
        var edits = new ArrayList<LineEdit>();
        for (var edit : ordered) {
            if (!edits.isEmpty()) {
                var previous = edits.getLast();
                if (previous.before().endExclusive() == edit.before().startInclusive()
                        && previous.after().endExclusive() == edit.after().startInclusive()) {
                    edits.removeLast();
                    edit = new LineEdit(new LineRange(previous.before().startInclusive(), edit.before().endExclusive()),
                            new LineRange(previous.after().startInclusive(), edit.after().endExclusive()));
                }
            }
            edits.add(edit);
        }
        return new TextEdits(edits);
    }

    private static void validate(List<String> lines) {
        if (lines.stream().anyMatch(line -> line.indexOf('\r') >= 0 || line.indexOf('\n') >= 0)) {
            throw new IllegalArgumentException("Text versions must contain lines without terminators");
        }
    }
}
