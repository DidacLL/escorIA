package escoria.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.SortedList;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import static escoria.dashboard.ConfigurationView.JSON;
import static escoria.dashboard.ConfigurationView.field;
import static escoria.dashboard.ConfigurationView.message;
import static escoria.dashboard.ConfigurationView.text;

final class ConfiguredApplications extends VBox implements SettingsPage.Editor {
    private static final class Row {
        private JsonNode value;
        private boolean changed;

        Row(JsonNode value) {
            this.value = value;
        }
    }

    private final Runnable changed;
    private final ObservableList<Row> rows = FXCollections.observableArrayList();
    private final TableView<Row> table = new TableView<>();
    private final TextField id = new TextField();
    private final TextField name = new TextField();
    private final TextField executable = new TextField();
    private final TextField workingDirectory = new TextField();
    private final CheckBox defaultDirectory = new CheckBox("Not supplied");
    private final ListView<JsonNode> arguments = new ListView<>();
    private final TextField argument = new TextField();
    private final Label issue = message("");
    private final GridPane details = new GridPane();
    private final Button remove = new Button("Remove");
    private boolean loading;

    ConfiguredApplications(Runnable changed) {
        this.changed = changed;
        setSpacing(8);
        var sorted = new SortedList<>(rows);
        sorted.comparatorProperty().bind(table.comparatorProperty());
        table.setItems(sorted);
        table.getColumns().add(column("Name", "name"));
        table.getColumns().add(column("ID", "id"));
        table.getColumns().add(column("Executable", "executable"));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPrefHeight(180);
        table.getSelectionModel().selectedItemProperty().addListener((observable, before, selected) -> show(selected));

        var add = new Button("Add application");
        add.setOnAction(event -> {
            var value = JSON.createObjectNode().put("id", "").put("name", "").put("executable", "");
            value.putArray("arguments");
            var row = new Row(value);
            row.changed = true;
            rows.add(row);
            table.getSelectionModel().select(row);
            changed.run();
            id.requestFocus();
        });
        remove.setOnAction(event -> {
            Row row = selected();
            if (row == null) return;
            rows.remove(row);
            changed.run();
        });

        details.setHgap(8);
        details.setVgap(6);
        field(details, 0, "ID", id);
        field(details, 1, "Name", name);
        var executableBrowse = new Button("Browse…");
        executableBrowse.setOnAction(event -> {
            var chooser = new FileChooser();
            chooser.setTitle("Choose the executable");
            var file = chooser.showOpenDialog(getScene().getWindow());
            if (file != null) executable.setText(file.getAbsolutePath());
        });
        field(details, 2, "Executable", new HBox(6, executable, executableBrowse));
        HBox.setHgrow(executable, Priority.ALWAYS);

        var directoryBrowse = new Button("Browse…");
        directoryBrowse.setOnAction(event -> {
            var chooser = new DirectoryChooser();
            chooser.setTitle("Choose the working directory");
            var file = chooser.showDialog(getScene().getWindow());
            if (file != null) workingDirectory.setText(file.getAbsolutePath());
        });
        field(details, 3, "Working directory", new HBox(6, defaultDirectory, workingDirectory, directoryBrowse));
        HBox.setHgrow(workingDirectory, Priority.ALWAYS);
        workingDirectory.disableProperty().bind(defaultDirectory.selectedProperty());
        directoryBrowse.disableProperty().bind(defaultDirectory.selectedProperty());

        arguments.setPrefHeight(108);
        arguments.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(JsonNode item, boolean empty) {
                super.updateItem(item, empty);
                // JSON quoting makes empty strings, whitespace and escapes visible without changing the argument.
                setText(empty || item == null ? null : item.toString());
            }
        });
        arguments.getSelectionModel().selectedItemProperty().addListener((observable, before, selected) ->
                argument.setText(selected == null ? "" : selected.asText("")));
        argument.setPromptText("Literal argument");
        var append = new Button("Append");
        append.setOnAction(event -> writeArgument(-1));
        var replace = new Button("Replace");
        replace.setOnAction(event -> writeArgument(arguments.getSelectionModel().getSelectedIndex()));
        var delete = new Button("Remove argument");
        delete.setOnAction(event -> {
            int index = arguments.getSelectionModel().getSelectedIndex();
            if (index >= 0) {
                arguments.getItems().remove(index);
                editArguments();
            }
        });
        var up = new Button("Up");
        up.setOnAction(event -> moveArgument(-1));
        var down = new Button("Down");
        down.setOnAction(event -> moveArgument(1));
        var reset = new Button("Reset argument list");
        reset.setOnAction(event -> {
            arguments.getItems().clear();
            editArguments();
        });
        var edit = new HBox(6, argument, append, replace);
        HBox.setHgrow(argument, Priority.ALWAYS);
        field(details, 4, "Arguments, in launch order", new VBox(6, arguments, edit,
                new HBox(6, delete, up, down, reset)));

        id.textProperty().addListener((observable, before, after) -> edit("id", after));
        name.textProperty().addListener((observable, before, after) -> edit("name", after));
        executable.textProperty().addListener((observable, before, after) -> edit("executable", after));
        workingDirectory.textProperty().addListener((observable, before, after) -> edit("workingDirectory", after));
        defaultDirectory.selectedProperty().addListener((observable, before, after) -> edit(
                "workingDirectory", after ? null : workingDirectory.getText()));
        getChildren().addAll(table, new HBox(8, add, remove), issue, details);
        show(null);
    }

    @Override public Node node() { return this; }

    @Override
    public void load(JsonNode saved) {
        loading = true;
        Row selected = selected();
        String selectedId = selected == null ? "" : text(selected.value, "id");
        rows.clear();
        if (saved.isArray()) saved.forEach(value -> rows.add(new Row(value.deepCopy())));
        else if (!saved.isNull() && !saved.isMissingNode()) rows.add(new Row(saved.deepCopy()));
        var restore = rows.stream().filter(row -> selectedId.equals(text(row.value, "id"))).findFirst();
        if (restore.isPresent()) table.getSelectionModel().select(restore.orElseThrow());
        else table.getSelectionModel().selectFirst();
        show(selected());
    }

    @Override
    public JsonNode value() {
        var ids = new HashSet<String>();
        var draft = JSON.createArrayNode();
        for (Row row : rows) {
            String id = text(row.value, "id");
            if (row.changed && (id.isBlank() || text(row.value, "name").isBlank()
                    || text(row.value, "executable").isBlank())) {
                throw new IllegalArgumentException("Each edited application needs an ID, name and executable.");
            }
            if (!id.isBlank() && !ids.add(id) && rows.stream()
                    .anyMatch(other -> other.changed && id.equals(text(other.value, "id")))) {
                throw new IllegalArgumentException("Application ID already used: " + id);
            }
            draft.add(row.value);
        }
        return draft;
    }

    private TableColumn<Row, String> column(String caption, String key) {
        var column = new TableColumn<Row, String>(caption);
        column.setCellValueFactory(row -> {
            var value = row.getValue().value;
            return new ReadOnlyStringWrapper(value.isObject() ? text(value, key)
                    : key.equals("name") ? "(Invalid entry)" : "");
        });
        return column;
    }

    private Row selected() {
        return table.getSelectionModel().getSelectedItem();
    }

    private void show(Row row) {
        loading = true;
        var value = row == null ? JSON.missingNode() : row.value;
        details.setDisable(row == null);
        remove.setDisable(row == null);
        id.setText(text(value, "id"));
        name.setText(text(value, "name"));
        executable.setText(text(value, "executable"));
        workingDirectory.setText(text(value, "workingDirectory"));
        defaultDirectory.setSelected(!value.hasNonNull("workingDirectory"));
        var parts = new ArrayList<JsonNode>();
        if (value.path("arguments").isArray()) value.path("arguments").forEach(parts::add);
        arguments.getItems().setAll(parts);
        checkEntry(row);
        loading = false;
    }

    private void edit(String key, String value) {
        Row row = selected();
        if (loading || row == null) return;
        var object = editable(row);
        if (value == null) object.putNull(key);
        else object.put(key, value);
        onChange(row);
    }

    private void writeArgument(int index) {
        if (selected() == null) return;
        JsonNode value = JSON.getNodeFactory().textNode(argument.getText());
        if (index < 0) {
            arguments.getItems().add(value);
            index = arguments.getItems().size() - 1;
        } else {
            arguments.getItems().set(index, value);
        }
        arguments.getSelectionModel().select(index);
        editArguments();
    }

    private void moveArgument(int delta) {
        int index = arguments.getSelectionModel().getSelectedIndex();
        int destination = index + delta;
        var items = arguments.getItems();
        if (index < 0 || destination < 0 || destination >= items.size()) return;
        JsonNode entry = items.remove(index);
        items.add(destination, entry);
        arguments.getSelectionModel().select(destination);
        editArguments();
    }

    private void editArguments() {
        Row row = selected();
        if (row == null) return;
        editable(row).putArray("arguments").addAll(List.copyOf(arguments.getItems()));
        onChange(row);
    }

    private static ObjectNode editable(Row row) {
        if (!(row.value instanceof ObjectNode)) row.value = JSON.createObjectNode();
        return (ObjectNode) row.value;
    }

    private void onChange(Row row) {
        row.changed = true;
        checkEntry(row);
        table.refresh();
        changed.run();
    }

    private void checkEntry(Row row) {
        if (row == null) issue.setText("");
        else if (!row.value.isObject()) issue.setText("Invalid saved application entry: " + row.value);
        else if (row.value.hasNonNull("arguments") && (!row.value.path("arguments").isArray()
                || !row.value.path("arguments").valueStream().allMatch(JsonNode::isTextual))) {
            issue.setText("The saved arguments are malformed. Correct or reset them.");
        } else issue.setText("");
    }
}
