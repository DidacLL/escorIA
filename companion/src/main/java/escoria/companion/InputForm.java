package escoria.companion;

import escoria.protocol.TypeDTO;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Supplier;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

/** Small input editor driven by the Operation's ordinary Java contract. */
final class InputForm extends VBox {
    private Supplier<Object> value = () -> null;

    InputForm(TypeDTO type) {
        super(5);
        if (type == null) {
            getChildren().add(new Label("Input unavailable"));
            value = () -> { throw new IllegalArgumentException("Input unavailable"); };
        } else if (type.fields() != null) {
            var children = new ArrayList<InputForm>();
            for (var field : type.fields()) {
                var label = new Label(field.name());
                if (field.description() != null && !field.description().isBlank()) {
                    label.setTooltip(new javafx.scene.control.Tooltip(field.description()));
                }
                var child = new InputForm(field.type());
                children.add(child);
                getChildren().addAll(label, child);
            }
            value = () -> {
                var fields = new LinkedHashMap<String, Object>();
                for (int i = 0; i < children.size(); i++) {
                    fields.put(type.fields().get(i).name(), children.get(i).getValue());
                }
                return fields;
            };
        } else if (type.elementType() != null) {
            var children = new ArrayList<InputForm>();
            var entries = new VBox(4);
            var add = new Button("Add item");
            add.setOnAction(event -> {
                var child = new InputForm(type.elementType());
                var remove = new Button("Remove");
                var row = new HBox(4, child, remove);
                children.add(child);
                entries.getChildren().add(row);
                remove.setOnAction(e -> { children.remove(child); entries.getChildren().remove(row); });
            });
            getChildren().addAll(entries, add);
            value = () -> children.stream().map(InputForm::getValue).toList();
        } else if (type.enumValues() != null) {
            var choices = new ComboBox<String>();
            choices.getItems().setAll(type.enumValues());
            choices.setPromptText("Choose");
            getChildren().add(choices);
            value = () -> choices.getValue();
        } else if (type.name().equals("void") || type.name().equals("java.lang.Void")) {
            getChildren().add(new Label("No input needed"));
        } else if (type.name().equals("boolean") || type.name().equals("java.lang.Boolean")) {
            var check = new CheckBox();
            getChildren().add(check);
            value = check::isSelected;
        } else {
            var text = new TextField();
            text.setMaxWidth(Double.MAX_VALUE);
            getChildren().add(text);
            value = () -> parse(type.name(), text.getText());
        }
    }

    Object getValue() { return value.get(); }

    private static Object parse(String type, String value) {
        return switch (type) {
            case "byte", "java.lang.Byte" -> Byte.valueOf(value);
            case "short", "java.lang.Short" -> Short.valueOf(value);
            case "int", "java.lang.Integer" -> Integer.valueOf(value);
            case "long", "java.lang.Long" -> Long.valueOf(value);
            case "float", "java.lang.Float" -> Float.valueOf(value);
            case "double", "java.lang.Double" -> Double.valueOf(value);
            case "java.math.BigDecimal" -> new java.math.BigDecimal(value);
            case "java.math.BigInteger" -> new java.math.BigInteger(value);
            case "java.lang.String", "java.nio.file.Path", "java.util.UUID", "java.time.Instant" -> value;
            case "char", "java.lang.Character" -> {
                if (value.length() != 1) throw new IllegalArgumentException("Enter one character");
                yield value;
            }
            default -> throw new IllegalArgumentException("Unsupported input type: " + type);
        };
    }
}
