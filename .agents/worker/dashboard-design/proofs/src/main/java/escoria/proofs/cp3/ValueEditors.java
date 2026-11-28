package escoria.proofs.cp3;

import escoria.proofs.cp3.SampleInputs.CriteriaSpec;
import escoria.proofs.cp3.SampleInputs.DocumentSpec;
import escoria.proofs.cp3.SampleInputs.SampleInvocationInput;
import escoria.proofs.cp3.SampleInputs.TagEntry;
import javafx.beans.binding.Bindings;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.beans.value.ObservableValue;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.control.TitledPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;

import java.io.File;
import java.math.BigDecimal;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;

public final class ValueEditors {

    private static final Pattern INTERMEDIATE_DECIMAL = Pattern.compile("^-?\\d*(\\.\\d*)?$");
    private static final Pattern COMPLETE_DECIMAL = Pattern.compile("^-?\\d+(\\.\\d+)?$");

    private ValueEditors() {
    }

    public static final class StringEditor implements ValueEditor<String> {
        private final VBox container = new VBox(2);
        private final TextField field = new TextField();
        private final ObjectProperty<String> value = new SimpleObjectProperty<>("");
        private final BooleanProperty valid = new SimpleBooleanProperty(true);
        private final StringProperty error = new SimpleStringProperty("");
        private final boolean requireNonBlank;

        public StringEditor(String initial, boolean requireNonBlank) {
            this.requireNonBlank = requireNonBlank;
            field.textProperty().addListener((obs, o, n) -> {
                String safe = n == null ? "" : n;
                value.set(safe);
                validate(safe);
            });
            setValue(initial == null ? "" : initial);
            container.getChildren().add(field);
        }

        public TextField getTextField() { return field; }

        private void validate(String v) {
            if (requireNonBlank && (v == null || v.isBlank())) {
                valid.set(false);
                error.set("Value must not be blank");
            } else {
                valid.set(true);
                error.set("");
            }
        }

        @Override public Region getNode() { return container; }
        @Override public ObservableValue<String> valueProperty() { return value; }
        @Override public String getValue() { return value.get(); }
        @Override public void setValue(String v) { field.setText(v == null ? "" : v); }
        @Override public ReadOnlyBooleanProperty validProperty() { return valid; }
        @Override public ReadOnlyStringProperty errorProperty() { return error; }
    }

    public static final class IntEditor implements ValueEditor<Integer> {
        private final HBox box = new HBox(6);
        private final TextField field = new TextField();
        private final Label errLabel = new Label();
        private final ObjectProperty<Integer> value = new SimpleObjectProperty<>(0);
        private final BooleanProperty valid = new SimpleBooleanProperty(true);
        private final StringProperty error = new SimpleStringProperty("");

        public IntEditor(int initial) {
            errLabel.setStyle("-fx-text-fill: #b00020; -fx-font-size: 11px;");
            field.setPrefWidth(90);
            field.textProperty().addListener((obs, o, n) -> {
                try {
                    int parsed = Integer.parseInt(n == null ? "" : n.trim());
                    value.set(parsed);
                    valid.set(true);
                    error.set("");
                    errLabel.setText("");
                } catch (NumberFormatException ex) {
                    valid.set(false);
                    error.set("Invalid integer");
                    errLabel.setText("Invalid int");
                }
            });
            setValue(initial);
            box.setAlignment(Pos.CENTER_LEFT);
            box.getChildren().addAll(field, errLabel);
        }

        public TextField getTextField() { return field; }

        @Override public Region getNode() { return box; }
        @Override public ObservableValue<Integer> valueProperty() { return value; }
        @Override public Integer getValue() { return value.get(); }
        @Override public void setValue(Integer v) { field.setText(v == null ? "0" : v.toString()); }
        @Override public ReadOnlyBooleanProperty validProperty() { return valid; }
        @Override public ReadOnlyStringProperty errorProperty() { return error; }
    }

    public static final class BigDecimalEditor implements ValueEditor<BigDecimal> {
        private final VBox container = new VBox(3);
        private final TextField field = new TextField();
        private final Label errLabel = new Label();
        private final TextFormatter<BigDecimal> formatter;
        private final BooleanProperty valid = new SimpleBooleanProperty(true);
        private final StringProperty error = new SimpleStringProperty("");

