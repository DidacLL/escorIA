package escoria.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import static escoria.dashboard.ConfigurationView.JSON;
import static escoria.dashboard.ConfigurationView.message;
import static escoria.dashboard.ConfigurationView.text;

final class InformationView extends VBox {
    private final DashboardSession session;
    private final DashboardPreferences preferences;
    private final Consumer<String> openCallable;
    private final LinkedHashSet<String> settingsPaths = new LinkedHashSet<>();
    private final TextField path = new TextField();
    private final ListView<String> paths = new ListView<>();
    private final Label status = message("");
    private final TextArea preview = new TextArea();
    private final VBox structured = new VBox(8);
    private final ComboBox<String> charset = new ComboBox<>();
    private final Button read = new Button("Preview text");
    private final Button open = new Button("Open in default app");
    private long previewVersion;

    InformationView(DashboardSession session, DashboardPreferences preferences, Consumer<String> openCallable) {
        this.session = session;
        this.preferences = preferences;
        this.openCallable = openCallable;
        setPadding(new Insets(12));
        setSpacing(8);
        paths.setPrefHeight(145);
        paths.getSelectionModel().selectedItemProperty().addListener((observable, before, selected) -> {
            if (selected != null) path.setText(selected);
        });
        path.setPromptText("Absolute file or folder path");
        path.setAccessibleText("Retained information path");
        path.textProperty().addListener((observable, before, selected) -> {
            previewVersion++;
            status.setText("");
            preview.clear();
            structured.getChildren().clear();
            updateActions();
        });
        Button pickFile = new Button("Pick file…");
        pickFile.setOnAction(event -> {
            var chooser = new FileChooser();
            chooser.setTitle("Choose a retained file");
            var file = chooser.showOpenDialog(getScene().getWindow());
            if (file != null) path.setText(file.getAbsolutePath());
        });
        Button pickFolder = new Button("Pick folder…");
        pickFolder.setOnAction(event -> {
            var chooser = new DirectoryChooser();
            chooser.setTitle("Choose a retained folder");
            var file = chooser.showDialog(getScene().getWindow());
            if (file != null) path.setText(file.getAbsolutePath());
        });
        var pathRow = new HBox(8, path, pickFile, pickFolder);
        HBox.setHgrow(path, Priority.ALWAYS);

        Button add = new Button("Bookmark");
        add.setOnAction(event -> bookmark(path.getText()));
        Button remove = new Button("Remove bookmark");
        remove.setOnAction(event -> modifyBookmark(path.getText(), false));
        Button copyPath = new Button("Copy path");
        copyPath.setOnAction(event -> {
            var content = new ClipboardContent();
            content.putString(path.getText());
            Clipboard.getSystemClipboard().setContent(content);
        });

        charset.getItems().setAll(Charset.availableCharsets().keySet());
        charset.setValue("UTF-8");
        charset.setEditable(true);
        var charsetLabel = new Label("Charset");
        charsetLabel.setLabelFor(charset);
        read.setOnAction(event -> preview());
        open.setOnAction(event -> open());
        session.connectedProperty().addListener((observable, before, connected) -> updateActions());
        preview.setEditable(false);
        preview.setWrapText(false);
        preview.setPrefRowCount(12);
        preview.setAccessibleText("Retained file preview");

        getChildren().addAll(new Label("Retained files and folders"), paths, pathRow,
                new HBox(8, add, remove, copyPath), new HBox(8, charsetLabel, charset, read, open),
                status, preview, structured);
        refresh();
    }

    void includeSettings(Collection<JsonNode> effective, Collection<JsonNode> saved) {
        settingsPaths.clear();
        effective.forEach(this::collectPaths);
        saved.forEach(this::collectPaths);
        refresh();
    }

    void refresh() {
        var items = new LinkedHashSet<>(preferences.bookmarks());
        items.addAll(settingsPaths);
        if (!paths.getItems().equals(List.copyOf(items))) {
            String selected = paths.getSelectionModel().getSelectedItem();
            paths.getItems().setAll(items);
            if (items.contains(selected)) paths.getSelectionModel().select(selected);
        }
        updateActions();
    }

    void bookmark(String value) {
        path.setText(value);
        modifyBookmark(value, true);
    }

    private void modifyBookmark(String value, boolean add) {
        try {
            if (!Path.of(value).isAbsolute()) throw new IllegalArgumentException("Enter an absolute file or folder path.");
            if (add) preferences.addBookmark(value);
            else preferences.removeBookmark(value);
            refresh();
            if (add) paths.getSelectionModel().select(value);
            status.setText(add ? "Path bookmarked." : "Bookmark removed.");
        } catch (IOException | IllegalArgumentException problem) {
            status.setText(problem.getMessage());
        }
    }

    private void updateActions() {
        boolean connected = session.connectedProperty().get() && !path.getText().isBlank();
        toggle(read, "files.read-text", connected);
        toggle(open, "computer.file.open", connected);
    }

