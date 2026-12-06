package escoria.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.LongNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import javafx.application.Platform;
import javafx.beans.Observable;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.SortedList;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.TitledPane;
import javafx.scene.input.Clipboard;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

import static escoria.dashboard.InputEditor.JSON;
import static escoria.dashboard.InputEditor.readJson;

/** The small set of recurring controls used by the direct-input forms. */
final class InputFields {
    enum Picker { OPEN, SAVE, FOLDER, FILE_OR_FOLDER }

    interface Field {
        Node node();
        JsonNode value();
        boolean accepts(JsonNode value);
        void load(JsonNode value);
    }

    record Member(String name, Field field) {}

    record Column(String label, String key) {}

    private record Control(Node node, Supplier<JsonNode> reader, Predicate<JsonNode> acceptsValue,
                           Consumer<JsonNode> writer) implements Field {
        @Override public JsonNode value() { return reader.get(); }
        @Override public boolean accepts(JsonNode value) { return acceptsValue.test(value); }
        @Override public void load(JsonNode value) { writer.accept(value); }
    }

    private InputFields() {}

    static Member of(String key, Field field) {
        return new Member(key, field);
    }

    static Column column(String label, String key) {
        return new Column(label, key);
    }

    static Field record(Member... members) {
        var box = new VBox(8);
        for (var member : members) {
            box.getChildren().add(member.field().node());
        }
        return new Control(box, () -> {
            var object = JSON.createObjectNode();
            for (var member : members) object.set(member.name(), member.field().value());
            return object;
        }, value -> {
            if (!(value instanceof ObjectNode object) || object.size() != members.length) return false;
            for (var member : members) {
                if (!object.has(member.name()) || !member.field().accepts(object.get(member.name()))) return false;
            }
            return true;
        }, value -> {
            for (var member : members) member.field().load(value.get(member.name()));
        });
    }

    static Field accepting(Field field, Predicate<JsonNode> accepts) {
        return new Control(field.node(), field::value, accepts, field::load);
    }

    static Field group(String label, Field content) {
        var pane = new TitledPane(label, content.node());
        pane.setCollapsible(false);
        return new Control(pane, content::value, content::accepts, content::load);
    }

    static Field text(String label) {
        return text(label, "");
    }

    static Field text(String label, String initial) {
        var note = new Label();
        var field = singleLine(initial, note);
        protectExactPaste(field, false, note);
        return new Control(labelled(label, field, note), () -> new TextNode(field.getText()),
                value -> value.isTextual() && fitsText(value.textValue(), false),
                value -> field.setText(value.textValue()));
    }

    static Field multiline(String label) {
        var note = new Label();
        var area = new TextArea() {
            @Override
            public void paste() {
                if (mayPaste(true, note)) super.paste();
            }
        };
        area.setPrefRowCount(3);
        area.setWrapText(true);
        protectExactPaste(area, true, note);
        return new Control(labelled(label, area, note), () -> new TextNode(area.getText()),
                value -> value.isTextual() && fitsText(value.textValue(), true),
                value -> area.setText(value.textValue()));
    }

    static Field bool(String label) {
        var checkbox = new CheckBox(label);
        return new Control(checkbox, () -> BooleanNode.valueOf(checkbox.isSelected()), JsonNode::isBoolean,
                value -> checkbox.setSelected(value.booleanValue()));
    }

    static Field integer(String label, int initial) {
        var field = new TextField(Integer.toString(initial));
        return new Control(labelled(label, field),
                () -> {
                    try {
                        return IntNode.valueOf(Integer.parseInt(field.getText().strip()));
                    } catch (NumberFormatException ex) {
                        throw new IllegalArgumentException(label + " must be a whole number in the Java int range.", ex);
                    }
                }, value -> value.isIntegralNumber() && value.canConvertToInt(),
                value -> field.setText(value.asText()));
    }

    static Field wholeNumber(String label, long initial) {
        var field = new TextField(Long.toString(initial));
        return new Control(labelled(label, field),
                () -> {
                    try {
                        return LongNode.valueOf(Long.parseLong(field.getText().strip()));
                    } catch (NumberFormatException ex) {
                        throw new IllegalArgumentException(label + " must be a whole number in the Java long range.", ex);
                    }
                }, value -> value.isIntegralNumber() && value.canConvertToLong(),
                value -> field.setText(value.asText()));
    }

    static Field number(String label) {
        var field = new TextField("0");
        return new Control(labelled(label, field), () -> {
            var value = readJson(field.getText());
            if (!value.isNumber()) throw new IllegalArgumentException(label + " must be a JSON number.");
            return value;
        }, JsonNode::isNumber, value -> field.setText(value.asText()));
    }

