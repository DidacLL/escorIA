package escoria.dashboard;

import escoria.protocol.RunDTO;
import javafx.scene.control.TextArea;

public class RunDetails extends TextArea {

    public RunDetails() {
        setEditable(false);
    }

    public void show(RunDTO run) {
        if (run == null) {
            clear();
            return;
        }

        var text = """
            Run: %s
            Called by: %s
            Operation: %s
            Started: %s
            Finished: %s

            Input:
            %s

            Intermediate outputs:
            %s

            Output:
            %s

            Exception:
            %s

            Checkpoint:
            %s
            """.formatted(
                run.id(),
                run.callerId() == null ? "Unspecified" : run.callerId(),
                run.operationClass(),
                run.startedAt(),
                run.finishedAt(),
                run.input(),
                run.intermediateOutputs(),
                run.output(),
                run.exception(),
                run.checkpoint()
            );

        if (!text.equals(getText())) {
            double scrollTop = getScrollTop();
            double scrollLeft = getScrollLeft();
            int anchor = getAnchor();
            int caret = getCaretPosition();

            setText(text);
            selectRange(Math.min(anchor, text.length()), Math.min(caret, text.length()));
            setScrollTop(scrollTop);
            setScrollLeft(scrollLeft);
        }
    }

    // TODO: Replace this provisional single TextArea with a structured Run
    // inspection interface, with distinct metadata, input, intermediate outputs,
    // output, exception and checkpoint presentation. Coordinate computational
    // value controls with structured input/output presentation.
}
