package escoria.dashboard;

import escoria.protocol.TypeDTO;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.file.Path;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.TextArea;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import tools.jackson.databind.JsonNode;

public class OperationInput extends VBox {

    private TypeDTO type;

    private TextInputControl text;
    private String restoredText;
    private CheckBox checkbox;
    private ComboBox<String> enumeration;
    private VBox collectionElements;

    private final List<OperationInput> children =
        new ArrayList<>();

    public OperationInput() {
        setSpacing(6);
    }

    public void show(TypeDTO type) {
        this.type = type;

        getChildren().clear();
        children.clear();

        text = null;
        restoredText = null;
        checkbox = null;
        enumeration = null;
        collectionElements = null;

        if (type == null) {
            return;
        }

        if (type.fields() != null) {
            showRecord();
        } else if (type.elementType() != null) {
            showCollection();
        } else if (type.enumValues() != null) {
            showEnumeration();
        } else {
            showScalar();
        }
    }

    private void showRecord() {
        for (var field : type.fields()) {
            var input = new OperationInput();
            input.show(field.type());

            children.add(input);

            var component = new VBox(4);
            component.getChildren().add(new Label(field.name()));
            if (field.description() != null && !field.description().isBlank()) {
                var hint = new Label(field.description());
                hint.setWrapText(true);
                hint.setStyle("-fx-opacity: 0.75; -fx-font-size: 0.9em;");
                component.getChildren().add(hint);
            }
            component.getChildren().add(input);

            component.setPadding(new Insets(0, 0, 0, 8));

            getChildren().add(component);
        }
    }

    private void showCollection() {
        collectionElements = new VBox(6);

        var add = new Button("Add element");
        add.setOnAction(event -> addCollectionElement());

        getChildren().addAll(collectionElements, add);
    }

    private OperationInput addCollectionElement() {
        var input = new OperationInput();
        input.show(type.elementType());

        var remove = new Button("Remove");
        var row = new HBox(6, input, remove);

        HBox.setHgrow(input, Priority.ALWAYS);

        children.add(input);
        collectionElements.getChildren().add(row);

        remove.setOnAction(action -> {
            children.remove(input);
            collectionElements.getChildren().remove(row);
        });
        return input;
    }

    private void showEnumeration() {
        enumeration = new ComboBox<>();
        enumeration.getItems().setAll(type.enumValues());
        enumeration.setPromptText("Select value");

        getChildren().add(enumeration);
    }

    private void showScalar() {
        switch (type.name()) {
            case "void", "java.lang.Void" ->
                getChildren().add(new Label("No input"));

            case "boolean", "java.lang.Boolean" -> {
                checkbox = new CheckBox();
                getChildren().add(checkbox);
            }

            default -> {
                if (isSupported()) {
                    if ("java.lang.String".equals(type.name())) {
                        var area = new TextArea();
                        area.setPrefRowCount(2);
                        area.setWrapText(true);
                        area.textProperty().addListener((o, previous, current) -> restoredText = null);
                        text = area;
                    } else {
                        text = new TextField();
                    }
                    text.setPromptText(isBoxedNumber(type.name()) ? "Leave blank for no value" : type.name());
                    if ("java.nio.file.Path".equals(type.name())) {
                        var choose = new Button("Choose file…");
                        choose.setOnAction(event -> {
                            var file = new FileChooser().showOpenDialog(getScene().getWindow());
                            if (file != null) text.setText(file.getAbsolutePath());
                        });
                        HBox.setHgrow(text, Priority.ALWAYS);
                        getChildren().add(new HBox(6, text, choose));
                    } else {
                        getChildren().add(text);
                    }
                } else {
                    getChildren().add(new Label(
                        "Unsupported input type: " + type.name()
                    ));
                }
            }
        }
    }

    /** Captures the current raw form state so compatible Operations can reuse it. */
    public Object captureDraft() {
        if (type == null) {
            return null;
        }
        if (type.fields() != null) {
            var values = new LinkedHashMap<String, Object>();
            for (int i = 0; i < children.size() && i < type.fields().size(); i++) {
                values.put(type.fields().get(i).name(), children.get(i).captureDraft());
            }
            return values;
        }
        if (type.elementType() != null) {
            var values = new ArrayList<Object>(children.size());
            for (var child : children) {
                values.add(child.captureDraft());
            }
            return values;
        }
        if (type.enumValues() != null) {
            return enumeration == null ? null : enumeration.getValue();
        }
        if (checkbox != null) {
            return checkbox.isSelected();
        }
        if (text != null) {
            return enteredText();
        }
        return null;
    }