        public BigDecimalEditor(BigDecimal initial) {
            errLabel.setStyle("-fx-text-fill: #b00020; -fx-font-size: 11px;");
            final BigDecimal[] lastCommitted = { initial != null ? initial : BigDecimal.ZERO };

            StringConverter<BigDecimal> converter = new StringConverter<>() {
                @Override
                public String toString(BigDecimal object) {
                    return object == null ? "" : object.toPlainString();
                }

                @Override
                public BigDecimal fromString(String text) {
                    if (text != null && COMPLETE_DECIMAL.matcher(text.trim()).matches()) {
                        BigDecimal bd = new BigDecimal(text.trim());
                        lastCommitted[0] = bd;
                        return bd;
                    }
                    return lastCommitted[0];
                }
            };

            formatter = new TextFormatter<>(converter, lastCommitted[0], change -> {
                String proposed = change.getControlNewText();
                return INTERMEDIATE_DECIMAL.matcher(proposed).matches() ? change : null;
            });
            field.setTextFormatter(formatter);
            field.textProperty().addListener((obs, o, n) -> {
                if (n != null && COMPLETE_DECIMAL.matcher(n.trim()).matches()) {
                    valid.set(true);
                    error.set("");
                    errLabel.setText("");
                } else {
                    valid.set(false);
                    error.set("Incomplete/invalid decimal: '" + n + "'");
                    errLabel.setText(error.get());
                }
            });

            container.getChildren().addAll(field, errLabel);
        }

        public TextField getTextField() { return field; }
        public TextFormatter<BigDecimal> getTextFormatter() { return formatter; }

        @Override public Region getNode() { return container; }
        @Override public ObservableValue<BigDecimal> valueProperty() { return formatter.valueProperty(); }
        @Override public BigDecimal getValue() { return formatter.getValue(); }
        @Override public void setValue(BigDecimal v) {
            BigDecimal safe = v != null ? v : BigDecimal.ZERO;
            formatter.setValue(safe);
        }
        @Override public ReadOnlyBooleanProperty validProperty() { return valid; }
        @Override public ReadOnlyStringProperty errorProperty() { return error; }
    }

    public static final class PathEditor implements ValueEditor<Path> {
        private final VBox container = new VBox(3);
        private final TextField field = new TextField();
        private final Button browseBtn = new Button("Browse...");
        private final Label errLabel = new Label();
        private final ObjectProperty<Path> value = new SimpleObjectProperty<>();
        private final BooleanProperty valid = new SimpleBooleanProperty(false);
        private final StringProperty error = new SimpleStringProperty("");

        public PathEditor(Path initial) {
            errLabel.setStyle("-fx-text-fill: #b00020; -fx-font-size: 11px;");
            HBox.setHgrow(field, Priority.ALWAYS);
            browseBtn.setOnAction(e -> {
                FileChooser fc = new FileChooser();
                fc.setTitle("Select File");
                File chosen = fc.showOpenDialog(container.getScene() != null ? container.getScene().getWindow() : null);
                if (chosen != null) {
                    field.setText(chosen.getAbsolutePath());
                }
            });

            field.textProperty().addListener((obs, o, n) -> {
                if (n == null || n.isBlank()) {
                    value.set(null);
                    valid.set(false);
                    error.set("Path is required");
                    errLabel.setText(error.get());
                    return;
                }
                try {
                    Path parsed = Path.of(n.trim());
                    value.set(parsed);
                    valid.set(true);
                    error.set("");
                    errLabel.setText("");
                } catch (InvalidPathException ex) {
                    value.set(null);
                    valid.set(false);
                    error.set("Invalid path syntax: " + ex.getReason());
                    errLabel.setText(error.get());
                }
            });
            setValue(initial);
            HBox row = new HBox(6, field, browseBtn);
            row.setAlignment(Pos.CENTER_LEFT);
            container.getChildren().addAll(row, errLabel);
        }

        public TextField getTextField() { return field; }

        @Override public Region getNode() { return container; }
        @Override public ObservableValue<Path> valueProperty() { return value; }
        @Override public Path getValue() { return value.get(); }
        @Override public void setValue(Path v) { field.setText(v == null ? "" : v.toString()); }
        @Override public ReadOnlyBooleanProperty validProperty() { return valid; }
        @Override public ReadOnlyStringProperty errorProperty() { return error; }
    }