    static Field decimal(String label) {
        var field = new TextField("0");
        field.setTextFormatter(new TextFormatter<>(change -> change.getControlNewText().matches("[+-]?\\d*(\\.\\d*)?")
                ? change : null));
        return new Control(labelled(label, field), () -> {
            String text = field.getText();
            if (!decimalWireValue(text)) throw new IllegalArgumentException(label + " must be a plain decimal.");
            return new TextNode(text);
        }, value -> value.isTextual() && decimalWireValue(value.textValue()), value -> field.setText(value.textValue()));
    }

    private static boolean decimalWireValue(String text) {
        return text.matches("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)");
    }

    static final class ChoiceField implements Field {
        private final ComboBox<String> control;
        private final Node node;

        private ChoiceField(String label, List<String> options) {
            control = new ComboBox<>(FXCollections.observableArrayList(options));
            control.getSelectionModel().selectFirst();
            node = labelled(label, control);
        }

        ComboBox<String> control() { return control; }

        @Override public Node node() { return node; }
        @Override public JsonNode value() { return new TextNode(control.getValue()); }

        @Override
        public boolean accepts(JsonNode value) {
            return value.isTextual() && control.getItems().contains(value.textValue());
        }

        @Override public void load(JsonNode value) { control.setValue(value.textValue()); }
    }

    static ChoiceField enumeration(String label, Class<? extends Enum<?>> type) {
        return new ChoiceField(label, Arrays.stream(type.getEnumConstants()).map(Enum::name).toList());
    }

    static Field optional(String label, Field field) {
        var absent = new CheckBox("Not supplied");
        absent.setSelected(true);
        field.node().disableProperty().bind(absent.selectedProperty());
        var box = new VBox(5, new Label(label), absent, field.node());
        return new Control(box, () -> absent.isSelected() ? NullNode.instance : field.value(),
                value -> value.isNull() || field.accepts(value),
                value -> {
                    absent.setSelected(value.isNull());
                    if (!value.isNull()) field.load(value);
                });
    }

    static Field nullable(Field field, BooleanSupplier enabled, Observable observed) {
        field.node().setDisable(!enabled.getAsBoolean());
        observed.addListener(ignored -> field.node().setDisable(!enabled.getAsBoolean()));
        return new Control(field.node(), () -> enabled.getAsBoolean() ? field.value() : NullNode.instance,
                value -> value.isNull() || field.accepts(value),
                value -> {
                    if (!value.isNull()) field.load(value);
                });
    }

    static Field json(String label, String initial) {
        var area = new TextArea(initial);
        area.setPrefRowCount(4);
        area.setStyle("-fx-font-family: monospace;");
        return new Control(labelled(label, area), () -> readJson(area.getText()),
                value -> !value.isNull(), value -> area.setText(value.toPrettyString()));
    }

    static Field path(String label, Picker mode) {
        var note = new Label();
        var entry = singleLine("", note);
        protectExactPaste(entry, false, note);
        var row = new HBox(6, entry);
        HBox.setHgrow(entry, Priority.ALWAYS);
        if (mode != Picker.FOLDER) {
            var files = new Button(mode == Picker.SAVE ? "Choose destination…" : "Pick file…");
            files.setOnAction(event -> {
                var chooser = new FileChooser();
                chooser.setTitle(label);
                var selected = mode == Picker.SAVE
                        ? chooser.showSaveDialog(entry.getScene().getWindow())
                        : chooser.showOpenDialog(entry.getScene().getWindow());
                if (selected != null) entry.setText(selected.getAbsolutePath());
            });
            row.getChildren().add(files);
        }
        if (mode == Picker.FOLDER || mode == Picker.FILE_OR_FOLDER) {
            var folders = new Button("Pick folder…");
            folders.setOnAction(event -> {
                var chooser = new DirectoryChooser();
                chooser.setTitle(label);
                var selected = chooser.showDialog(entry.getScene().getWindow());
                if (selected != null) entry.setText(selected.getAbsolutePath());
            });
            row.getChildren().add(folders);
        }
        var caption = new Label(label);
        caption.setLabelFor(entry);
        return new Control(new VBox(4, caption, row, note),
                () -> new TextNode(entry.getText()),
                value -> value.isTextual() && fitsText(value.textValue(), false),
                value -> entry.setText(value.textValue()));
    }

