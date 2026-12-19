package escoria.dashboard;

import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;

public class OperationInput extends VBox {

    private final TextField text = new TextField();
    private final CheckBox bool = new CheckBox();
    private final Label message = new Label();

    private String type;

    public OperationInput() {
        setSpacing(8);
    }

    public void show(String type) {
        this.type = type;

        getChildren().clear();
        text.clear();
        bool.setSelected(false);

        if (type == null) {
            return;
        }

        switch (type) {
            case "java.lang.Void", "void" -> {
                message.setText("No input required.");
                getChildren().add(message);
            }

            case "java.lang.Boolean", "boolean" ->
                getChildren().add(bool);

            case "java.lang.String",
                 "java.lang.Byte", "byte",
                 "java.lang.Short", "short",
                 "java.lang.Integer", "int",
                 "java.lang.Long", "long",
                 "java.lang.Float", "float",
                 "java.lang.Double", "double" ->
                getChildren().add(text);

            default -> {
                message.setText(
                    "Input control not yet implemented for " + type
                );
                getChildren().add(message);
            }
        }
    }

    // TODO: Consolidate duplicated type enumeration in show() and
    // isSupported() when structured input presentation is designed (PRQ-001).
    public boolean isSupported() {
        if (type == null) {
            return false;
        }

        return switch (type) {
            case "java.lang.Void", "void",
                 "java.lang.Boolean", "boolean",
                 "java.lang.String",
                 "java.lang.Byte", "byte",
                 "java.lang.Short", "short",
                 "java.lang.Integer", "int",
                 "java.lang.Long", "long",
                 "java.lang.Float", "float",
                 "java.lang.Double", "double" -> true;

            default -> false;
        };
    }

    public Object getValue() {
        return switch (type) {
            case "java.lang.Void", "void" -> null;

            case "java.lang.Boolean", "boolean" ->
                bool.isSelected();

            case "java.lang.String" ->
                text.getText();

            case "java.lang.Byte", "byte" ->
                Byte.valueOf(text.getText());

            case "java.lang.Short", "short" ->
                Short.valueOf(text.getText());

            case "java.lang.Integer", "int" ->
                Integer.valueOf(text.getText());

            case "java.lang.Long", "long" ->
                Long.valueOf(text.getText());

            case "java.lang.Float", "float" ->
                Float.valueOf(text.getText());

            case "java.lang.Double", "double" ->
                Double.valueOf(text.getText());

            default ->
                throw new IllegalStateException(type);
        };
    }
}