    public static final class OptionalEditor<T> implements ValueEditor<Optional<T>> {
        private final HBox box = new HBox(8);
        private final CheckBox presentCheck = new CheckBox("Present");
        private final ValueEditor<T> inner;
        private final ObjectProperty<Optional<T>> value = new SimpleObjectProperty<>(Optional.empty());
        private final BooleanProperty valid = new SimpleBooleanProperty(true);
        private final StringProperty error = new SimpleStringProperty("");

        public OptionalEditor(ValueEditor<T> inner, Optional<T> initial) {
            this.inner = inner;
            inner.getNode().disableProperty().bind(presentCheck.selectedProperty().not());
            HBox.setHgrow(inner.getNode(), Priority.ALWAYS);

            Runnable recompute = () -> {
                if (!presentCheck.isSelected()) {
                    value.set(Optional.empty());
                    valid.set(true);
                    error.set("");
                } else {
                    value.set(Optional.ofNullable(inner.getValue()));
                    valid.set(inner.validProperty().get());
                    error.set(inner.errorProperty().get());
                }
            };

            presentCheck.selectedProperty().addListener((obs, o, n) -> recompute.run());
            inner.valueProperty().addListener((obs, o, n) -> recompute.run());
            inner.validProperty().addListener((obs, o, n) -> recompute.run());
            inner.errorProperty().addListener((obs, o, n) -> recompute.run());

            setValue(initial);
            box.setAlignment(Pos.CENTER_LEFT);
            box.getChildren().addAll(presentCheck, inner.getNode());
        }

        public CheckBox getPresentCheck() { return presentCheck; }
        public ValueEditor<T> getInnerEditor() { return inner; }

        @Override public Region getNode() { return box; }
        @Override public ObservableValue<Optional<T>> valueProperty() { return value; }
        @Override public Optional<T> getValue() { return value.get(); }
        @Override public void setValue(Optional<T> v) {
            if (v != null && v.isPresent()) {
                presentCheck.setSelected(true);
                inner.setValue(v.get());
            } else {
                presentCheck.setSelected(false);
            }
        }
        @Override public ReadOnlyBooleanProperty validProperty() { return valid; }
        @Override public ReadOnlyStringProperty errorProperty() { return error; }
    }

    public static final class ListEditor<T> implements ValueEditor<List<T>> {
        private final VBox root = new VBox(6);
        private final VBox rowsBox = new VBox(4);
        private final List<ValueEditor<T>> rowEditors = new ArrayList<>();
        private final Supplier<ValueEditor<T>> rowFactory;
        private final Supplier<T> defaultSupplier;
        private final ObjectProperty<List<T>> value = new SimpleObjectProperty<>(List.of());
        private final BooleanProperty valid = new SimpleBooleanProperty(true);
        private final StringProperty error = new SimpleStringProperty("");

        public ListEditor(Supplier<ValueEditor<T>> rowFactory, Supplier<T> defaultSupplier, List<T> initial) {
            this.rowFactory = rowFactory;
            this.defaultSupplier = defaultSupplier;

            Button addBtn = new Button("+ Add Item");
            addBtn.setOnAction(e -> addRow(defaultSupplier.get()));
            root.getChildren().addAll(rowsBox, addBtn);
            setValue(initial);
        }

        public void addRow(T initialItem) {
            ValueEditor<T> ed = rowFactory.get();
            ed.setValue(initialItem);
            HBox row = new HBox(6);
            row.setAlignment(Pos.CENTER_LEFT);
            HBox.setHgrow(ed.getNode(), Priority.ALWAYS);
            Button removeBtn = new Button("Remove");
            removeBtn.setOnAction(e -> {
                rowEditors.remove(ed);
                rowsBox.getChildren().remove(row);
                recompute();
            });
            ed.valueProperty().addListener((obs, o, n) -> recompute());
            ed.validProperty().addListener((obs, o, n) -> recompute());

            row.getChildren().addAll(ed.getNode(), removeBtn);
            rowEditors.add(ed);
            rowsBox.getChildren().add(row);
            recompute();
        }

        public void removeRowAt(int index) {
            if (index >= 0 && index < rowEditors.size()) {
                rowEditors.remove(index);
                rowsBox.getChildren().remove(index);
                recompute();
            }
        }

        public int getRowCount() { return rowEditors.size(); }

