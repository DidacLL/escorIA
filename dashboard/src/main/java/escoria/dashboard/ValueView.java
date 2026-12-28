package escoria.dashboard;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

import escoria.protocol.TypeDTO;
import javafx.concurrent.Task;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.Tooltip;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import tools.jackson.databind.JsonNode;

/** Inspect an exact recorded value and copy, export, or reuse either the whole value or a component. */
public class ValueView extends VBox {

    static final int PREVIEW_CHAR_LIMIT = 64_000;
    private static final double TREE_ROW_HEIGHT = 24.0;

    private record Entry(String name, JsonNode value, String description) {}

    private final TreeView<Entry> tree = new TreeView<>();
    private final TextArea text = new TextArea();
    private final Label previewHint = new Label();
    private final Label emptyValue = new Label();
    private final Label description = new Label();
    private final Label status = new Label();
    private final Button copy = new Button("Copy value");
    private final Button copyJson = new Button("Copy JSON");
    private final Button save = new Button("Save value…");
    private final Button reuse = new Button("Reuse value…");

    private JsonNode value;
    private TypeDTO type;
    private Consumer<JsonNode> onReuseValue;

    public ValueView() {
        var css = ValueView.class.getResource("direct-use.css");
        if (css != null) {
            getStylesheets().add(css.toExternalForm());
        }
        getStyleClass().add("value-view");
        setSpacing(6);

        tree.getStyleClass().add("value-view-tree");
        tree.setShowRoot(false);
        tree.setFixedCellSize(TREE_ROW_HEIGHT);
        tree.setMinHeight(Region.USE_PREF_SIZE);
        tree.expandedItemCountProperty().addListener((o, previous, count) -> updateTreeHeight());
        tree.setCellFactory(view -> new TreeCell<>() {
            @Override
            protected void updateItem(Entry entry, boolean empty) {
                super.updateItem(entry, empty);
                setText(empty || entry == null ? null : label(entry));
                setTooltip(empty || entry == null || entry.description() == null || entry.description().isBlank()
                    ? null : new Tooltip(entry.description()));
            }
        });

        text.getStyleClass().add("value-view-preview");
        text.setEditable(false);
        text.setWrapText(true);
        text.setMinHeight(Region.USE_PREF_SIZE);

        previewHint.getStyleClass().add("value-view-hint");
        previewHint.setWrapText(true);
        emptyValue.getStyleClass().add("value-view-empty");
        description.getStyleClass().add("value-view-description");
        description.setWrapText(true);
        status.getStyleClass().add("value-view-status");
        status.setWrapText(true);

        for (var node : List.of(tree, text, previewHint, emptyValue, description, status)) {
            node.managedProperty().bind(node.visibleProperty());
            node.setVisible(false);
        }

        tree.getSelectionModel().selectedItemProperty().addListener((o, previous, selected) -> updateSelection());

        var clearSelection = new Button("Whole value");
        clearSelection.setMinWidth(Region.USE_PREF_SIZE);
        clearSelection.disableProperty().bind(tree.getSelectionModel().selectedItemProperty().isNull());
        clearSelection.visibleProperty().bind(tree.visibleProperty());
        clearSelection.managedProperty().bind(clearSelection.visibleProperty());
        clearSelection.setOnAction(event -> tree.getSelectionModel().clearSelection());

        copy.setMinWidth(Region.USE_PREF_SIZE);
        copyJson.setMinWidth(Region.USE_PREF_SIZE);
        copyJson.setTooltip(new Tooltip("Copy the selected text as a JSON string literal"));
        copyJson.managedProperty().bind(copyJson.visibleProperty());
        save.setMinWidth(Region.USE_PREF_SIZE);
        reuse.setMinWidth(Region.USE_PREF_SIZE);
        reuse.setTooltip(new Tooltip("Use this value or field in the Playground"));
        reuse.managedProperty().bind(reuse.visibleProperty());

        copy.setOnAction(event -> copy(false));
        copyJson.setOnAction(event -> copy(true));
        save.setOnAction(event -> save());
        reuse.setOnAction(event -> {
            var selected = selectedValue();
            if (onReuseValue != null && selected != null) {
                onReuseValue.accept(selected);
            }
        });

        getChildren().addAll(description, tree, text, previewHint, emptyValue,
            new FlowPane(6, 4, copy, copyJson, save, reuse, clearSelection), status);
        updateSelection();
    }

