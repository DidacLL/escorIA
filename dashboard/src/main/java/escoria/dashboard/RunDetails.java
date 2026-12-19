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

        setText("""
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
            ));
    }

    // TODO: Improve computational value presentation
    // when structured input/output controls are designed.
}
