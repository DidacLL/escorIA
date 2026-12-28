package escoria.dashboard;

import java.awt.Desktop;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.LinkedHashMap;
import java.util.Map;

import escoria.protocol.ApplicationPaths;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * Configuration destination: discovers, parses, and edits local configuration and retained
 * information files directly in the UI, plus frontend keybindings.
 */
public class ConfigurationView extends BorderPane {

    private record Entry(String group, String label, Path path, boolean shortcuts, boolean hardware) {
        static Entry activationEntry() {
            return new Entry("Assistance", "Triggers", null, false, false);
        }

        static Entry hardwareEntry() {
            return new Entry("System", "System & Hardware", null, false, true);
        }

        static Entry shortcutsEntry() {
            return new Entry("Shortcuts", "Keybindings", KeyBindings.DEFAULT_FILE, true, false);
        }
    }

    private final KeyBindings keyBindings;
    private final TriggerConfigurationView triggerConfiguration;
    private final ListView<Entry> fileList = new ListView<>();
    private final BorderPane editorHost = new BorderPane();
    private final Label status = new Label();
    private final Map<String, TextField> shortcutFields = new LinkedHashMap<>();
    private Runnable hardwareRefreshAction;

    public ConfigurationView() {
        this(new KeyBindings(), new DashboardOrganization());
    }

    ConfigurationView(KeyBindings keyBindings) {
        this(keyBindings, new DashboardOrganization());
    }