    public void show(JsonNode value) {
        show(value, null);
    }

    public void show(JsonNode value, TypeDTO type) {
        if (Objects.equals(this.value, value) && Objects.equals(this.type, type)) return;
        this.value = value;
        this.type = type;
        tree.getSelectionModel().clearSelection();
        boolean structured = value != null && (value.isObject() || value.isArray());
        boolean hasChildren = structured && value.size() != 0;
        if (hasChildren) {
            var root = new TreeItem<Entry>();
            root.getChildren().setAll(children(value, type));
            root.setExpanded(true);
            tree.setRoot(root);
        } else {
            tree.setRoot(null);
        }
        tree.setVisible(hasChildren);
        updateTreeHeight();
        emptyValue.setVisible(structured && !hasChildren);
        if (emptyValue.isVisible()) {
            emptyValue.setText(value.isArray() ? "Empty list" : "Empty object");
        }
        updateSelection();
    }

    public void setOnReuseValue(Consumer<JsonNode> action) {
        this.onReuseValue = action;
        updateReuseState(selectedValue());
    }

    JsonNode selectedValue() {
        var item = tree.getSelectionModel().getSelectedItem();
        return item == null || item.getValue() == null ? value : item.getValue().value();
    }

    private void updateTreeHeight() {
        if (!tree.isVisible()) {
            tree.setPrefHeight(0);
            return;
        }
        int rows = Math.max(1, tree.getExpandedItemCount());
        tree.setPrefHeight(Math.clamp(rows * TREE_ROW_HEIGHT + 10.0, 36.0, 190.0));
    }

    private void updateSelection() {
        var selected = selectedValue();
        var item = tree.getSelectionModel().getSelectedItem();
        boolean whole = item == null || item.getValue() == null;
        String help = whole ? (type == null ? null : type.description()) : item.getValue().description();
        description.setText(help == null ? "" : help);
        description.setVisible(selected != null && help != null && !help.isBlank());

        if (selected != null) {
            String fullText = exportText(selected);
            boolean truncated = fullText.length() > PREVIEW_CHAR_LIMIT;
            String display = truncated ? fullText.substring(0, PREVIEW_CHAR_LIMIT) : fullText;
            text.setText(display);
            int rows = estimatePreviewRows(display);
            text.setPrefRowCount(tree.isVisible() ? Math.min(rows, 5) : rows);
            text.setVisible(true);
            if (truncated) {
                previewHint.setText("Preview truncated at " + PREVIEW_CHAR_LIMIT + " of " + fullText.length()
                    + " characters — Copy and Save export the full exact value.");
                previewHint.setVisible(true);
            } else {
                previewHint.setText("");
                previewHint.setVisible(false);
            }
        } else {
            text.setText("");
            text.setVisible(false);
            previewHint.setText("");
            previewHint.setVisible(false);
        }

        copy.setText(whole ? "Copy value" : "Copy selection");
        save.setText(whole ? "Save value…" : "Save selection…");
        copy.setDisable(selected == null);
        save.setDisable(selected == null);

        boolean jsonDistinct = selected != null && selected.isString();
        copyJson.setVisible(jsonDistinct);
        copyJson.setDisable(!jsonDistinct);

        updateReuseState(selected);
        status.setVisible(false);
    }

    private void updateReuseState(JsonNode selected) {
        boolean hasHandler = onReuseValue != null;
        reuse.setVisible(hasHandler);
        reuse.setDisable(!hasHandler || selected == null);
    }

    private static int estimatePreviewRows(String display) {
        if (display.isEmpty()) {
            return 2;
        }
        int newlineCount = 1;
        for (int i = 0; i < display.length(); i++) {
            if (display.charAt(i) == '\n') {
                newlineCount++;
            }
        }
        int wrappedEstimate = (int) Math.ceil(display.length() / 80.0);
        return Math.clamp(Math.max(newlineCount, wrappedEstimate), 2, 12);
    }

