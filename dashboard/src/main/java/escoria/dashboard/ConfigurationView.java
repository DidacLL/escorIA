package escoria.dashboard;

import java.awt.Desktop;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import escoria.protocol.ApplicationPaths;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.control.Slider;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.control.TitledPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;

/**
 * Configuration destination: discovers every configuration and retained information file from disk
 * and renders any {@code .properties} file generically into a structured settings menu using the
 * file's own comments and values — with zero hardcoded Core or Companion schemas.
 */
public class ConfigurationView extends BorderPane {

    private static final Pattern HEX_COLOR = Pattern.compile("^#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?$");

    private record Entry(String group, String label, Path path, boolean hardware) {
        static Entry activationEntry() {
            return new Entry("Assistance", "Triggers", null, false);
        }

        static Entry hardwareEntry() {
            return new Entry("System", "System & Hardware", null, true);
        }
    }

    private interface PropertyRowBinding {
        ConfigFileStore.PropertyEntry toEntry();
    }

    private final KeyBindings keyBindings;
    private final DashboardOrganization organization;
    private final TriggerConfigurationView triggerConfiguration;
    private final ListView<Entry> fileList = new ListView<>();
    private final BorderPane editorHost = new BorderPane();
    private final Label status = new Label();
    private Runnable hardwareRefreshAction;

    public ConfigurationView() {
        this(new KeyBindings(), new DashboardOrganization());
    }

    ConfigurationView(KeyBindings keyBindings) {
        this(keyBindings, new DashboardOrganization());
    }

    ConfigurationView(KeyBindings keyBindings, DashboardOrganization organization) {
        this.keyBindings = keyBindings == null ? new KeyBindings() : keyBindings;
        this.organization = organization == null ? new DashboardOrganization() : organization;
        this.keyBindings.ensureTemplate();
        this.triggerConfiguration = new TriggerConfigurationView(this.organization);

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
        split.setDividerPositions(0.24);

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
            && !current.hardware() && current.path() == null;
        var previous = selectPath != null ? selectPath
            : (current == null ? null : current.path());

        var entries = new ArrayList<Entry>();
        entries.add(Entry.activationEntry());
        entries.add(Entry.hardwareEntry());

        // Discover every configuration and retained information file purely from disk.
        for (Path p : ConfigFileStore.discover(ApplicationPaths.CONFIGURATION)) {
            String rel = ApplicationPaths.CONFIGURATION.relativize(p).toString();
            String label = ConfigFileStore.kindOf(p) == ConfigFileStore.Kind.PROPERTIES
                ? displayPropertiesTitle(p, rel)
                : rel;
            entries.add(new Entry("Configuration", label, p, false));
        }
        for (Path p : ConfigFileStore.discover(ApplicationPaths.INFORMATION)) {
            entries.add(new Entry("Retained info",
                ApplicationPaths.INFORMATION.relativize(p).toString(), p, false));
        }

        fileList.getItems().setAll(entries);
        Entry toSelect = hardwareSelected ? Entry.hardwareEntry()
            : activationSelected ? Entry.activationEntry()
            : entries.getFirst();
        if (previous != null) {
            Path prevNorm = previous.toAbsolutePath().normalize();
            for (Entry e : entries) {
                if (e.path() != null && prevNorm.equals(e.path().toAbsolutePath().normalize())) {
                    toSelect = e;
                    break;
                }
            }
        }
        fileList.getSelectionModel().select(toSelect);
    }

    private static String displayPropertiesTitle(Path file, String relativePath) {
        try {
            String leading = ConfigFileStore.readLeadingComments(file);
            if (!leading.isBlank()) {
                String firstLine = leading.lines().findFirst().orElse("").strip();
                if (!firstLine.isEmpty() && firstLine.length() <= 36) {
                    return firstLine;
                }
            }
        } catch (IOException ignored) {}
        String name = relativePath.endsWith(".properties")
            ? relativePath.substring(0, relativePath.length() - ".properties".length())
            : relativePath;
        return ConfigFileStore.humanizeToken(name);
    }

