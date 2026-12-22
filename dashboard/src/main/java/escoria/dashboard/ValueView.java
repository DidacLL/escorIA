package escoria.dashboard;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import escoria.protocol.TypeDTO;
import javafx.concurrent.Task;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.control.Tooltip;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import tools.jackson.databind.JsonNode;

/** Inspect an exact recorded value and copy or export either the whole value or a component. */
public class ValueView extends VBox {

    private record Entry(String name, JsonNode value, String description) {}

    private final TreeView<Entry> tree = new TreeView<>();
    private final TextArea text = new TextArea();
    private final Label emptyValue = new Label();
    private final Label description = new Label();
    private final Label status = new Label();
    private final Button copy = new Button("Copy value");
    private final Button save = new Button("Save value…");
    private JsonNode value;
    private TypeDTO type;

    public ValueView() {
        setSpacing(6);
        tree.setShowRoot(false);
        tree.setPrefHeight(160);
        tree.setCellFactory(view -> new TreeCell<>() {
            @Override
            protected void updateItem(Entry entry, boolean empty) {
                super.updateItem(entry, empty);
                setText(empty || entry == null ? null : label(entry));
                setTooltip(empty || entry == null || entry.description() == null || entry.description().isBlank()
                    ? null : new Tooltip(entry.description()));
            }
        });
        text.setEditable(false);
        text.setWrapText(true);
        text.setPrefRowCount(5);
        for (var node : List.of(tree, text, emptyValue, description, status)) {
            node.managedProperty().bind(node.visibleProperty());
            node.setVisible(false);
        }
        status.setWrapText(true);
        description.setWrapText(true);
        tree.getSelectionModel().selectedItemProperty().addListener((o, previous, selected) -> updateSelection());
        var clearSelection = new Button("Whole value");
        clearSelection.disableProperty().bind(tree.getSelectionModel().selectedItemProperty().isNull());
        clearSelection.visibleProperty().bind(tree.visibleProperty());
        clearSelection.managedProperty().bind(clearSelection.visibleProperty());
        clearSelection.setOnAction(event -> tree.getSelectionModel().clearSelection());
        copy.setOnAction(event -> copy());
        save.setOnAction(event -> save());
        getChildren().addAll(description, tree, text, emptyValue,
            new FlowPane(6, 4, copy, save, clearSelection), status);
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
        emptyValue.setVisible(structured && !hasChildren);
        if (emptyValue.isVisible()) {
            emptyValue.setText(value.isArray() ? "Empty list" : "Empty object");
        }
        updateSelection();
    }

    private JsonNode selectedValue() {
        var item = tree.getSelectionModel().getSelectedItem();
        return item == null || item.getValue() == null ? value : item.getValue().value();
    }

    private void updateSelection() {
        var selected = selectedValue();
        var item = tree.getSelectionModel().getSelectedItem();
        boolean whole = item == null || item.getValue() == null;
        String help = whole ? (type == null ? null : type.description()) : item.getValue().description();
        description.setText(help == null ? "" : help);
        description.setVisible(selected != null && help != null && !help.isBlank());
        text.setVisible(selected != null && !selected.isArray() && !selected.isObject());
        text.setText(text.isVisible() ? exportText(selected) : "");
        copy.setText(whole ? "Copy value" : "Copy selection");
        save.setText(whole ? "Save value…" : "Save selection…");
        copy.setDisable(selected == null);
        save.setDisable(selected == null);
        status.setVisible(false);
    }

    private void copy() {
        var content = new ClipboardContent();
        content.putString(exportText(selectedValue()));
        showStatus(Clipboard.getSystemClipboard().setContent(content) ? "Copied." : "Clipboard is unavailable.");
    }

    private void save() {
        var selected = selectedValue();
        var chooser = new FileChooser();
        chooser.setTitle("Save recorded value");
        chooser.setInitialFileName(selected.isString() ? "result.txt" : "result.json");
        var target = chooser.showSaveDialog(getScene().getWindow());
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

    private static String exportText(JsonNode value) {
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