    static Field bytes(String label) {
        var entry = new TextArea();
        entry.setPrefRowCount(3);
        var upload = new Button("Read bytes from file…");
        var note = new Label();
        note.setWrapText(true);
        upload.setOnAction(event -> {
            var chooser = new FileChooser();
            chooser.setTitle("Select file for " + label);
            var file = chooser.showOpenDialog(upload.getScene().getWindow());
            if (file == null) return;
            upload.setDisable(true);
            var state = "Reading " + file.getName();
            note.setText(state);
            var initial = entry.getText();
            Thread.ofVirtual().start(() -> {
                try {
                    String encoded = Base64.getEncoder().encodeToString(Files.readAllBytes(file.toPath()));
                    Platform.runLater(() -> {
                        if (entry.getText().equals(initial)) {
                            entry.setText(encoded);
                            note.setText("");
                        } else {
                            note.setText("The file was read. Your more recent edit was kept.");
                        }
                        upload.setDisable(false);
                    });
                } catch (IOException | RuntimeException ex) {
                    Platform.runLater(() -> {
                        note.setText(ex.getMessage());
                        upload.setDisable(false);
                    });
                }
            });
        });
        return new Control(new VBox(4, labelled(label + " (Base64)", entry), upload, note),
                () -> new TextNode(entry.getText()), value -> value.isTextual() && fitsText(value.textValue(), true),
                value -> entry.setText(value.textValue()));
    }

    static Field applicationPicker(DashboardSession session, Field reference) {
        var entries = new ComboBox<JsonNode>();
        entries.setPromptText("Discovered applications");
        entries.setCellFactory(ignored -> applicationCell());
        entries.setButtonCell(applicationCell());
        entries.setOnAction(event -> {
            var selection = entries.getValue();
            if (selection != null && reference.accepts(selection.path("ref"))) {
                reference.load(selection.path("ref"));
            }
        });
        var discover = new Button("Discover / Refresh applications");
        var status = new Label();
        status.setWrapText(true);
        var busy = new javafx.beans.property.SimpleBooleanProperty();
        discover.disableProperty().bind(busy.or(session.connectedProperty().not()));
        discover.setOnAction(event -> {
            busy.set(true);
            status.setText("Discovering applications…");
            session.invoke("computer.apps.discover", JSON.createObjectNode(), inspection -> {
                busy.set(false);
                var calls = inspection.path("calls");
                for (var call : calls) {
                    if (!call.path("parentCallId").isNull() && !call.path("parentCallId").isMissingNode()) continue;
                    var result = call.path("result");
                    if (result.isObject()) {
                        var discovered = FXCollections.<JsonNode>observableArrayList();
                        result.path("entries").forEach(discovered::add);
                        entries.setItems(discovered);
                        var failures = result.path("incompleteSources");
                        if (!failures.isEmpty()) {
                            status.setText("Incomplete sources: " + display(failures));
                        } else {
                            status.setText(discovered.isEmpty() ? "No applications discovered." : "");
                        }
                    } else {
                        status.setText(call.path("exception").path("message").asText("No application catalog was returned."));
                    }
                    return;
                }
                status.setText("No recorded application catalog.");
            }, error -> {
                busy.set(false);
                status.setText(error);
            });
        });
        var pane = new VBox(6, new HBox(6, entries, discover), status, reference.node());
        return new Control(pane, reference::value, reference::accepts, reference::load);
    }