    /** Restores a previously captured form state when compatible with the current type. */
    public void restoreDraft(Object draft) {
        if (type == null || draft == null) {
            return;
        }
        if (type.fields() != null && draft instanceof Map<?, ?> values) {
            for (int i = 0; i < children.size() && i < type.fields().size(); i++) {
                var field = type.fields().get(i);
                if (values.containsKey(field.name())) {
                    children.get(i).restoreDraft(values.get(field.name()));
                }
            }
            return;
        }
        if (type.elementType() != null && collectionElements != null && draft instanceof List<?> values) {
            children.clear();
            collectionElements.getChildren().clear();
            for (var element : values) {
                addCollectionElement().restoreDraft(element);
            }
            return;
        }
        if (type.enumValues() != null && enumeration != null && draft instanceof String value) {
            if (enumeration.getItems().contains(value)) {
                enumeration.setValue(value);
            }
            return;
        }
        if (checkbox != null && draft instanceof Boolean value) {
            checkbox.setSelected(value);
            return;
        }
        if (text != null && draft instanceof String value) {
            text.setText(value);
            if ("java.lang.String".equals(type.name())) {
                // JavaFX can strip control characters from text displayed in the editor.
                // Preserve the supplied text exactly until the owner edits it.
                restoredText = value;
            }
        }
    }

    public boolean isSupported() {
        return isSupported(type);
    }

    /**
     * Converts a recorded or pasted JSON value to a form draft without changing a live form.
     * Retain the current draft when a historic contract and the currently discovered one differ.
     */
    static Object recordedDraft(TypeDTO type, JsonNode value) {
        if (!isSupported(type)) throw new IllegalArgumentException("This input cannot be edited in Playground.");
        if (value == null || value.isNull()) {
            if ("void".equals(type.name()) || "java.lang.Void".equals(type.name())) return null;
            if (isBoxedNumber(type.name())) return "";
            throw new IllegalArgumentException("No value was recorded for " + type.name() + ".");
        }
        if (type.fields() != null) {
            if (!value.isObject() || value.size() != type.fields().size()) throw incompatible(type);
            var draft = new LinkedHashMap<String, Object>();
            for (var field : type.fields()) {
                if (!value.has(field.name())) throw incompatible(type);
                try {
                    draft.put(field.name(), recordedDraft(field.type(), value.get(field.name())));
                } catch (IllegalArgumentException failure) {
                    throw new IllegalArgumentException(field.name() + ": " + failure.getMessage(), failure);
                }
            }
            return draft;
        }
        if (type.elementType() != null) {
            if (!value.isArray()) throw incompatible(type);
            var draft = new ArrayList<>();
            for (var item : value) {
                draft.add(recordedDraft(type.elementType(), item));
            }
            return draft;
        }
        if (type.enumValues() != null) {
            if (!value.isString() || !type.enumValues().contains(value.asString())) throw incompatible(type);
            return value.asString();
        }
        if ("boolean".equals(type.name()) || "java.lang.Boolean".equals(type.name())) {
            if (!value.isBoolean()) throw incompatible(type);
            return value.asBoolean();
        }
        if (!value.isString() && !value.isNumber()) throw incompatible(type);
        if (("java.lang.String".equals(type.name()) || "java.nio.file.Path".equals(type.name()))
            && !value.isString()) throw incompatible(type);
        String text = value.isString() ? value.asString() : value.toString();
        parseTextValue(type.name(), text);
        return text;
    }

    private static IllegalArgumentException incompatible(TypeDTO type) {
        return new IllegalArgumentException("Value does not fit " + ClassNames.display(type.name()) + ".");
    }