        private void recompute() {
            List<T> items = new ArrayList<>(rowEditors.size());
            boolean allOk = true;
            String firstErr = "";
            for (ValueEditor<T> ed : rowEditors) {
                items.add(ed.getValue());
                if (!ed.validProperty().get() && allOk) {
                    allOk = false;
                    firstErr = ed.errorProperty().get();
                }
            }
            value.set(List.copyOf(items));
            valid.set(allOk);
            error.set(firstErr);
        }

        @Override public Region getNode() { return root; }
        @Override public ObservableValue<List<T>> valueProperty() { return value; }
        @Override public List<T> getValue() { return value.get(); }
        @Override public void setValue(List<T> v) {
            rowEditors.clear();
            rowsBox.getChildren().clear();
            if (v != null) {
                for (T item : v) {
                    addRow(item);
                }
            }
            recompute();
        }
        @Override public ReadOnlyBooleanProperty validProperty() { return valid; }
        @Override public ReadOnlyStringProperty errorProperty() { return error; }
    }

    public static final class MapStringLongEditor implements ValueEditor<Map<String, Long>> {
        public static final class EntryRow {
            final TextField keyField = new TextField();
            final TextField valField = new TextField();
            final HBox rowNode = new HBox(6);

            EntryRow(String key, long val, Runnable onChange, Runnable onRemove) {
                keyField.setPromptText("Term key");
                keyField.setText(key);
                valField.setPromptText("Weight (long)");
                valField.setText(Long.toString(val));
                valField.setPrefWidth(100);
                HBox.setHgrow(keyField, Priority.ALWAYS);
                Button removeBtn = new Button("Remove");
                removeBtn.setOnAction(e -> onRemove.run());
                keyField.textProperty().addListener((obs, o, n) -> onChange.run());
                valField.textProperty().addListener((obs, o, n) -> onChange.run());
                rowNode.setAlignment(Pos.CENTER_LEFT);
                rowNode.getChildren().addAll(keyField, valField, removeBtn);
            }
        }

        private final VBox root = new VBox(6);
        private final VBox rowsBox = new VBox(4);
        private final Label errLabel = new Label();
        private final List<EntryRow> rows = new ArrayList<>();
        private final ObjectProperty<Map<String, Long>> value = new SimpleObjectProperty<>(Map.of());
        private final BooleanProperty valid = new SimpleBooleanProperty(true);
        private final StringProperty error = new SimpleStringProperty("");

        public MapStringLongEditor(Map<String, Long> initial) {
            errLabel.setStyle("-fx-text-fill: #b00020; -fx-font-size: 11px;");
            Button addBtn = new Button("+ Add Entry");
            addBtn.setOnAction(e -> addEntry("", 1L));
            root.getChildren().addAll(rowsBox, addBtn, errLabel);
            setValue(initial);
        }

        public void addEntry(String key, long val) {
            final EntryRow[] holder = new EntryRow[1];
            holder[0] = new EntryRow(key, val, this::recompute, () -> {
                rows.remove(holder[0]);
                rowsBox.getChildren().remove(holder[0].rowNode);
                recompute();
            });
            rows.add(holder[0]);
            rowsBox.getChildren().add(holder[0].rowNode);
            recompute();
        }

        public List<EntryRow> getRows() { return rows; }

        private void recompute() {
            Map<String, Long> map = new LinkedHashMap<>();
            Set<String> seenKeys = new HashSet<>();
            for (EntryRow r : rows) {
                String k = r.keyField.getText() == null ? "" : r.keyField.getText();
                if (k.isBlank()) {
                    valid.set(false);
                    error.set("Map key must not be blank");
                    errLabel.setText(error.get());
                    return;
                }
                if (!seenKeys.add(k)) {
                    valid.set(false);
                    error.set("Duplicate key: '" + k + "'");
                    errLabel.setText(error.get());
                    return;
                }
                long parsedVal;
                try {
                    parsedVal = Long.parseLong(r.valField.getText().trim());
                } catch (NumberFormatException ex) {
                    valid.set(false);
                    error.set("Invalid long value for key '" + k + "'");
                    errLabel.setText(error.get());
                    return;
                }
                map.put(k, parsedVal);
            }
            value.set(Map.copyOf(map));
            valid.set(true);
            error.set("");
            errLabel.setText("");
        }

