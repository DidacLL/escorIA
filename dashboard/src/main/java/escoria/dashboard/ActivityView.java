package escoria.dashboard;

import javafx.scene.layout.BorderPane;

/**
 * Activity destination: ordinary log console extended with recorded Run information.
 *
 * <p>Reads Core log files directly from {@code ApplicationPaths.LOGS} and recorded Runs through
 * {@code CoreClient.getRuns()} / {@code getActiveRuns()} — no separate live-inspection layer.
 */
// TODO: Display Core log tail alongside active/recorded Runs (inputs, outputs, timestamps, exceptions).
public class ActivityView extends BorderPane {}