    private static boolean isSupported(TypeDTO type) {
        if (type == null) {
            return false;
        }

        if (type.fields() != null) {
            return type.fields().stream()
                .allMatch(field -> isSupported(field.type()));
        }

        if (type.elementType() != null) {
            return isSupported(type.elementType());
        }

        if (type.enumValues() != null) {
            return true;
        }

        return switch (type.name()) {
            case "void", "java.lang.Void",
                 "boolean", "java.lang.Boolean",
                 "byte", "java.lang.Byte",
                 "short", "java.lang.Short",
                 "int", "java.lang.Integer",
                 "long", "java.lang.Long",
                 "float", "java.lang.Float",
                 "double", "java.lang.Double",
                 "char", "java.lang.Character",
                 "java.lang.String",
                 "java.math.BigInteger",
                 "java.math.BigDecimal",
                 "java.nio.file.Path",
                 "java.time.Instant",
                 "java.util.UUID" -> true;

            default -> false;
        };
    }

    public Object getValue() {
        if (!isSupported()) {
            throw new IllegalArgumentException(
                "Unsupported input type."
            );
        }

        if (type.fields() != null) {
            return getRecordValue();
        }

        if (type.elementType() != null) {
            return getCollectionValue();
        }

        if (type.enumValues() != null) {
            var value = enumeration.getValue();

            if (value == null) {
                throw new IllegalArgumentException(
                    "Select a value for " + type.name()
                );
            }

            return value;
        }

        return getScalarValue();
    }

    private Object getRecordValue() {
        var values = new LinkedHashMap<String, Object>();

        for (int i = 0; i < children.size(); i++) {
            var field = type.fields().get(i);

            try {
                values.put(
                    field.name(),
                    children.get(i).getValue()
                );
            } catch (IllegalArgumentException failure) {
                throw new IllegalArgumentException(
                    field.name() + ": " + failure.getMessage(),
                    failure
                );
            }
        }

        return values;
    }

    private Object getCollectionValue() {
        var values = new ArrayList<Object>();

        for (int i = 0; i < children.size(); i++) {
            try {
                values.add(children.get(i).getValue());
            } catch (IllegalArgumentException failure) {
                throw new IllegalArgumentException(
                    "Element " + (i + 1) + ": "
                        + failure.getMessage(),
                    failure
                );
            }
        }

        return values;
    }

    private Object getScalarValue() {
        return switch (type.name()) {
            case "void", "java.lang.Void" -> null;

            case "boolean", "java.lang.Boolean" ->
                checkbox.isSelected();

            default -> parseTextValue(type.name(), enteredText());
        };
    }

    private String enteredText() {
        return restoredText == null ? text.getText() : restoredText;
    }

    private static Object parseTextValue(String typeName, String value) {
        if (value.isBlank() && isBoxedNumber(typeName)) {
            return null;
        }

        return switch (typeName) {
            case "java.lang.String" -> value;

            case "byte", "java.lang.Byte" ->
                Byte.valueOf(value);

            case "short", "java.lang.Short" ->
                Short.valueOf(value);

            case "int", "java.lang.Integer" ->
                Integer.valueOf(value);

            case "long", "java.lang.Long" ->
                Long.valueOf(value);

            case "float", "java.lang.Float" ->
                Float.valueOf(value);

            case "double", "java.lang.Double" ->
                Double.valueOf(value);

            case "java.math.BigInteger" ->
                new BigInteger(value);

            case "java.math.BigDecimal" ->
                new BigDecimal(value);

            case "java.util.UUID" ->
                UUID.fromString(value).toString();

            case "java.nio.file.Path" ->
                Path.of(value).toString();

            case "java.time.Instant" -> {
                try {
                    yield Instant.parse(value).toString();
                } catch (DateTimeParseException failure) {
                    throw new IllegalArgumentException(
                        "Expected ISO-8601 instant (e.g. 2026-12-19T12:00:00Z).",
                        failure
                    );
                }
            }

            case "char", "java.lang.Character" -> {
                if (value.length() != 1) {
                    throw new IllegalArgumentException(
                        "Expected one character."
                    );
                }

                yield value;
            }

            default -> throw new IllegalArgumentException(
                "Unsupported input type: " + typeName
            );
        };
    }

    private static boolean isBoxedNumber(String typeName) {
        return switch (typeName) {
            case "java.lang.Byte", "java.lang.Short", "java.lang.Integer",
                 "java.lang.Long", "java.lang.Float", "java.lang.Double" -> true;
            default -> false;
        };
    }
}