        @Override public Region getNode() { return root; }
        @Override public ObservableValue<Map<String, Long>> valueProperty() { return value; }
        @Override public Map<String, Long> getValue() { return value.get(); }
        @Override public void setValue(Map<String, Long> v) {
            rows.clear();
            rowsBox.getChildren().clear();
            if (v != null) {
                v.forEach(this::addEntry);
            }
            recompute();
        }
        @Override public ReadOnlyBooleanProperty validProperty() { return valid; }
        @Override public ReadOnlyStringProperty errorProperty() { return error; }
    }

    public static final class TagEntryEditor implements ValueEditor<TagEntry> {
        private final HBox box = new HBox(8);
        private final StringEditor tagEditor;
        private final IntEditor priorityEditor;
        private final ObjectProperty<TagEntry> value = new SimpleObjectProperty<>();
        private final BooleanProperty valid = new SimpleBooleanProperty(true);
        private final StringProperty error = new SimpleStringProperty("");

        public TagEntryEditor(TagEntry initial) {
            TagEntry safe = initial != null ? initial : new TagEntry("tag", 1);
            this.tagEditor = new StringEditor(safe.tag(), true);
            this.priorityEditor = new IntEditor(safe.priority());
            HBox.setHgrow(tagEditor.getNode(), Priority.ALWAYS);

            Runnable recompute = () -> {
                value.set(new TagEntry(tagEditor.getValue(), priorityEditor.getValue()));
                boolean ok = tagEditor.validProperty().get() && priorityEditor.validProperty().get();
                valid.set(ok);
                error.set(ok ? "" : (!tagEditor.validProperty().get()
                        ? tagEditor.errorProperty().get()
                        : priorityEditor.errorProperty().get()));
            };
            tagEditor.valueProperty().addListener((obs, o, n) -> recompute.run());
            tagEditor.validProperty().addListener((obs, o, n) -> recompute.run());
            priorityEditor.valueProperty().addListener((obs, o, n) -> recompute.run());
            priorityEditor.validProperty().addListener((obs, o, n) -> recompute.run());
            recompute.run();

            box.setAlignment(Pos.CENTER_LEFT);
            box.getChildren().addAll(new Label("Tag:"), tagEditor.getNode(), new Label("Priority:"), priorityEditor.getNode());
        }

        @Override public Region getNode() { return box; }
        @Override public ObservableValue<TagEntry> valueProperty() { return value; }
        @Override public TagEntry getValue() { return value.get(); }
        @Override public void setValue(TagEntry v) {
            TagEntry safe = v != null ? v : new TagEntry("", 1);
            tagEditor.setValue(safe.tag());
            priorityEditor.setValue(safe.priority());
        }
        @Override public ReadOnlyBooleanProperty validProperty() { return valid; }
        @Override public ReadOnlyStringProperty errorProperty() { return error; }
    }

    public static final class SampleInvocationInputEditor implements ValueEditor<SampleInvocationInput> {
        private final VBox root = new VBox(10);
        private final PathEditor pathEditor;
        private final OptionalEditor<String> encodingEditor;
        private final BigDecimalEditor thresholdEditor;
        private final MapStringLongEditor weightsEditor;
        private final ListEditor<TagEntry> entriesEditor;
        private final ObjectProperty<SampleInvocationInput> value = new SimpleObjectProperty<>();
        private final BooleanProperty valid = new SimpleBooleanProperty(true);
        private final StringProperty error = new SimpleStringProperty("");