    void selectTriggers() {
        for (Entry entry : fileList.getItems()) {
            if (!entry.hardware() && entry.path() == null) {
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
            } else {
                refreshFiles(selected == null ? null : selected.path());
            }
        }
    }

    private void createNewConfigFile() {
        var dialog = new TextInputDialog("custom.properties");
        dialog.setTitle("New configuration file");
        dialog.setHeaderText("Create a file under " + ApplicationPaths.CONFIGURATION);
        dialog.setContentText("File name (e.g. routine.properties, notes.txt, or settings.json):");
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
        if (entry.path() == null) {
            editorHost.setCenter(triggerConfiguration);
            status.setText("");
            triggerConfiguration.refresh();
            return;
        }
        Path file = entry.path();
        switch (ConfigFileStore.kindOf(file)) {
            case PROPERTIES -> editorHost.setCenter(buildPropertiesEditor(file, entry.label()));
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

    private BorderPane buildPropertiesEditor(Path file, String headingText) {
        var sectionsBox = new VBox(12);
        var customRowsBox = new VBox(6);
        var bindings = new ArrayList<PropertyRowBinding>();
        var rawArea = new TextArea();
        rawArea.getStyleClass().add("dashboard-mono");

        var filterField = new TextField();
        filterField.setPromptText("Search settings…");
        filterField.setMaxWidth(280);

        Runnable reload = () -> {
            sectionsBox.getChildren().clear();
            customRowsBox.getChildren().clear();
            bindings.clear();
            try {
                boolean exists = Files.isRegularFile(file);
                rawArea.setText(exists ? ConfigFileStore.readText(file) : "");
                var entries = ConfigFileStore.readPropertyEntries(file);
                String query = filterField.getText() == null ? "" : filterField.getText().strip().toLowerCase(Locale.ROOT);

                var primaryBySection = new LinkedHashMap<String, List<ConfigFileStore.PropertyEntry>>();
                var advancedBySection = new LinkedHashMap<String, List<ConfigFileStore.PropertyEntry>>();

                for (var entry : entries) {
                    if (!query.isEmpty() && !matchesSearch(entry, query)) {
                        continue;
                    }
                    if (entry.advanced() && !entry.active() && query.isEmpty()) {
                        advancedBySection.computeIfAbsent(entry.section(), ignored -> new ArrayList<>()).add(entry);
                    } else {
                        primaryBySection.computeIfAbsent(entry.section(), ignored -> new ArrayList<>()).add(entry);
                    }
                }

                for (var sectionEntry : primaryBySection.entrySet()) {
                    sectionsBox.getChildren().add(buildSectionCard(sectionEntry.getKey(), sectionEntry.getValue(), bindings));
                }

                for (var advEntry : advancedBySection.entrySet()) {
                    var advBody = new VBox(10);
                    advBody.setPadding(new Insets(10));
                    var list = advEntry.getValue();
                    for (int i = 0; i < list.size(); i++) {
                        if (i > 0) advBody.getChildren().add(new Separator());
                        advBody.getChildren().add(createSettingRow(list.get(i), bindings, advBody));
                    }
                    var advPane = new TitledPane(
                        "Advanced · " + advEntry.getKey() + " (" + list.size() + ")",
                        advBody
                    );
                    advPane.setExpanded(false);
                    sectionsBox.getChildren().add(advPane);
                }

                if (primaryBySection.isEmpty() && advancedBySection.isEmpty()) {
                    var empty = new Label(query.isEmpty()
                        ? "No entries yet. Click \"+ Add custom setting\" below to add a setting."
                        : "No settings match \"" + filterField.getText().strip() + "\".");
                    empty.getStyleClass().add("dashboard-muted");
                    sectionsBox.getChildren().add(empty);
                }
                status.setText("Loaded " + file.getFileName());
            } catch (IOException failure) {
                status.setText("Failed to read " + file.getFileName() + ": " + failure.getMessage());
            }
        };
        filterField.textProperty().addListener((o, prev, cur) -> reload.run());
        reload.run();

        var addBtn = new Button("+ Add custom setting");
        addBtn.setOnAction(e -> addCustomPropertyRow(customRowsBox, bindings));

        var tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);

        var formContent = new VBox(12, sectionsBox, customRowsBox, addBtn);
        formContent.setPadding(new Insets(12));
        var formScroll = new ScrollPane(formContent);
        formScroll.setFitToWidth(true);

        var formTab = new Tab("Settings", formScroll);
        var rawTab = new Tab("Raw file", rawArea);
        tabs.getTabs().addAll(formTab, rawTab);

        var saveBtn = new Button("Save changes");
        saveBtn.getStyleClass().add("primary-action");
        saveBtn.setMinWidth(Region.USE_PREF_SIZE);
        saveBtn.setOnAction(e -> {
            try {
                if (tabs.getSelectionModel().getSelectedItem() == rawTab) {
                    ConfigFileStore.writeText(file, rawArea.getText());
                } else {
                    var updated = new ArrayList<ConfigFileStore.PropertyEntry>(bindings.size());
                    for (var binding : bindings) {
                        var entry = binding.toEntry();
                        if (entry != null && entry.key() != null && !entry.key().isBlank()) {
                            updated.add(entry);
                        }
                    }
                    ConfigFileStore.writePropertyEntries(file, updated, "Updated from escorIA Dashboard");
                }
                reloadLiveDashboardState(file);
                reload.run();
                status.setText("Saved " + file.getFileName());
            } catch (IOException | IllegalArgumentException failure) {
                status.setText("Failed to save " + file.getFileName() + ": " + failure.getMessage());
            }
        });

        var reloadBtn = new Button("Reload");
        reloadBtn.setMinWidth(Region.USE_PREF_SIZE);
        reloadBtn.setOnAction(e -> reload.run());

        var openBtn = new Button("Open file");
        openBtn.setMinWidth(Region.USE_PREF_SIZE);
        openBtn.setTooltip(new Tooltip(file.toString()));
        openBtn.setOnAction(e -> open(file));

        var heading = new Label(headingText);
        heading.getStyleClass().add("dashboard-heading");
        var desc = new Label(ConfigFileStore.describe(file, ConfigFileStore.Kind.PROPERTIES));
        desc.getStyleClass().add("dashboard-muted");
        desc.setWrapText(true);

        var spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        var actionBar = new HBox(8, saveBtn, reloadBtn, openBtn, spacer, filterField);
        actionBar.setAlignment(Pos.CENTER_LEFT);

        var topBox = new VBox(6, heading, desc, actionBar);
        topBox.setPadding(new Insets(10, 12, 8, 12));

        var pane = new BorderPane(tabs);
        pane.setTop(topBox);
        return pane;
    }

    private VBox buildSectionCard(
        String title,
        List<ConfigFileStore.PropertyEntry> entries,
        List<PropertyRowBinding> bindings
    ) {
        var sectionHeading = new Label(title);
        sectionHeading.getStyleClass().add("dashboard-section-title");

        var rows = new VBox(10);
        for (int i = 0; i < entries.size(); i++) {
            if (i > 0) rows.getChildren().add(new Separator());
            rows.getChildren().add(createSettingRow(entries.get(i), bindings, rows));
        }

        var card = new VBox(10, sectionHeading, rows);
        card.getStyleClass().add("dashboard-card");
        return card;
    }

    private static boolean matchesSearch(ConfigFileStore.PropertyEntry entry, String query) {
        return entry.key().toLowerCase(Locale.ROOT).contains(query)
            || entry.title().toLowerCase(Locale.ROOT).contains(query)
            || entry.description().toLowerCase(Locale.ROOT).contains(query)
            || entry.section().toLowerCase(Locale.ROOT).contains(query);
    }

    private Node createSettingRow(
        ConfigFileStore.PropertyEntry entry,
        List<PropertyRowBinding> bindings,
        VBox parentGroup
    ) {
        String key = entry.key();
        String lower = key.toLowerCase(Locale.ROOT);
        String effective = entry.active() ? entry.value() : entry.defaultValue();

        var titleLbl = new Label(entry.title());
        titleLbl.setStyle("-fx-font-weight: 600; -fx-font-size: 13px;");
        titleLbl.setTooltip(new Tooltip("Key: " + key));

        String explanation = !entry.description().isBlank()
            ? entry.description()
            : "Property key: " + key;
        var descLbl = new Label(explanation);
        descLbl.getStyleClass().add("dashboard-muted");
        descLbl.setWrapText(true);
        descLbl.setTooltip(new Tooltip("Key: " + key));

        var leftCol = new VBox(2, titleLbl, descLbl);
        leftCol.setMinWidth(200);
        leftCol.setPrefWidth(320);
        HBox.setHgrow(leftCol, Priority.SOMETIMES);

        Node control;
        PropertyRowBinding binding;

        if (!entry.choices().isEmpty()) {
            var combo = new ComboBox<String>();
            combo.setMaxWidth(Double.MAX_VALUE);
            combo.setConverter(new StringConverter<>() {
                @Override public String toString(String raw) {
                    return ConfigFileStore.humanizeToken(raw);
                }
                @Override public String fromString(String s) {
                    return s;
                }
            });
            combo.getItems().setAll(entry.choices());
            if (effective != null && !effective.isBlank() && !combo.getItems().contains(effective)) {
                combo.getItems().add(effective);
            }
            combo.setValue(effective == null || effective.isBlank() ? null : effective);
            final boolean[] touched = {entry.active()};
            combo.valueProperty().addListener((o, prev, cur) -> touched[0] = true);
            control = combo;
            binding = () -> {
                String val = combo.getValue();
                boolean active = touched[0] && val != null && !val.isBlank();
                return entry.withValue(val == null ? "" : val, active);
            };
        } else if (isBooleanSetting(lower, effective)) {
            var toggle = new CheckBox();
            boolean initial = "true".equalsIgnoreCase(effective == null ? "" : effective.strip());
            toggle.setSelected(initial);
            toggle.setText(initial ? "On" : "Off");
            final boolean[] touched = {entry.active()};
            toggle.selectedProperty().addListener((o, prev, cur) -> {
                touched[0] = true;
                toggle.setText(cur ? "On" : "Off");
            });
            control = toggle;
            binding = () -> entry.withValue(Boolean.toString(toggle.isSelected()), touched[0]);
        } else if (entry.min() != null && entry.max() != null) {
            boolean fractional = isFractional(entry.min(), entry.max(), effective);
            if (fractional) {
                double min = entry.min();
                double max = entry.max();
                double initial = parseDoubleOrDefault(effective, max, min, max);
                var slider = new Slider(min, max, initial);
                slider.setBlockIncrement((max - min) / 20.0);
                HBox.setHgrow(slider, Priority.ALWAYS);
                boolean percentScale = min >= 0.0 && max <= 1.0;
                var readout = new Label(percentScale ? formatPercent(initial) : String.format(Locale.ROOT, "%.2f", initial));
                readout.setMinWidth(46);
                final boolean[] touched = {entry.active()};
                slider.valueProperty().addListener((o, prev, cur) -> {
                    touched[0] = true;
                    double v = cur.doubleValue();
                    readout.setText(percentScale ? formatPercent(v) : String.format(Locale.ROOT, "%.2f", v));
                });
                var box = new HBox(8, slider, readout);
                box.setAlignment(Pos.CENTER_LEFT);
                control = box;
                binding = () -> entry.withValue(String.format(Locale.ROOT, "%.2f", slider.getValue()), touched[0]);
            } else {
                int min = (int) Math.round(entry.min());
                int max = (int) Math.round(entry.max());
                int initial = parseIntOrDefault(effective, min, min, max);
                var spinner = new Spinner<Integer>();
                spinner.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(min, max, initial));
                spinner.setEditable(true);
                spinner.setPrefWidth(120);
                final boolean[] touched = {entry.active()};
                spinner.valueProperty().addListener((o, prev, cur) -> touched[0] = true);
                control = spinner;
                binding = () -> {
                    Integer val = spinner.getValue();
                    return entry.withValue(val == null ? "" : Integer.toString(val), touched[0] && val != null);
                };
            }
        } else if ("#rrggbb".equals(entry.hint()) || isColorSetting(lower, effective)) {
            var hexField = new TextField(entry.active() ? entry.value() : "");
            hexField.setPromptText(entry.defaultValue().isEmpty() ? "#FFFFFF" : entry.defaultValue());
            hexField.setPrefWidth(100);
            var picker = new ColorPicker(parseColorOrDefault(effective, Color.WHITE));
            picker.setMinWidth(Region.USE_PREF_SIZE);
            picker.setOnAction(e -> hexField.setText(toHex(picker.getValue())));
            hexField.textProperty().addListener((o, prev, cur) -> {
                if (cur != null && HEX_COLOR.matcher(cur.strip()).matches()) {
                    try {
                        picker.setValue(Color.web(cur.strip()));
                    } catch (IllegalArgumentException ignored) {}
                }
            });
            var box = new HBox(8, picker, hexField);
            box.setAlignment(Pos.CENTER_LEFT);
            control = box;
            binding = () -> {
                String text = hexField.getText() == null ? "" : hexField.getText().strip();
                return entry.withValue(text, !text.isEmpty());
            };
        } else if ("folder".equals(entry.hint()) || "file".equals(entry.hint()) || isPathSetting(lower)) {
            boolean isFolder = "folder".equals(entry.hint()) || lower.endsWith(".dir") || lower.endsWith(".directory");
            var pathField = new TextField(entry.active() ? entry.value() : "");
            pathField.setPromptText(entry.defaultValue().isEmpty()
                ? (isFolder ? "Select folder…" : "Select file…")
                : entry.defaultValue());
            HBox.setHgrow(pathField, Priority.ALWAYS);
            var browse = new Button("Browse…");
            browse.setMinWidth(Region.USE_PREF_SIZE);
            browse.setOnAction(e -> {
                Path chosen = isFolder
                    ? InputMediaSupport.chooseDirectory(this, "Choose folder for " + entry.title())
                    : InputMediaSupport.chooseOpenFile(this, "Choose file for " + entry.title(),
                        new FileChooser.ExtensionFilter("All files", "*.*"));
                if (chosen != null) pathField.setText(chosen.toAbsolutePath().toString());
            });
            var box = new HBox(6, pathField, browse);
            box.setAlignment(Pos.CENTER_LEFT);
            control = box;
            binding = () -> {
                String text = pathField.getText() == null ? "" : pathField.getText().strip();
                return entry.withValue(text, !text.isEmpty());
            };
        } else if ("shortcut".equals(entry.hint()) || isShortcutSetting(lower)) {
            var keyField = new TextField(entry.active() ? entry.value() : "");
            keyField.setPromptText(entry.defaultValue().isEmpty() ? "Press Record…" : entry.defaultValue());
            HBox.setHgrow(keyField, Priority.ALWAYS);
            var recordBtn = ShortcutCapture.recordButton(keyField);
            var box = new HBox(6, keyField, recordBtn);
            box.setAlignment(Pos.CENTER_LEFT);
            control = box;
            binding = () -> {
                String text = keyField.getText() == null ? "" : keyField.getText().strip();
                return entry.withValue(text, !text.isEmpty());
            };
        } else {
            var field = new TextField(entry.active() ? entry.value() : "");
            field.setPromptText(entry.defaultValue().isEmpty() ? "Unset" : "Default: " + entry.defaultValue());
            control = field;
            binding = () -> {
                String text = field.getText() == null ? "" : field.getText().strip();
                return entry.withValue(text, !text.isEmpty());
            };
        }

        bindings.add(binding);

        var rightCol = new HBox(6, control);
        rightCol.setAlignment(Pos.CENTER_LEFT);
        rightCol.setPrefWidth(340);
        rightCol.setMinWidth(220);
        if (control instanceof HBox || control instanceof ComboBox<?> || control instanceof TextField) {
            HBox.setHgrow(control, Priority.ALWAYS);
        }
        HBox.setHgrow(rightCol, Priority.ALWAYS);

        var row = new HBox(16, leftCol, rightCol);
        row.setAlignment(Pos.CENTER_LEFT);

        if (entry.defaultValue().isEmpty() && entry.description().isEmpty() && entry.active()) {
            var removeBtn = new Button("Remove");
            removeBtn.getStyleClass().add("subtle-action");
            removeBtn.setMinWidth(Region.USE_PREF_SIZE);
            removeBtn.setOnAction(e -> {
                bindings.remove(binding);
                parentGroup.getChildren().remove(row);
            });
            rightCol.getChildren().add(removeBtn);
        }
        return row;
    }

