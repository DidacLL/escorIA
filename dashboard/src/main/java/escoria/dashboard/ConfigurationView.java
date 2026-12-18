package escoria.dashboard;

import escoria.protocol.CoreClient;
import javafx.scene.layout.BorderPane;

public class ConfigurationView extends BorderPane {

    private final RoutineEditor routineEditor;

    public ConfigurationView(CoreClient client) {
        routineEditor = new RoutineEditor(client);
        setCenter(routineEditor);
        // Settings and retained-information views remain to be developed.
    }
}
