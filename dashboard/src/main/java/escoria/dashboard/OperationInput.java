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
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

public class OperationInput extends VBox {

    private TypeDTO type;

    private TextField text;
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
                    text = new TextField();
                    text.setPromptText(isBoxedNumber() ? "Leave blank for no value" : type.name());
                    getChildren().add(text);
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
            return text.getText();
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
        }
    }

    public boolean isSupported() {
        return isSupported(type);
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

            default -> parseTextValue(text.getText());
        };
    }

    private Object parseTextValue(String value) {
        if (value.isBlank() && isBoxedNumber()) {
            return null;
        }

        return switch (type.name()) {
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
                "Unsupported input type: " + type.name()
            );
        };
    }

    private boolean isBoxedNumber() {
        return switch (type.name()) {
            case "java.lang.Byte", "java.lang.Short", "java.lang.Integer",
                 "java.lang.Long", "java.lang.Float", "java.lang.Double" -> true;
            default -> false;
        };
    }
}