    private void copy(boolean asJson) {
        var selected = selectedValue();
        if (selected == null) {
            return;
        }
        var content = new ClipboardContent();
        content.putString(asJson ? selected.toPrettyString() : exportText(selected));
        showStatus(Clipboard.getSystemClipboard().setContent(content)
            ? (asJson ? "Copied JSON." : "Copied.")
            : "Clipboard is unavailable.");
    }

    private void save() {
        var selected = selectedValue();
        if (selected == null) {
            return;
        }
        var chooser = new FileChooser();
        chooser.setTitle("Save recorded value");
        var jsonFilter = new FileChooser.ExtensionFilter("JSON files (*.json)", "*.json");
        var textFilter = new FileChooser.ExtensionFilter("Text files (*.txt)", "*.txt");
        var allFilter = new FileChooser.ExtensionFilter("All files (*.*)", "*.*");
        if (selected.isString()) {
            chooser.getExtensionFilters().addAll(textFilter, jsonFilter, allFilter);
            chooser.setSelectedExtensionFilter(textFilter);
            chooser.setInitialFileName("result.txt");
        } else {
            chooser.getExtensionFilters().addAll(jsonFilter, textFilter, allFilter);
            chooser.setSelectedExtensionFilter(jsonFilter);
            chooser.setInitialFileName("result.json");
        }
        var scene = getScene();
        var target = chooser.showSaveDialog(scene == null ? null : scene.getWindow());
        if (target == null) return;

        var task = new Task<Void>() {
            @Override
            protected Void call() throws IOException {
                Files.writeString(target.toPath(), exportText(selected), StandardCharsets.UTF_8);
                return null;
            }
        };
        task.setOnSucceeded(event -> showStatus("Saved " + target.getName() + "."));
        task.setOnFailed(event -> showStatus("Could not save: " + task.getException().getMessage()));
        Thread.ofVirtual().name("Save recorded value").start(task);
    }

    private void showStatus(String message) {
        status.setText(message);
        status.setVisible(true);
    }

    static String exportText(JsonNode value) {
        return value.isString() ? value.asString() : value.toPrettyString();
    }

    private static String label(Entry entry) {
        var value = entry.value();
        if (value.isArray() || value.isObject()) {
            String unit = value.isArray() ? " items" : " fields";
            return entry.name() + " (" + value.size() + unit + ")";
        }
        String scalar = value.isString() ? value.asString() : value.toString();
        int limit = Math.min(120, scalar.length());
        String prefix = scalar.substring(0, limit).replace('\r', ' ').replace('\n', ' ');
        return entry.name() + " · " + (prefix.isEmpty() ? "Empty text" : prefix)
            + (limit < scalar.length() ? "…" : "");
    }

    private static List<TreeItem<Entry>> children(JsonNode value, TypeDTO type) {
        var children = new ArrayList<TreeItem<Entry>>();
        if (value.isObject()) {
            for (var field : value.properties()) {
                var info = type == null || type.fields() == null ? null : type.fields().stream()
                    .filter(component -> component.name().equals(field.getKey())).findFirst().orElse(null);
                children.add(item(field.getKey(), field.getValue(),
                    info == null ? null : info.type(), info == null ? null : info.description()));
            }
        } else {
            for (int i = 0; i < value.size(); i++) {
                children.add(item("[" + i + "]", value.get(i), type == null ? null : type.elementType(), null));
            }
        }
        return children;
    }

    private static TreeItem<Entry> item(String name, JsonNode value, TypeDTO type, String help) {
        String description = (help == null || help.isBlank()) && type != null ? type.description() : help;
        var item = new TreeItem<>(new Entry(name, value, description));
        if ((value.isArray() || value.isObject()) && value.size() != 0) {
            // Expand one level at a time so opening a Run doesn't instantiate an entire vector matrix.
            item.getChildren().add(new TreeItem<>());
            item.expandedProperty().addListener((o, previous, expanded) -> {
                if (expanded && item.getChildren().getFirst().getValue() == null) {
                    item.getChildren().setAll(children(value, type));
                }
            });
        }
        return item;
    }
}