    private void toggle(Button button, String operation, boolean enabled) {
        for (JsonNode candidate : session.catalog().path("operations")) {
            if (operation.equals(text(candidate, "operationId"))) {
                button.setDisable(!enabled || !candidate.path("available").asBoolean());
                String reason = text(candidate, "reason");
                button.setTooltip(reason.isBlank() ? null : new javafx.scene.control.Tooltip(reason));
                return;
            }
        }
        button.setDisable(true);
        button.setTooltip(new javafx.scene.control.Tooltip("The connected core does not offer " + operation + "."));
    }

    private void preview() {
        long version = ++previewVersion;
        String file = path.getText();
        status.setText("Reading " + file);
        session.invoke("files.read-text", JSON.createObjectNode().put("path", file)
                .put("charset", charset.getEditor().getText()), inspection -> {
            if (version != previewVersion) return;
            JsonNode call = rootCall(inspection);
            if (call.has("exception")) {
                status.setText(text(call.path("exception"), "message"));
                return;
            }
            JsonNode result = call.path("result");
            if (!result.isTextual()) {
                status.setText("A text result was not recorded.");
                return;
            }
            preview.setText(result.textValue());
            status.setText("Read " + file);
            showStructured(file, result.textValue());
        }, error -> {
            if (version == previewVersion) status.setText(error);
        });
    }

    private void open() {
        String file = path.getText();
        status.setText("Requesting open for " + file);
        session.invoke("computer.file.open", JSON.getNodeFactory().textNode(file), inspection -> {
            if (!file.equals(path.getText())) return;
            JsonNode call = rootCall(inspection);
            if (call.has("exception")) status.setText(text(call.path("exception"), "message"));
            else if (call.has("result")) status.setText("Open requested for " + file);
            else status.setText("An open outcome was not recorded.");
        }, status::setText);
    }

    private static JsonNode rootCall(JsonNode inspection) {
        for (JsonNode call : inspection.path("calls")) {
            if (!call.hasNonNull("parentCallId")) return call;
        }
        return JSON.missingNode();
    }

    private void collectPaths(JsonNode value) {
        if (value.isContainerNode()) value.forEach(this::collectPaths);
        if (value.isTextual()) {
            try {
                if (Path.of(value.textValue()).isAbsolute()) settingsPaths.add(value.textValue());
            } catch (InvalidPathException ignored) {
                // A settings string may be a label or another non-path value.
            }
        }
    }

    private void showStructured(String file, String source) {
        structured.getChildren().clear();
        try {
            String lower = file.toLowerCase(Locale.ROOT);
            if (lower.endsWith(".jsonl")) {
                var values = new ArrayList<JsonNode>();
                for (String line : source.lines().filter(line -> !line.isBlank()).toList()) {
                    values.add(JSON.readTree(line));
                }
                structured(values);
            } else if (lower.endsWith(".json")) {
                JsonNode artifact = JSON.readTree(source);
                if (artifact.isArray()) {
                    var values = new ArrayList<JsonNode>();
                    artifact.forEach(values::add);
                    structured(values);
                } else {
                    structured(List.of(artifact));
                }
            }
        } catch (IOException ignored) {
            // The read-only text preview still shows the recorded contents.
        }
    }

    private void structured(List<JsonNode> values) {
        if (values.isEmpty()) return;
        JsonNode first = values.getFirst();
        if (values.size() == 1 && first.path("labels").isArray()) {
            var labels = new ArrayList<JsonNode>();
            first.path("labels").forEach(labels::add);
            table(labels, columns("Label", "label", "Documents", "documentCount", "Term counts", "termCounts"));
            regeneration("classify.nb.fit", "Fit a model");
        } else if (first.has("sum") && first.has("count")) {
            table(values, columns("Count", "count", "Sum", "sum"));
            regeneration("estimate.mean.update", "Update mean state");
        } else if (first.has("role") && first.path("values").isArray()) {
            table(values, columns("Role", "role", "Vector dimensions", "values.size"));
            regeneration("represent.e5", "Encode text");
        } else if (first.path("terms").isArray()) {
            table(values, columns("Terms", "terms"));
            regeneration("represent.lexical", "Represent text");
        } else if (first.has("text") && first.has("label")) {
            table(values, columns("Text", "text", "Label", "label"));
        }
    }

    private static LinkedHashMap<String, String> columns(String... labelsAndFields) {
        var columns = new LinkedHashMap<String, String>();
        for (int i = 0; i < labelsAndFields.length; i += 2) columns.put(labelsAndFields[i], labelsAndFields[i + 1]);
        return columns;
    }

    private void table(List<JsonNode> rows, LinkedHashMap<String, String> fields) {
        var table = new TableView<>(FXCollections.observableArrayList(rows));
        fields.forEach((label, key) -> {
            var column = new TableColumn<JsonNode, String>(label);
            column.setCellValueFactory(row -> {
                JsonNode value = row.getValue().path(key);
                String display = key.equals("values.size") ? Integer.toString(row.getValue().path("values").size())
                        : value.isTextual() ? value.textValue() : value.toString();
                return new ReadOnlyStringWrapper(display);
            });
            table.getColumns().add(column);
        });
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPrefHeight(180);
        structured.getChildren().add(table);
    }

    private void regeneration(String operation, String label) {
        var button = new Button(label);
        toggle(button, operation, session.connectedProperty().get());
        button.setOnAction(event -> openCallable.accept(operation));
        structured.getChildren().add(button);
    }
}
