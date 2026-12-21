package escoria.dashboard;

import java.awt.Desktop;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import escoria.protocol.ApplicationPaths;

import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * Configuration destination: editable frontend settings / keybindings and Routine editing.
 */
public class ConfigurationView extends BorderPane {

    private final KeyBindings keyBindings;
    private final RoutineEditor routineEditor;
    private final Label status = new Label();
    private final Map<String, TextField> shortcutFields = new LinkedHashMap<>();

    public ConfigurationView() {
        this.keyBindings = new KeyBindings();
        this.routineEditor = new RoutineEditor(keyBindings);

        var tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.getTabs().addAll(
            new Tab("Routines", routineEditor),
            new Tab("Settings", buildSettingsPane())
        );

        setCenter(tabs);
        setBottom(status);
    }

    private ScrollPane buildSettingsPane() {
        var configuration = new Button("Open configuration folder");
        configuration.setMinWidth(Region.USE_PREF_SIZE);
        configuration.setOnAction(event -> open(ApplicationPaths.CONFIGURATION));

        var information = new Button("Open retained information folder");
        information.setMinWidth(Region.USE_PREF_SIZE);
        information.setOnAction(event -> open(ApplicationPaths.INFORMATION));

        var folders = new FlowPane(8, 6, configuration, information);

        var labelColumn = new ColumnConstraints();
        labelColumn.setMinWidth(Region.USE_PREF_SIZE);
        var valueColumn = new ColumnConstraints();
        valueColumn.setHgrow(Priority.ALWAYS);
        valueColumn.setMinWidth(0);

        var grid = new GridPane();
        grid.getColumnConstraints().addAll(labelColumn, valueColumn);
        grid.setHgap(10);
        grid.setVgap(8);

        int row = 0;
        for (var entry : KeyBindings.defaults().entrySet()) {
            var field = new TextField(keyBindings.getRaw(entry.getKey()));
            field.setPromptText(entry.getValue());
            shortcutFields.put(entry.getKey(), field);
            grid.addRow(row++, new Label(KeyBindings.label(entry.getKey())), field);
        }

        var save = new Button("Save shortcuts");
        save.setMinWidth(Region.USE_PREF_SIZE);
        save.setOnAction(event -> saveShortcuts());

        var reset = new Button("Reset defaults");
        reset.setMinWidth(Region.USE_PREF_SIZE);
        reset.setOnAction(event -> resetShortcuts());

        var actions = new FlowPane(8, 6, save, reset);
        var hint = new Label("Stored in " + keyBindings.file() + " (shared by frontends; Core is independent).");
        hint.setWrapText(true);

        var content = new VBox(12,
            new Label("Local folders"),
            folders,
            new Label("Keybindings (e.g. Ctrl+Insert, Ctrl+Space, Alt+K)"),
            grid,
            actions,
            hint
        );
        content.setPadding(new Insets(12));

        var scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        return scroll;
    }

    private void saveShortcuts() {
        var updated = new LinkedHashMap<String, String>();
        for (var entry : shortcutFields.entrySet()) {
            updated.put(entry.getKey(), entry.getValue().getText());
        }
        try {
            keyBindings.saveAll(updated);
            status.setText("Shortcuts saved.");
        } catch (IOException | IllegalArgumentException failure) {
            status.setText(failure.getMessage());
        }
    }

    private void resetShortcuts() {
        try {
            keyBindings.resetToDefaults();
            for (var entry : shortcutFields.entrySet()) {
                entry.getValue().setText(keyBindings.getRaw(entry.getKey()));
            }
            status.setText("Shortcuts reset to defaults.");
        } catch (IOException failure) {
            status.setText(failure.getMessage());
        }
    }

    public void ensureLoaded() {
        routineEditor.ensureLoaded();
    }

    public boolean mayClose(Runnable closeAfterResolution) {
        return routineEditor.mayClose(closeAfterResolution);
    }

    private void open(Path directory) {
        try {
            Files.createDirectories(directory);
            Desktop.getDesktop().open(directory.toFile());
            status.setText("");
        } catch (IOException | IllegalArgumentException | UnsupportedOperationException failure) {
            status.setText(failure.toString());
        }
    }
}