    ConfigurationView(KeyBindings keyBindings, DashboardOrganization organization) {
        this.keyBindings = keyBindings == null ? new KeyBindings() : keyBindings;
        this.triggerConfiguration = new TriggerConfigurationView(organization);

        var refreshBtn = new Button("Refresh");
        refreshBtn.setMinWidth(Region.USE_PREF_SIZE);
        refreshBtn.setOnAction(e -> refreshFiles(null));

        var newFileBtn = new Button("+ New file");
        newFileBtn.setMinWidth(Region.USE_PREF_SIZE);
        newFileBtn.setOnAction(e -> createNewConfigFile());

        var openConfigBtn = new Button("Config folder");
        openConfigBtn.setMinWidth(Region.USE_PREF_SIZE);
        openConfigBtn.setOnAction(e -> open(ApplicationPaths.CONFIGURATION));

        var openInfoBtn = new Button("Info folder");
        openInfoBtn.setMinWidth(Region.USE_PREF_SIZE);
        openInfoBtn.setOnAction(e -> open(ApplicationPaths.INFORMATION));

        var topBar = new FlowPane(8, 6, refreshBtn, newFileBtn, openConfigBtn, openInfoBtn);
        topBar.setPadding(new Insets(8));

        fileList.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(Entry item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                    setTooltip(null);
                    return;
                }
                var titleLbl = new Label(item.label());
                titleLbl.setStyle("-fx-font-weight: 600; -fx-font-size: 12.5px;");
                var groupLbl = new Label(item.group());
                groupLbl.getStyleClass().add("dashboard-muted");
                groupLbl.setStyle("-fx-font-size: 11px;");
                var cell = new VBox(1, titleLbl, groupLbl);
                cell.setPadding(new Insets(2, 0, 2, 0));
                setText(null);
                setGraphic(cell);
                setTooltip(item.path() == null ? null : new Tooltip(item.path().toString()));
            }
        });
        fileList.getSelectionModel().selectedItemProperty().addListener((obs, prev, selected) -> {
            if (selected != null) {
                showEntry(selected);
            }
        });

        var sidebar = new VBox(6, fileList);
        sidebar.setPadding(new Insets(0, 4, 0, 8));
        VBox.setVgrow(fileList, Priority.ALWAYS);

        var split = new SplitPane(sidebar, editorHost);
        split.setDividerPositions(0.26);

        status.setPadding(new Insets(4, 10, 6, 10));
        status.setWrapText(true);

        setTop(topBar);
        setCenter(split);
        setBottom(status);

        refreshFiles(null);
    }

    private void refreshFiles(Path selectPath) {
        Entry current = fileList.getSelectionModel().getSelectedItem();
        boolean hardwareSelected = selectPath == null && current != null && current.hardware();
        boolean activationSelected = selectPath == null && current != null
            && !current.hardware() && !current.shortcuts() && current.path() == null;
        var previous = selectPath != null ? selectPath
            : (current == null ? null : current.path());
        var entries = new java.util.ArrayList<Entry>();
        entries.add(Entry.activationEntry());
        entries.add(Entry.hardwareEntry());
        entries.add(Entry.shortcutsEntry());

        for (Path p : ConfigFileStore.discover(ApplicationPaths.CONFIGURATION)) {
            if (p.equals(keyBindings.file()) || p.equals(DashboardOrganization.DEFAULT_FILE)) continue;
            entries.add(new Entry("Configuration",
                ApplicationPaths.CONFIGURATION.relativize(p).toString(), p, false, false));
        }
        for (Path p : ConfigFileStore.discover(ApplicationPaths.INFORMATION)) {
            entries.add(new Entry("Retained info",
                ApplicationPaths.INFORMATION.relativize(p).toString(), p, false, false));
        }

        fileList.getItems().setAll(entries);
        Entry toSelect = hardwareSelected ? Entry.hardwareEntry()
            : activationSelected ? Entry.activationEntry()
            : entries.getFirst();
        if (previous != null) {
            for (Entry e : entries) {
                if (previous.equals(e.path())) {
                    toSelect = e;
                    break;
                }
            }
        }
        fileList.getSelectionModel().select(toSelect);
    }

    void selectTriggers() {
        for (Entry entry : fileList.getItems()) {
            if (!entry.shortcuts() && !entry.hardware() && entry.path() == null) {
                fileList.getSelectionModel().select(entry);
                return;
            }
        }
    }

    /** Opens an existing configuration file by relative name under {@link ApplicationPaths#CONFIGURATION}. */
    void openConfigFile(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            refreshFiles(null);
            return;
        }
        Path candidate = ApplicationPaths.CONFIGURATION.resolve(fileName.strip()).normalize();
        if (!candidate.startsWith(ApplicationPaths.CONFIGURATION.normalize())) {
            refreshFiles(null);
            return;
        }
        if (Files.isRegularFile(candidate)) {
            refreshFiles(candidate);
            status.setText("Opened " + fileName);
        } else {
            refreshFiles(null);
            status.setText("Configuration file not found yet: " + fileName);
        }
    }

    void refreshSelected() {
        if (editorHost.getCenter() == triggerConfiguration) {
            triggerConfiguration.refresh();
        } else {
            Entry selected = fileList.getSelectionModel().getSelectedItem();
            if (selected != null && selected.hardware() && hardwareRefreshAction != null) {
                hardwareRefreshAction.run();
            }
        }
    }

    private void createNewConfigFile() {
        var dialog = new TextInputDialog("custom.properties");
        dialog.setTitle("New configuration file");
        dialog.setHeaderText("Create a file under " + ApplicationPaths.CONFIGURATION);
        dialog.setContentText("File name (e.g. escoria.properties, dashboard.properties, or notes.txt):");
        if (getScene() != null) dialog.initOwner(getScene().getWindow());
        dialog.showAndWait().ifPresent(rawName -> {
            String name = rawName.strip();
            if (name.isEmpty()) return;
            Path target = ApplicationPaths.CONFIGURATION.resolve(name).normalize();
            if (!target.startsWith(ApplicationPaths.CONFIGURATION.normalize())) {
                status.setText("File name must stay inside the configuration folder.");
                return;
            }
            try {
                if (!Files.exists(target)) {
                    String initial = ConfigFileStore.kindOf(target) == ConfigFileStore.Kind.JSON ? "{}\n" : "";
                    ConfigFileStore.writeText(target, initial);
                }
                refreshFiles(target);
                status.setText("Created " + name);
            } catch (IOException failure) {
                status.setText("Could not create file: " + failure.getMessage());
            }
        });
    }

    private void showEntry(Entry entry) {
        if (entry.hardware()) {
            editorHost.setCenter(buildHardwarePane());
            return;
        }
        if (entry.shortcuts()) {
            editorHost.setCenter(buildShortcutsPane());
            return;
        }
        if (entry.path() == null) {
            editorHost.setCenter(triggerConfiguration);
            status.setText("");
            triggerConfiguration.refresh();
            return;
        }
        Path file = entry.path();
        switch (ConfigFileStore.kindOf(file)) {
            case PROPERTIES -> editorHost.setCenter(buildPropertiesEditor(file));
            case JSON -> editorHost.setCenter(buildTextEditor(file, true));
            case TEXT -> editorHost.setCenter(buildTextEditor(file, false));
            case BINARY -> editorHost.setCenter(buildBinaryInfo(file));
        }
    }

    private ScrollPane buildHardwarePane() {
        var heading = new Label("System & Hardware");
        heading.getStyleClass().add("dashboard-heading");
        var hint = new Label(
            "Observed host capabilities reported by Core. Adaptive family selectors read these "
                + "observations without gating or disabling any Operation."
        );
        hint.getStyleClass().add("dashboard-muted");
        hint.setWrapText(true);

        var grid = new GridPane();
        grid.setHgap(14);
        grid.setVgap(8);
        var cpuVal = new Label("Querying Core…");
        var ramVal = new Label("—");
        var gpuVal = new Label("—");
        var diskVal = new Label("—");
        var rootVal = new Label(ApplicationPaths.ROOT.toString());
        rootVal.setWrapText(true);
        var configVal = new Label(ApplicationPaths.CONFIGURATION.toString());
        configVal.setWrapText(true);
        var infoVal = new Label(ApplicationPaths.INFORMATION.toString());
        infoVal.setWrapText(true);

        grid.addRow(0, boldLabel("Processors"), cpuVal);
        grid.addRow(1, boldLabel("Memory"), ramVal);
        grid.addRow(2, boldLabel("GPUs"), gpuVal);
        grid.addRow(3, boldLabel("Disk usable"), diskVal);
        grid.addRow(4, boldLabel("Application root"), rootVal);
        grid.addRow(5, boldLabel("Configuration"), configVal);
        grid.addRow(6, boldLabel("Retained info"), infoVal);

        var refreshBtn = new Button("Refresh hardware");
        refreshBtn.setMinWidth(Region.USE_PREF_SIZE);

        Runnable load = () -> {
            refreshBtn.setDisable(true);
            var task = CoreRequest.create(escoria.protocol.CoreClient::getSystemResources);
            task.setOnSucceeded(e -> {
                refreshBtn.setDisable(false);
                var res = task.getValue();
                if (res == null) {
                    cpuVal.setText("Unavailable");
                    ramVal.setText("—");
                    gpuVal.setText("—");
                    diskVal.setText("—");
                    return;
                }
                if (res.installed() != null) {
                    String loadPct = res.available() != null && res.available().cpuLoad() != null
                        ? String.format(" (%.0f%% load)", res.available().cpuLoad() * 100.0)
                        : "";
                    cpuVal.setText(res.installed().logicalProcessors() + " logical processors" + loadPct);
                } else {
                    cpuVal.setText("Unavailable");
                }
                if (res.installed() != null && res.installed().memoryBytes() != null) {
                    long totalGb = res.installed().memoryBytes() / (1024L * 1024L * 1024L);
                    String freePart = res.available() != null && res.available().freeMemoryBytes() != null
                        ? (res.available().freeMemoryBytes() / (1024L * 1024L * 1024L)) + " GiB free / "
                        : "";
                    ramVal.setText(freePart + totalGb + " GiB total");
                } else {
                    ramVal.setText("Unavailable");
                }
                if (res.gpus() == null || res.gpus().isEmpty()) {
                    gpuVal.setText("None detected (CPU mode)");
                } else {
                    gpuVal.setText(String.join(", ", res.gpus().stream().map(g -> {
                        if (g.totalMemoryBytes() != null && g.freeMemoryBytes() != null) {
                            long freeMb = g.freeMemoryBytes() / (1024L * 1024L);
                            long totalMb = g.totalMemoryBytes() / (1024L * 1024L);
                            return g.name() + " (" + freeMb + "/" + totalMb + " MiB free)";
                        }
                        return g.name();
                    }).toList()));
                }
                if (res.available() != null && res.available().disk() != null
                    && res.available().disk().usableBytes() != null) {
                    long gb = res.available().disk().usableBytes() / (1024L * 1024L * 1024L);
                    diskVal.setText(gb + " GiB usable on " + res.available().disk().path());
                } else {
                    diskVal.setText("Unavailable");
                }
            });
            task.setOnFailed(e -> {
                refreshBtn.setDisable(false);
                cpuVal.setText("Core is not reachable");
                ramVal.setText("—");
                gpuVal.setText("—");
                diskVal.setText("—");
            });
            CoreRequest.execute(task);
        };
        hardwareRefreshAction = load;
        refreshBtn.setOnAction(e -> load.run());
        load.run();

        var card = new VBox(12, heading, hint, grid, refreshBtn);
        card.getStyleClass().add("dashboard-card");
        var wrap = new VBox(card);
        wrap.setPadding(new Insets(10));
        var scroll = new ScrollPane(wrap);
        scroll.setFitToWidth(true);
        return scroll;
    }

    private static Label boldLabel(String text) {
        var l = new Label(text);
        l.setStyle("-fx-font-weight: bold;");
        l.setMinWidth(Region.USE_PREF_SIZE);
        return l;
    }

    private ScrollPane buildShortcutsPane() {
        shortcutFields.clear();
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

        var hint = new Label("Stored in " + keyBindings.file() + " (Dashboard settings; Core is independent).");
        hint.setWrapText(true);
        hint.getStyleClass().add("dashboard-muted");

        var content = new VBox(12,
            new Label("Keybindings (e.g. Ctrl+Insert, Ctrl+Space, Alt+K)"),
            grid,
            new FlowPane(8, 6, save, reset),
            hint
        );
        content.setPadding(new Insets(12));
        var scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        return scroll;
    }

    private BorderPane buildPropertiesEditor(Path file) {
        var rowsBox = new VBox(6);
        var rowFields = new java.util.ArrayList<TextField[]>();
        var rawArea = new TextArea();
        rawArea.getStyleClass().add("dashboard-mono");
        var commentNote = new Label();
        commentNote.setWrapText(true);
        commentNote.getStyleClass().add("dashboard-note");
        commentNote.managedProperty().bind(commentNote.textProperty().isNotEmpty());
        commentNote.visibleProperty().bind(commentNote.textProperty().isNotEmpty());

        Runnable reload = () -> {
            rowsBox.getChildren().clear();
            rowFields.clear();
            try {
                rawArea.setText(ConfigFileStore.readText(file));
                commentNote.setText(ConfigFileStore.readLeadingComments(file));
                var entries = ConfigFileStore.readProperties(file);
                for (var e : entries.entrySet()) {
                    addPropertyRow(rowsBox, rowFields, e.getKey(), e.getValue());
                }
                status.setText("Loaded " + file.getFileName());
            } catch (IOException failure) {
                status.setText("Failed to read " + file.getFileName() + ": " + failure.getMessage());
            }
        };
        reload.run();

        var addBtn = new Button("+ Add entry");
        addBtn.setOnAction(e -> addPropertyRow(rowsBox, rowFields, "", ""));

        var tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);

        var formScroll = new ScrollPane(new VBox(8, commentNote, rowsBox, addBtn));
        formScroll.setFitToWidth(true);
        formScroll.setPadding(new Insets(8));

        var formTab = new Tab("Entries", formScroll);
        var rawTab = new Tab("Raw text", rawArea);
        tabs.getTabs().addAll(formTab, rawTab);

        var saveBtn = new Button("Save");
        saveBtn.setOnAction(e -> {
            try {
                if (tabs.getSelectionModel().getSelectedItem() == rawTab) {
                    ConfigFileStore.writeText(file, rawArea.getText());
                } else {
                    var updated = new LinkedHashMap<String, String>();
                    for (var pair : rowFields) {
                        String k = pair[0].getText().strip();
                        if (!k.isEmpty()) updated.put(k, pair[1].getText());
                    }
                    ConfigFileStore.writeProperties(file, updated, "Updated from escorIA Dashboard");
                }
                reload.run();
                if (file.equals(keyBindings.file())) keyBindings.load();
                status.setText("Saved " + file.getFileName());
            } catch (IOException failure) {
                status.setText("Failed to save " + file.getFileName() + ": " + failure.getMessage());
            }
        });

        var reloadBtn = new Button("Reload");
        reloadBtn.setOnAction(e -> reload.run());

        var openBtn = new Button("Open externally");
        openBtn.setOnAction(e -> open(file));

        var header = new Label(file.toString());
        header.getStyleClass().add("dashboard-muted");
        var bar = new HBox(8, saveBtn, reloadBtn, openBtn, header);
        bar.setAlignment(Pos.CENTER_LEFT);
        var desc = new Label(ConfigFileStore.describe(file, ConfigFileStore.Kind.PROPERTIES));
        desc.setWrapText(true);
        var topBox = new VBox(4, bar, desc);
        topBox.setPadding(new Insets(8));

        var pane = new BorderPane(tabs);
        pane.setTop(topBox);
        return pane;
    }

    private static void addPropertyRow(VBox rowsBox, java.util.List<TextField[]> rowFields, String key, String value) {
        var keyField = new TextField(key);
        keyField.setPromptText("key");
        keyField.setPrefWidth(220);
        String knownLabel = KeyBindings.label(key);
        if (!knownLabel.equals(key)) {
            keyField.setTooltip(new Tooltip(knownLabel));
        }
        var valField = new TextField(value);
        valField.setPromptText("value");
        HBox.setHgrow(valField, Priority.ALWAYS);
        var pair = new TextField[]{keyField, valField};
        rowFields.add(pair);

        var removeBtn = new Button("Remove");
        var row = new HBox(6, keyField, valField, removeBtn);
        row.setAlignment(Pos.CENTER_LEFT);
        removeBtn.setOnAction(e -> {
            rowFields.remove(pair);
            rowsBox.getChildren().remove(row);
        });
        rowsBox.getChildren().add(row);
    }

    private BorderPane buildTextEditor(Path file, boolean isJson) {
        var area = new TextArea();
        area.getStyleClass().add("dashboard-mono");
        Runnable reload = () -> {
            try {
                area.setText(ConfigFileStore.readText(file));
                status.setText("Loaded " + file.getFileName());
            } catch (IOException failure) {
                status.setText("Failed to read " + file.getFileName() + ": " + failure.getMessage());
            }
        };
        reload.run();

        var saveBtn = new Button("Save");
        saveBtn.setOnAction(e -> {
            try {
                if (isJson) {
                    ConfigFileStore.writeJson(file, area.getText());
                    area.setText(ConfigFileStore.readText(file));
                } else {
                    ConfigFileStore.writeText(file, area.getText());
                }
                status.setText("Saved " + file.getFileName());
            } catch (Exception failure) {
                status.setText("Cannot save " + file.getFileName() + ": " + failure.getMessage());
            }
        });

        var reloadBtn = new Button("Reload");
        reloadBtn.setOnAction(e -> reload.run());

        var openBtn = new Button("Open externally");
        openBtn.setOnAction(e -> open(file));

        var bar = new HBox(8, saveBtn, reloadBtn);
        if (isJson) {
            var formatBtn = new Button("Format JSON");
            formatBtn.setOnAction(e -> {
                try {
                    area.setText(ConfigFileStore.formatJson(area.getText()));
                    status.setText("Formatted JSON.");
                } catch (Exception failure) {
                    status.setText("Invalid JSON: " + failure.getMessage());
                }
            });
            bar.getChildren().add(formatBtn);
        }
        var header = new Label(file.toString());
        header.getStyleClass().add("dashboard-muted");
        bar.getChildren().addAll(openBtn, header);
        bar.setAlignment(Pos.CENTER_LEFT);
        var desc = new Label(ConfigFileStore.describe(file, isJson ? ConfigFileStore.Kind.JSON : ConfigFileStore.Kind.TEXT));
        desc.setWrapText(true);
        var topBox = new VBox(4, bar, desc);
        topBox.setPadding(new Insets(8));

        var pane = new BorderPane(area);
        pane.setTop(topBox);
        return pane;
    }

    private VBox buildBinaryInfo(Path file) {
        String details;
        try {
            var attrs = Files.readAttributes(file, BasicFileAttributes.class);
            details = "File: " + file + "\nSize: " + attrs.size() + " bytes\nModified: " + attrs.lastModifiedTime();
        } catch (IOException failure) {
            details = "File: " + file + "\nCould not read metadata: " + failure.getMessage();
        }
        var openBtn = new Button("Open externally");
        openBtn.setOnAction(e -> open(file));
        var box = new VBox(10,
            new Label("Binary / non-text file (not editable inline)"),
            new Label(ConfigFileStore.describe(file, ConfigFileStore.Kind.BINARY)),
            new Label(details),
            openBtn
        );
        box.setPadding(new Insets(12));
        return box;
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

    private void open(Path target) {
        try {
            if (target.equals(ApplicationPaths.CONFIGURATION) || target.equals(ApplicationPaths.INFORMATION)) {
                Files.createDirectories(target);
            }
            Desktop.getDesktop().open(target.toFile());
            status.setText("");
        } catch (IOException | IllegalArgumentException | UnsupportedOperationException failure) {
            status.setText(failure.toString());
        }
    }
}
