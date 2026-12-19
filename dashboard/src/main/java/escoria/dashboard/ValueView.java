package escoria.dashboard;

import tools.jackson.databind.JsonNode;

import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;

public class ValueView extends TreeView<String> {

    private JsonNode value;

    public ValueView() {
        setShowRoot(false);
        setPrefHeight(160);
    }

    public void show(JsonNode value) {
        if (java.util.Objects.equals(this.value, value)) {
            return;
        }

        this.value = value;

        var root = new TreeItem<String>();

        if (value != null) {
            if (value.isObject() || value.isArray()) {
                populate(root, value);
            } else {
                root.getChildren().add(
                    new TreeItem<>(scalar(value))
                );
            }
        }

        root.setExpanded(true);
        setRoot(root);
    }

    private void populate(
        TreeItem<String> parent,
        JsonNode value
    ) {
        if (value.isObject()) {
            for (var field : value.properties()) {
                parent.getChildren().add(
                    item(field.getKey(), field.getValue())
                );
            }
        } else if (value.isArray()) {
            for (int i = 0; i < value.size(); i++) {
                parent.getChildren().add(
                    item("[" + i + "]", value.get(i))
                );
            }
        }
    }

    private TreeItem<String> item(
        String name,
        JsonNode value
    ) {
        if (value.isObject() || value.isArray()) {
            var item = new TreeItem<>(
                name + (value.isArray()
                    ? " [" + value.size() + "]"
                    : " {" + value.size() + "}")
            );

            populate(item, value);
            return item;
        }

        return new TreeItem<>(
            name + ": " + scalar(value)
        );
    }

    private String scalar(JsonNode value) {
        return value.isTextual()
            ? value.asString()
            : value.toString();
    }
}