    private static boolean isFractional(double min, double max, String effective) {
        if (Math.floor(min) != min || Math.floor(max) != max) {
            return true;
        }
        return effective != null && effective.contains(".");
    }

    private static boolean isBooleanSetting(String lowerKey, String value) {
        if ("true".equalsIgnoreCase(value) || "false".equalsIgnoreCase(value)) {
            return true;
        }
        return lowerKey.endsWith(".enabled") || lowerKey.equals("enabled");
    }

    private static boolean isColorSetting(String lowerKey, String value) {
        if (value != null && HEX_COLOR.matcher(value.strip()).matches()) {
            return true;
        }
        return lowerKey.endsWith("color");
    }

    private static boolean isPathSetting(String lowerKey) {
        return lowerKey.endsWith(".path") || lowerKey.endsWith(".dir")
            || lowerKey.endsWith(".directory") || lowerKey.endsWith(".file");
    }

    private static boolean isShortcutSetting(String lowerKey) {
        return lowerKey.contains("shortcut") || lowerKey.contains("hotkey") || lowerKey.contains("keybind");
    }

    private static void addCustomPropertyRow(VBox rowsBox, List<PropertyRowBinding> bindings) {
        var keyField = new TextField();
        keyField.setPromptText("property.key");
        keyField.setPrefWidth(220);
        var valField = new TextField();
        valField.setPromptText("value");
        HBox.setHgrow(valField, Priority.ALWAYS);

        PropertyRowBinding binding = () -> new ConfigFileStore.PropertyEntry(
            keyField.getText() == null ? "" : keyField.getText().strip(),
            valField.getText() == null ? "" : valField.getText(),
            "", "", true
        );
        bindings.add(binding);

        var removeBtn = new Button("Remove");
        var row = new HBox(6, keyField, valField, removeBtn);
        row.setAlignment(Pos.CENTER_LEFT);
        removeBtn.setOnAction(e -> {
            bindings.remove(binding);
            rowsBox.getChildren().remove(row);
        });
        rowsBox.getChildren().add(row);
        keyField.requestFocus();
    }

    private void reloadLiveDashboardState(Path file) {
        Path normalized = file.toAbsolutePath().normalize();
        if (normalized.equals(keyBindings.file().toAbsolutePath().normalize())) {
            keyBindings.load();
        }
    }

    private static int parseIntOrDefault(String raw, int fallback, int min, int max) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            int v = Integer.parseInt(raw.strip());
            return Math.max(min, Math.min(max, v));
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static double parseDoubleOrDefault(String raw, double fallback, double min, double max) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            double v = Double.parseDouble(raw.strip());
            return Math.max(min, Math.min(max, v));
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static String formatPercent(double value) {
        return Math.round(value * 100.0) + "%";
    }

    private static Color parseColorOrDefault(String raw, Color fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            return Color.web(raw.strip());
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }

    private static String toHex(Color color) {
        if (color == null) return "#FFFFFF";
        return String.format("#%02X%02X%02X",
            (int) Math.round(color.getRed() * 255),
            (int) Math.round(color.getGreen() * 255),
            (int) Math.round(color.getBlue() * 255));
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