        public SampleInvocationInputEditor(SampleInvocationInput initial) {
            pathEditor = new PathEditor(initial.document().sourcePath());
            encodingEditor = new OptionalEditor<>(
                    new StringEditor("", false),
                    initial.document().encodingHint()
            );
            thresholdEditor = new BigDecimalEditor(initial.criteria().threshold());
            weightsEditor = new MapStringLongEditor(initial.criteria().termWeights());
            entriesEditor = new ListEditor<>(
                    () -> new TagEntryEditor(new TagEntry("new-tag", 1)),
                    () -> new TagEntry("new-tag", 1),
                    initial.entries()
            );

            GridPane docGrid = new GridPane();
            docGrid.setHgap(8);
            docGrid.setVgap(8);
            docGrid.setPadding(new Insets(6));
            docGrid.add(new Label("sourcePath (Path):"), 0, 0);
            docGrid.add(pathEditor.getNode(), 1, 0);
            docGrid.add(new Label("encodingHint (Optional<String>):"), 0, 1);
            docGrid.add(encodingEditor.getNode(), 1, 1);
            GridPane.setHgrow(pathEditor.getNode(), Priority.ALWAYS);
            GridPane.setHgrow(encodingEditor.getNode(), Priority.ALWAYS);

            GridPane critGrid = new GridPane();
            critGrid.setHgap(8);
            critGrid.setVgap(8);
            critGrid.setPadding(new Insets(6));
            critGrid.add(new Label("threshold (BigDecimal):"), 0, 0);
            critGrid.add(thresholdEditor.getNode(), 1, 0);
            critGrid.add(new Label("termWeights (Map<String, Long>):"), 0, 1);
            critGrid.add(weightsEditor.getNode(), 1, 1);
            GridPane.setHgrow(thresholdEditor.getNode(), Priority.ALWAYS);
            GridPane.setHgrow(weightsEditor.getNode(), Priority.ALWAYS);

            TitledPane docPane = new TitledPane("document : DocumentSpec", docGrid);
            TitledPane critPane = new TitledPane("criteria : CriteriaSpec", critGrid);
            TitledPane entriesPane = new TitledPane("entries : List<TagEntry>", entriesEditor.getNode());
            docPane.setCollapsible(true);
            critPane.setCollapsible(true);
            entriesPane.setCollapsible(true);

            root.setPadding(new Insets(8));
            root.getChildren().addAll(docPane, critPane, entriesPane);

            Runnable recompute = () -> {
                DocumentSpec doc = new DocumentSpec(pathEditor.getValue(), encodingEditor.getValue());
                CriteriaSpec crit = new CriteriaSpec(thresholdEditor.getValue(), weightsEditor.getValue());
                value.set(new SampleInvocationInput(doc, crit, entriesEditor.getValue()));

                List<ValueEditor<?>> children = List.of(
                        pathEditor, encodingEditor, thresholdEditor, weightsEditor, entriesEditor
                );
                boolean ok = true;
                String err = "";
                for (ValueEditor<?> c : children) {
                    if (!c.validProperty().get()) {
                        ok = false;
                        err = c.errorProperty().get();
                        break;
                    }
                }
                valid.set(ok);
                error.set(err);
            };

            pathEditor.valueProperty().addListener((o, a, b) -> recompute.run());
            pathEditor.validProperty().addListener((o, a, b) -> recompute.run());
            encodingEditor.valueProperty().addListener((o, a, b) -> recompute.run());
            encodingEditor.validProperty().addListener((o, a, b) -> recompute.run());
            thresholdEditor.valueProperty().addListener((o, a, b) -> recompute.run());
            thresholdEditor.validProperty().addListener((o, a, b) -> recompute.run());
            weightsEditor.valueProperty().addListener((o, a, b) -> recompute.run());
            weightsEditor.validProperty().addListener((o, a, b) -> recompute.run());
            entriesEditor.valueProperty().addListener((o, a, b) -> recompute.run());
            entriesEditor.validProperty().addListener((o, a, b) -> recompute.run());
            recompute.run();
        }

        public PathEditor getPathEditor() { return pathEditor; }
        public OptionalEditor<String> getEncodingEditor() { return encodingEditor; }
        public BigDecimalEditor getThresholdEditor() { return thresholdEditor; }
        public MapStringLongEditor getWeightsEditor() { return weightsEditor; }
        public ListEditor<TagEntry> getEntriesEditor() { return entriesEditor; }

        @Override public Region getNode() { return root; }
        @Override public ObservableValue<SampleInvocationInput> valueProperty() { return value; }
        @Override public SampleInvocationInput getValue() { return value.get(); }
        @Override public void setValue(SampleInvocationInput v) {
            if (v == null) return;
            pathEditor.setValue(v.document().sourcePath());
            encodingEditor.setValue(v.document().encodingHint());
            thresholdEditor.setValue(v.criteria().threshold());
            weightsEditor.setValue(v.criteria().termWeights());
            entriesEditor.setValue(v.entries());
        }
        @Override public ReadOnlyBooleanProperty validProperty() { return valid; }
        @Override public ReadOnlyStringProperty errorProperty() { return error; }
    }
}