    private static ListCell<JsonNode> applicationCell() {
        return new ListCell<>() {
            @Override
            protected void updateItem(JsonNode item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    return;
                }
                var ref = item.path("ref");
                setText(item.path("displayName").asText() + "  [" + ref.path("kind").asText() + ", "
                        + ref.path("identity").asText() + "]");
            }
        };
    }

    static Field strings(String label, String itemLabel) {
        return ordered(label, text(itemLabel), column(itemLabel, ""));
    }

    static Field decimals(String label) {
        return ordered(label, decimal("Value"), column("Value", ""));
    }

    static Field ordered(String label, Field item, Column... columns) {
        return new OrderedInput(label, item, columns);
    }

    private static final class OrderedInput implements Field {
        private static final class Row {
            private final JsonNode value;

            Row(JsonNode value) { this.value = value; }
        }

        private final TableView<Row> table = new TableView<>();
        private final ObservableList<Row> rows = FXCollections.observableArrayList();
        private final Label status = new Label();
        private final Field item;
        private final VBox box;

        OrderedInput(String label, Field item, Column[] columns) {
            this.item = item;
            var sorted = new SortedList<>(rows);
            sorted.comparatorProperty().bind(table.comparatorProperty());
            table.setItems(sorted);
            table.setPrefHeight(141);
            table.setPlaceholder(new Label("No items"));
            table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

            var order = new TableColumn<Row, Number>("Order");
            order.setMaxWidth(64);
            order.setSortable(false);
            order.setCellValueFactory(cell -> new javafx.beans.property.ReadOnlyIntegerWrapper(
                    rows.indexOf(cell.getValue()) + 1));
            table.getColumns().add(order);
            for (var source : columns) {
                var col = new TableColumn<Row, String>(source.label());
                col.setCellValueFactory(cell -> {
                    var value = cell.getValue().value;
                    var columnValue = source.key().isEmpty() ? value : value.path(source.key());
                    return new ReadOnlyStringWrapper(display(columnValue));
                });
                table.getColumns().add(col);
            }
            var selection = table.getSelectionModel();
            selection.selectedItemProperty().addListener((ignored, previous, current) -> {
                if (current != null) item.load(current.value);
            });
            var add = new Button("Add item");
            add.setOnAction(event -> edit(-1));
            var replace = new Button("Update selected");
            replace.disableProperty().bind(selection.selectedItemProperty().isNull());
            replace.setOnAction(event -> edit(rows.indexOf(selection.getSelectedItem())));
            var remove = new Button("Remove");
            remove.disableProperty().bind(selection.selectedItemProperty().isNull());
            remove.setOnAction(event -> {
                rows.remove(selection.getSelectedItem());
                table.refresh();
            });
            var up = new Button("Move earlier");
            up.disableProperty().bind(selection.selectedItemProperty().isNull());
            up.setOnAction(event -> move(-1));
            var down = new Button("Move later");
            down.disableProperty().bind(selection.selectedItemProperty().isNull());
            down.setOnAction(event -> move(1));
            status.setWrapText(true);
            var caption = new Label(label);
            caption.setLabelFor(table);
            var entry = new TitledPane("Edit list items", new VBox(8, item.node(), new HBox(6, add, replace), status));
            entry.setExpanded(false);
            selection.selectedItemProperty().addListener((ignored, previous, current) -> {
                if (current != null) entry.setExpanded(true);
            });
            box = new VBox(6, caption, table, new HBox(6, remove, up, down), entry);
        }

        private void edit(int index) {
            try {
                var row = new Row(item.value());
                if (index < 0) rows.add(row);
                else rows.set(index, row);
                table.getSelectionModel().select(row);
                table.refresh();
                status.setText("");
            } catch (IllegalArgumentException ex) {
                status.setText(ex.getMessage());
            }
        }

        private void move(int delta) {
            var row = table.getSelectionModel().getSelectedItem();
            int original = rows.indexOf(row);
            int next = original + delta;
            if (original < 0 || next < 0 || next >= rows.size()) return;
            rows.remove(original);
            rows.add(next, row);
            table.getSortOrder().clear();
            table.getSelectionModel().select(row);
            table.refresh();
        }

        @Override public Node node() { return box; }

        @Override
        public JsonNode value() {
            ArrayNode list = JSON.createArrayNode();
            rows.forEach(row -> list.add(row.value));
            return list;
        }

        @Override
        public boolean accepts(JsonNode value) {
            if (!value.isArray()) return false;
            for (var row : value) {
                if (!item.accepts(row)) return false;
            }
            return true;
        }

        @Override
        public void load(JsonNode value) {
            table.getSelectionModel().clearSelection();
            rows.clear();
            value.forEach(row -> rows.add(new Row(row)));
            table.refresh();
        }
    }

    private static VBox labelled(String text, Node node, Node... detail) {
        var label = new Label(text);
        label.setLabelFor(node);
        var box = new VBox(4, label, node);
        box.getChildren().addAll(detail);
        return box;
    }

    private static TextField singleLine(String initial, Label note) {
        return new TextField(initial) {
            @Override
            public void paste() {
                if (mayPaste(false, note)) super.paste();
            }
        };
    }

    private static final String PASTE_MESSAGE =
            "Use Raw JSON for text this field cannot preserve, including control characters.";

    private static boolean mayPaste(boolean multiline, Label note) {
        String value = Clipboard.getSystemClipboard().getString();
        if (value != null && !fitsText(value, multiline)) {
            note.setText(PASTE_MESSAGE);
            return false;
        }
        return true;
    }

    private static void protectExactPaste(TextInputControl input, boolean multiline, Label note) {
        input.setTextFormatter(new TextFormatter<>(change -> {
            if (!fitsText(change.getText(), multiline)) {
                note.setText(PASTE_MESSAGE);
                return null;
            }
            note.setText("");
            return change;
        }));
        note.setVisible(false);
        note.setManaged(false);
        note.visibleProperty().bind(note.textProperty().isNotEmpty());
        note.managedProperty().bind(note.visibleProperty());
        note.setWrapText(true);
    }

    private static boolean fitsText(String text, boolean multiline) {
        return text.codePoints().noneMatch(character -> Character.isISOControl(character)
                && !(multiline && (character == '\n' || character == '\t')));
    }

    private static String display(JsonNode value) {
        if (value.isTextual()) return value.asText();
        if (value.isArray()) {
            var text = new StringBuilder();
            for (var element : value) {
                if (!text.isEmpty()) text.append(", ");
                text.append(display(element));
            }
            return text.toString();
        }
        return value.isMissingNode() ? "" : value.toString();
    }
}
