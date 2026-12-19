package escoria.dashboard;

import javafx.scene.layout.BorderPane;

/**
 * Activity destination: ordinary log console extended with recorded Run information.
 *
 * <p>Reads Core log files directly from {@code ApplicationPaths.LOGS}, observes session Runs via
 * {@code CoreClient.getSessionRunSummaries()}, loads history via {@code getRunSummaries()}, and
 * inspects full Run details on demand via {@code getRun(UUID)}.
 */
// TODO: Display Core log tail alongside active/recorded Runs (inputs, outputs, timestamps, exceptions).
public class ActivityView extends BorderPane {}
