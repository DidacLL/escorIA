package escoria.dashboard;

import escoria.protocol.FieldDTO;
import escoria.protocol.OperationDTO;
import escoria.protocol.TypeDTO;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import javafx.event.EventHandler;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.Tooltip;
import javafx.scene.image.ImageView;
import javafx.scene.input.Clipboard;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import javafx.stage.WindowEvent;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public class OperationInput extends VBox {

    /**
     * Explicit draft sentinel representing an intentionally omitted ({@code null}) optional value
     * so {@link #restoreDraft(Object)} can distinguish an explicit {@code null} from a missing draft key.
     */
    enum AbsentDraft {
        INSTANCE
    }

    enum FieldAffordance {
        PLAIN_TEXT,
        SHORT_IDENTIFIER,
        LONG_TEXT,
        FILE_PATH,
        IMAGE_FILE_PATH,
        AUDIO_FILE_PATH,
        DOCUMENT_FILE_PATH,
        DIRECTORY_PATH
    }

    private record RecordField(FieldDTO field, OperationInput input, CheckBox omitToggle) {}

    private static final class CollectionItem {
        final OperationInput input;
        final VBox card;
        final Label indexLabel;
        final Button up;
        final Button down;

        CollectionItem(OperationInput input, VBox card, Label indexLabel, Button up, Button down) {
            this.input = input;
            this.card = card;
            this.indexLabel = indexLabel;
            this.up = up;
            this.down = down;
        }
    }

    static final String BOOLEAN_UNSET = "Unset (null)";
    static final String BOOLEAN_TRUE = "True";
    static final String BOOLEAN_FALSE = "False";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final boolean root;
    private final InputMediaSupport media;
    private final EventHandler<WindowEvent> windowHiddenHandler = event -> disposeMedia();
    private Window observedWindow;

    private TypeDTO type;
    private OperationDTO context;
    private FieldDTO field;
    private boolean collectionElement;

    private TextInputControl text;
    private String restoredText;
    private CheckBox checkbox;
    private ComboBox<String> boxedBoolean;
    private ComboBox<String> enumeration;
    private VBox collectionElements;
    private Label collectionCount;
    private Label collectionStatus;

    private final List<OperationInput> children = new ArrayList<>();
    private final List<RecordField> recordFields = new ArrayList<>();
    private final List<CollectionItem> collectionItems = new ArrayList<>();

    public OperationInput() {
        this(true, new InputMediaSupport());
        sceneProperty().addListener((obs, oldScene, newScene) -> attachSceneListener(newScene));
    }

    private OperationInput(boolean root, InputMediaSupport media) {
        this.root = root;
        this.media = media;
        setSpacing(6);
    }

    private void attachSceneListener(Scene scene) {
        detachWindowListener();
        if (scene == null) {
            media.cancelRecording();
            return;
        }
        scene.windowProperty().addListener((obs, oldWin, newWin) -> attachWindowListener(newWin));
        attachWindowListener(scene.getWindow());
    }

    private void attachWindowListener(Window window) {
        detachWindowListener();
        observedWindow = window;
        if (window != null) {
            window.addEventHandler(WindowEvent.WINDOW_HIDDEN, windowHiddenHandler);
        }
    }

    private void detachWindowListener() {
        if (observedWindow != null) {
            observedWindow.removeEventHandler(WindowEvent.WINDOW_HIDDEN, windowHiddenHandler);
            observedWindow = null;
        }
    }

    private void disposeMedia() {
        media.dispose();
    }

    InputMediaSupport mediaSupport() {
        return media;
    }

    public void show(TypeDTO type) {
        show(type, null);
    }

    public void show(TypeDTO type, OperationDTO context) {
        if (root) {
            media.cancelRecording();
            if (type == null) {
                media.dispose();
            }
        }
        showInternal(type, context, null, false);
    }

    /** Clears unsubmitted temporary media files and resets the current input form. */
    public void clear() {
        if (root) {
            media.cancelRecording();
            media.clearUnsubmittedTempFiles();
        }
        showInternal(type, context, field, collectionElement);
    }

    private void showInternal(TypeDTO type, OperationDTO context, FieldDTO field, boolean collectionElement) {
        this.type = type;
        this.context = context;
        this.field = field;
        this.collectionElement = collectionElement;

        getChildren().clear();
        children.clear();
        recordFields.clear();
        collectionItems.clear();

        text = null;
        restoredText = null;
        checkbox = null;
        boxedBoolean = null;
        enumeration = null;
        collectionElements = null;
        collectionCount = null;
        collectionStatus = null;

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
        for (var componentField : type.fields()) {
            var input = new OperationInput(false, media);
            input.showInternal(componentField.type(), context, componentField, false);

            children.add(input);

            var component = new VBox(4);
            var header = new HBox(8);
            header.setAlignment(Pos.CENTER_LEFT);
            var nameLabel = new Label(componentField.name());
            nameLabel.setStyle("-fx-font-weight: bold;");
            header.getChildren().add(nameLabel);

            var spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            header.getChildren().add(spacer);

            var fieldStatus = new Label();
            fieldStatus.setWrapText(true);
            fieldStatus.setStyle("-fx-opacity: 0.85; -fx-font-size: 0.9em;");
            fieldStatus.setVisible(false);
            fieldStatus.setManaged(false);

            CheckBox omitToggle = null;
            if (hasOmitToggle(componentField.type())) {
                omitToggle = new CheckBox("Omit (null)");
                CheckBox toggleRef = omitToggle;
                omitToggle.selectedProperty().addListener((obs, oldVal, omitted) -> {
                    input.setDisable(omitted);
                    input.setVisible(!omitted);
                    input.setManaged(!omitted);
                    if (omitted) {
                        input.clearEnumerationSelection();
                    }
                    fieldStatus.setVisible(false);
                    fieldStatus.setManaged(false);
                });
                if (componentField.type().fields() != null || componentField.type().elementType() != null) {
                    var pasteJson = new Button("Paste JSON");
                    pasteJson.setTooltip(new Tooltip("Paste JSON for " + componentField.name()));
                    pasteJson.setOnAction(event -> {
                        String raw = Clipboard.getSystemClipboard().getString();
                        if (raw == null || raw.isBlank()) {
                            showInlineMessage(fieldStatus, "Clipboard contains no JSON.");
                            return;
                        }
                        try {
                            Object draft = recordedDraft(componentField.type(), JSON.readTree(raw));
                            if (draft == AbsentDraft.INSTANCE) {
                                toggleRef.setSelected(true);
                                input.restoreDraft(AbsentDraft.INSTANCE);
                            } else {
                                toggleRef.setSelected(false);
                                input.restoreDraft(draft);
                            }
                            fieldStatus.setVisible(false);
                            fieldStatus.setManaged(false);
                        } catch (IllegalArgumentException | JacksonException failure) {
                            showInlineMessage(fieldStatus, failure.getMessage());
                        }
                    });
                    header.getChildren().add(pasteJson);
                }
                header.getChildren().add(omitToggle);
            }

            recordFields.add(new RecordField(componentField, input, omitToggle));
            component.getChildren().add(header);

            if (componentField.description() != null && !componentField.description().isBlank()) {
                var hint = new Label(componentField.description());
                hint.setWrapText(true);
                hint.setStyle("-fx-opacity: 0.75; -fx-font-size: 0.9em;");
                component.getChildren().add(hint);
            }
            component.getChildren().addAll(fieldStatus, input);
            component.setPadding(new Insets(0, 0, 0, 8));

            getChildren().add(component);
        }
    }

    private void showCollection() {
        collectionElements = new VBox(6);
        collectionCount = new Label("0 items");
        collectionCount.setStyle("-fx-opacity: 0.75; -fx-font-size: 0.9em;");

        collectionStatus = new Label();
        collectionStatus.setWrapText(true);
        collectionStatus.setStyle("-fx-opacity: 0.85; -fx-font-size: 0.9em;");
        collectionStatus.setVisible(false);
        collectionStatus.setManaged(false);

        var add = new Button("Add element");
        add.setOnAction(event -> addCollectionElement());

        var clear = new Button("Clear");
        clear.setOnAction(event -> clearCollection());

        var toolbar = new FlowPane(6, 4, collectionCount, add);

        boolean supportsBulk = supportsBulkEntry(type.elementType());
        VBox bulkPanel = null;
        if (supportsBulk) {
            var addLines = new Button("Add lines…");
            var pasteValues = new Button("Paste values");
            pasteValues.setTooltip(new Tooltip("Paste lines, numbers, or a JSON array from the clipboard."));

            var bulkArea = new TextArea();
            bulkArea.setPrefRowCount(4);
            bulkArea.setWrapText(true);
            bulkArea.setPromptText(isNumericType(type.elementType().name())
                ? "Enter numbers separated by commas, spaces, or newlines (or a JSON array)"
                : "Enter one item per line (or a JSON array)");

            var appendBulk = new Button("Append");
            var replaceBulk = new Button("Replace");
            var cancelBulk = new Button("Cancel");
            var bulkBox = new VBox(4, bulkArea, new HBox(6, appendBulk, replaceBulk, cancelBulk));
            bulkBox.setVisible(false);
            bulkBox.setManaged(false);
            bulkPanel = bulkBox;

            addLines.setOnAction(event -> {
                boolean show = !bulkBox.isVisible();
                bulkBox.setVisible(show);
                bulkBox.setManaged(show);
                if (show) {
                    bulkArea.requestFocus();
                }
            });
            cancelBulk.setOnAction(event -> {
                bulkBox.setVisible(false);
                bulkBox.setManaged(false);
            });
            appendBulk.setOnAction(event -> {
                if (applyBulkInput(bulkArea.getText(), false)) {
                    bulkArea.clear();
                    bulkBox.setVisible(false);
                    bulkBox.setManaged(false);
                }
            });
            replaceBulk.setOnAction(event -> {
                if (applyBulkInput(bulkArea.getText(), true)) {
                    bulkArea.clear();
                    bulkBox.setVisible(false);
                    bulkBox.setManaged(false);
                }
            });
            pasteValues.setOnAction(event -> {
                String raw = Clipboard.getSystemClipboard().getString();
                if (raw == null || raw.isBlank()) {
                    showInlineMessage(collectionStatus, "Clipboard contains no values.");
                    return;
                }
                applyBulkInput(raw, false);
            });

            toolbar.getChildren().addAll(addLines, pasteValues);
        } else {
            var pasteJson = new Button("Paste JSON");
            pasteJson.setTooltip(new Tooltip("Paste a JSON array of items from the clipboard."));
            pasteJson.setOnAction(event -> {
                String raw = Clipboard.getSystemClipboard().getString();
                if (raw == null || raw.isBlank()) {
                    showInlineMessage(collectionStatus, "Clipboard contains no JSON.");
                    return;
                }
                try {
                    Object draft = recordedDraft(type, JSON.readTree(raw));
                    restoreDraft(draft);
                    hideInlineMessage(collectionStatus);
                } catch (IllegalArgumentException | JacksonException failure) {
                    showInlineMessage(collectionStatus, failure.getMessage());
                }
            });
            toolbar.getChildren().add(pasteJson);
        }

        toolbar.getChildren().add(clear);
        getChildren().addAll(toolbar, collectionStatus);
        if (bulkPanel != null) {
            getChildren().add(bulkPanel);
        }
        getChildren().add(collectionElements);
        refreshCollectionChrome();
    }

    private boolean applyBulkInput(String raw, boolean replace) {
        try {
            List<?> parsedDrafts = parseBulkDrafts(raw, type, type.elementType());
            if (replace) {
                clearCollection();
            }
            for (Object elementDraft : parsedDrafts) {
                addCollectionElement().restoreDraft(elementDraft);
            }
            hideInlineMessage(collectionStatus);
            return true;
        } catch (IllegalArgumentException failure) {
            showInlineMessage(collectionStatus, failure.getMessage());
            return false;
        }
    }

    static List<?> parseBulkDrafts(String raw, TypeDTO collectionType, TypeDTO elementType) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        String trimmed = raw.strip();
        if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            try {
                JsonNode parsed = JSON.readTree(trimmed);
                if (parsed.isArray()) {
                    Object draft = recordedDraft(collectionType, parsed);
                    if (draft instanceof List<?> list) {
                        return list;
                    }
                }
            } catch (JacksonException ignored) {
                // Fall back to delimited/line parsing for numeric vectors like [1.0, 2.0].
            }
        }
        if (isNumericType(elementType.name())) {
            String body = trimmed;
            if (body.startsWith("[") && body.endsWith("]")) {
                body = body.substring(1, body.length() - 1).strip();
            }
            if (body.isEmpty()) {
                return List.of();
            }
            String[] tokens = body.split("[,;\\s]+");
            var drafts = new ArrayList<String>(tokens.length);
            for (String token : tokens) {
                if (token.isEmpty()) {
                    continue;
                }
                parseTextValue(elementType.name(), token);
                drafts.add(token);
            }
            return drafts;
        }
        var drafts = new ArrayList<String>();
        for (String line : raw.lines().toList()) {
            if (!line.isEmpty()) {
                String value = "java.lang.String".equals(elementType.name()) ? line : line.strip();
                if (elementType.enumValues() != null) {
                    if (!elementType.enumValues().contains(value)) {
                        throw incompatible(elementType);
                    }
                } else {
                    parseTextValue(elementType.name(), value);
                }
                drafts.add(value);
            }
        }
        return drafts;
    }

    private OperationInput addCollectionElement() {
        return addCollectionElementAt(collectionItems.size());
    }

    private OperationInput addCollectionElementAt(int index) {
        var input = new OperationInput(false, media);
        input.showInternal(type.elementType(), context, null, true);

        var indexLabel = new Label();
        indexLabel.setStyle("-fx-font-weight: bold; -fx-opacity: 0.8;");
        indexLabel.setMinWidth(Region.USE_PREF_SIZE);

        var up = new Button("↑");
        up.setTooltip(new Tooltip("Move up"));
        up.setMinWidth(Region.USE_PREF_SIZE);

        var down = new Button("↓");
        down.setTooltip(new Tooltip("Move down"));
        down.setMinWidth(Region.USE_PREF_SIZE);

        var duplicate = new Button("Duplicate");
        duplicate.setMinWidth(Region.USE_PREF_SIZE);

        var remove = new Button("Remove");
        remove.setMinWidth(Region.USE_PREF_SIZE);

        boolean structuredRecord = type.elementType().fields() != null;
        VBox card = new VBox(6);
        if (structuredRecord) {
            card.setStyle(
                "-fx-border-color: rgba(128, 128, 128, 0.35);"
                    + " -fx-border-radius: 4;"
                    + " -fx-background-radius: 4;"
                    + " -fx-padding: 6;"
            );
            var spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            var header = new HBox(6, indexLabel, spacer, up, down, duplicate, remove);
            header.setAlignment(Pos.CENTER_LEFT);
            card.getChildren().addAll(header, input);
        } else {
            var row = new HBox(6, indexLabel, input, up, down, duplicate, remove);
            row.setAlignment(Pos.CENTER_LEFT);
            HBox.setHgrow(input, Priority.ALWAYS);
            card.getChildren().add(row);
        }

        var item = new CollectionItem(input, card, indexLabel, up, down);
        children.add(index, input);
        collectionItems.add(index, item);
        collectionElements.getChildren().add(index, card);

        up.setOnAction(event -> moveCollectionElement(item, -1));
        down.setOnAction(event -> moveCollectionElement(item, 1));
        duplicate.setOnAction(event -> duplicateCollectionElement(item));
        remove.setOnAction(event -> removeCollectionElement(item));

        refreshCollectionChrome();
        return input;
    }

    private void moveCollectionElement(CollectionItem item, int delta) {
        int index = collectionItems.indexOf(item);
        int target = index + delta;
        if (index < 0 || target < 0 || target >= collectionItems.size()) {
            return;
        }
        collectionItems.remove(index);
        collectionItems.add(target, item);

        children.remove(index);
        children.add(target, item.input);

        collectionElements.getChildren().remove(index);
        collectionElements.getChildren().add(target, item.card);

        refreshCollectionChrome();
    }

    private void duplicateCollectionElement(CollectionItem item) {
        int index = collectionItems.indexOf(item);
        if (index < 0) {
            return;
        }
        Object draft = item.input.captureDraft();
        OperationInput copy = addCollectionElementAt(index + 1);
        copy.restoreDraft(draft);
    }

    private void removeCollectionElement(CollectionItem item) {
        int index = collectionItems.indexOf(item);
        if (index < 0) {
            return;
        }
        collectionItems.remove(index);
        children.remove(index);
        collectionElements.getChildren().remove(index);
        refreshCollectionChrome();
    }

    private void clearCollection() {
        children.clear();
        collectionItems.clear();
        if (collectionElements != null) {
            collectionElements.getChildren().clear();
        }
        refreshCollectionChrome();
    }

    private void refreshCollectionChrome() {
        int count = collectionItems.size();
        if (collectionCount != null) {
            collectionCount.setText(count == 1 ? "1 item" : count + " items");
        }
        for (int i = 0; i < count; i++) {
            CollectionItem item = collectionItems.get(i);
            item.indexLabel.setText("#" + (i + 1));
            item.up.setDisable(i == 0);
            item.down.setDisable(i == count - 1);
        }
    }

    private void showEnumeration() {
        enumeration = new ComboBox<>();
        enumeration.getItems().setAll(type.enumValues());
        enumeration.setPromptText("Select value");

        getChildren().add(enumeration);
    }

    private void clearEnumerationSelection() {
        if (enumeration != null) {
            enumeration.setValue(null);
            enumeration.getSelectionModel().clearSelection();
        }
    }

    private void showScalar() {
        switch (type.name()) {
            case "void", "java.lang.Void" ->
                getChildren().add(new Label("No input"));

            case "boolean" -> {
                checkbox = new CheckBox();
                getChildren().add(checkbox);
            }

            case "java.lang.Boolean" -> {
                boxedBoolean = new ComboBox<>();
                boxedBoolean.getItems().setAll(BOOLEAN_UNSET, BOOLEAN_TRUE, BOOLEAN_FALSE);
                boxedBoolean.setValue(BOOLEAN_UNSET);
                getChildren().add(boxedBoolean);
            }

            default -> {
                if (isSupported()) {
                    showSupportedTextScalar();
                } else {
                    getChildren().add(new Label("Unsupported input type: " + type.name()));
                }
            }
        }
    }

    private void showSupportedTextScalar() {
        FieldAffordance affordance = classifyField(type, context, field, collectionElement);
        boolean preserveControlChars = "java.lang.String".equals(type.name());
        Object fieldKey = new Object();

        if (affordance == FieldAffordance.LONG_TEXT || affordance == FieldAffordance.PLAIN_TEXT) {
            var area = new TextArea();
            area.setPrefRowCount(affordance == FieldAffordance.LONG_TEXT ? 4 : 2);
            area.setWrapText(true);
            text = area;
        } else {
            text = new TextField();
        }

        if (preserveControlChars) {
            text.textProperty().addListener((o, previous, current) -> restoredText = null);
        }

        text.setPromptText(promptFor(type.name(), affordance));

        switch (affordance) {
            case LONG_TEXT -> {
                var loadText = new Button("Load text…");
                loadText.setMinWidth(Region.USE_PREF_SIZE);
                var countLabel = new Label(formatTextCount(text.getText()));
                countLabel.setStyle("-fx-opacity: 0.75; -fx-font-size: 0.85em;");
                var statusLabel = createStatusLabel();

                text.textProperty().addListener((obs, prev, cur) -> countLabel.setText(formatTextCount(cur)));

                loadText.setOnAction(event -> {
                    Path chosen = InputMediaSupport.chooseOpenFile(
                        this,
                        "Load UTF-8 Text",
                        new FileChooser.ExtensionFilter("Text files", "*.txt", "*.md", "*.csv", "*.json", "*.log"),
                        new FileChooser.ExtensionFilter("All files", "*.*")
                    );
                    if (chosen != null) {
                        try {
                            text.setText(InputMediaSupport.readUtf8Text(chosen));
                            hideInlineMessage(statusLabel);
                        } catch (IOException failure) {
                            showInlineMessage(statusLabel, "Could not load text: " + failure.getMessage());
                        }
                    }
                });

                var metaRow = new HBox(8, loadText, countLabel);
                metaRow.setAlignment(Pos.CENTER_LEFT);
                getChildren().addAll(text, metaRow, statusLabel);
            }
            case DIRECTORY_PATH -> {
                var choose = new Button("Choose folder…");
                choose.setMinWidth(Region.USE_PREF_SIZE);
                var statusLabel = createStatusLabel();
                choose.setOnAction(event -> {
                    Path chosen = InputMediaSupport.chooseDirectory(this, "Choose folder");
                    if (chosen != null) {
                        text.setText(chosen.toAbsolutePath().toString());
                        hideInlineMessage(statusLabel);
                    }
                });
                HBox.setHgrow(text, Priority.ALWAYS);
                var row = new HBox(6, text, choose);
                row.setAlignment(Pos.CENTER_LEFT);
                media.attachDropTarget(row, fieldKey, false, true, path -> {
                    text.setText(path.toAbsolutePath().toString());
                    hideInlineMessage(statusLabel);
                }, msg -> showInlineMessage(statusLabel, msg));
                getChildren().addAll(row, statusLabel);
            }
            case IMAGE_FILE_PATH -> {
                var choose = new Button("Choose file…");
                choose.setMinWidth(Region.USE_PREF_SIZE);
                var pasteImage = new Button("Paste image");
                pasteImage.setMinWidth(Region.USE_PREF_SIZE);
                var statusLabel = createStatusLabel();

                var preview = new ImageView();
                preview.setFitWidth(220);
                preview.setFitHeight(140);
                preview.setPreserveRatio(true);
                preview.setVisible(false);
                preview.setManaged(false);

                var previewInfo = new Label();
                previewInfo.setStyle("-fx-opacity: 0.75; -fx-font-size: 0.85em;");
                previewInfo.setVisible(false);
                previewInfo.setManaged(false);

                choose.setOnAction(event -> {
                    Path chosen = InputMediaSupport.chooseOpenFile(
                        this,
                        "Choose Image or PDF",
                        new FileChooser.ExtensionFilter("Images & PDF", "*.png", "*.jpg", "*.jpeg", "*.bmp", "*.gif", "*.tif", "*.tiff", "*.pdf"),
                        new FileChooser.ExtensionFilter("Images", "*.png", "*.jpg", "*.jpeg", "*.bmp", "*.gif", "*.tif", "*.tiff"),
                        new FileChooser.ExtensionFilter("PDF files", "*.pdf"),
                        new FileChooser.ExtensionFilter("All files", "*.*")
                    );
                    if (chosen != null) {
                        text.setText(chosen.toAbsolutePath().toString());
                        hideInlineMessage(statusLabel);
                    }
                });

                pasteImage.setOnAction(event -> {
                    try {
                        Path pasted = media.pasteImageOrFileFromClipboard(fieldKey);
                        if (pasted != null) {
                            text.setText(pasted.toAbsolutePath().toString());
                            hideInlineMessage(statusLabel);
                        } else {
                            showInlineMessage(statusLabel, "Clipboard has no image or file.");
                        }
                    } catch (IOException | IllegalArgumentException failure) {
                        showInlineMessage(statusLabel, "Could not paste image: " + failure.getMessage());
                    }
                });

                text.textProperty().addListener((obs, prev, cur) ->
                    updateImagePreview(cur, preview, previewInfo));

                HBox.setHgrow(text, Priority.ALWAYS);
                var row = new HBox(6, text, choose, pasteImage);
                row.setAlignment(Pos.CENTER_LEFT);
                media.attachDropTarget(row, fieldKey, true, false, path -> {
                    text.setText(path.toAbsolutePath().toString());
                    hideInlineMessage(statusLabel);
                }, msg -> showInlineMessage(statusLabel, msg));

                getChildren().addAll(row, statusLabel, preview, previewInfo);
            }
            case AUDIO_FILE_PATH -> {
                var choose = new Button("Choose file…");
                choose.setMinWidth(Region.USE_PREF_SIZE);
                var record = new Button("Record WAV");
                record.setMinWidth(Region.USE_PREF_SIZE);
                var statusLabel = createStatusLabel();

                choose.setOnAction(event -> {
                    Path chosen = InputMediaSupport.chooseOpenFile(
                        this,
                        "Choose Audio File",
                        new FileChooser.ExtensionFilter("WAV audio", "*.wav"),
                        new FileChooser.ExtensionFilter("All files", "*.*")
                    );
                    if (chosen != null) {
                        text.setText(chosen.toAbsolutePath().toString());
                        hideInlineMessage(statusLabel);
                    }
                });

                record.setOnAction(event -> {
                    if (media.isRecordingFor(fieldKey)) {
                        record.setDisable(true);
                        showInlineMessage(statusLabel, "Finalizing WAV…");
                        media.stopRecording();
                        return;
                    }
                    record.setText("Stop recording");
                    showInlineMessage(statusLabel, "Recording 0:00…");
                    media.startRecording(
                        fieldKey,
                        elapsed -> showInlineMessage(statusLabel, "Recording " + formatDuration(elapsed) + "…"),
                        wavPath -> {
                            text.setText(wavPath.toAbsolutePath().toString());
                            showInlineMessage(statusLabel, "Recorded WAV: " + wavPath.getFileName());
                        },
                        error -> showInlineMessage(statusLabel, error),
                        () -> {
                            record.setText("Record WAV");
                            record.setDisable(false);
                        }
                    );
                });

                HBox.setHgrow(text, Priority.ALWAYS);
                var row = new HBox(6, text, choose, record);
                row.setAlignment(Pos.CENTER_LEFT);
                media.attachDropTarget(row, fieldKey, false, false, path -> {
                    text.setText(path.toAbsolutePath().toString());
                    hideInlineMessage(statusLabel);
                }, msg -> showInlineMessage(statusLabel, msg));

                getChildren().addAll(row, statusLabel);
            }
            case DOCUMENT_FILE_PATH, FILE_PATH -> {
                var choose = new Button("Choose file…");
                choose.setMinWidth(Region.USE_PREF_SIZE);
                var statusLabel = createStatusLabel();
                choose.setOnAction(event -> {
                    Path chosen = affordance == FieldAffordance.DOCUMENT_FILE_PATH
                        ? InputMediaSupport.chooseOpenFile(
                            this,
                            "Choose Document",
                            new FileChooser.ExtensionFilter("Documents (PDF, DOCX)", "*.pdf", "*.docx"),
                            new FileChooser.ExtensionFilter("All files", "*.*")
                        )
                        : InputMediaSupport.chooseOpenFile(
                            this,
                            "Choose File",
                            new FileChooser.ExtensionFilter("All files", "*.*")
                        );
                    if (chosen != null) {
                        text.setText(chosen.toAbsolutePath().toString());
                        hideInlineMessage(statusLabel);
                    }
                });
                HBox.setHgrow(text, Priority.ALWAYS);
                var row = new HBox(6, text, choose);
                row.setAlignment(Pos.CENTER_LEFT);
                media.attachDropTarget(row, fieldKey, false, false, path -> {
                    text.setText(path.toAbsolutePath().toString());
                    hideInlineMessage(statusLabel);
                }, msg -> showInlineMessage(statusLabel, msg));

                getChildren().addAll(row, statusLabel);
            }
            default -> getChildren().add(text);
        }
    }

    private static void updateImagePreview(String pathText, ImageView preview, Label previewInfo) {
        if (pathText == null || pathText.isBlank()) {
            hidePreview(preview, previewInfo);
            return;
        }
        Path candidate;
        try {
            candidate = Path.of(pathText.strip());
        } catch (InvalidPathException invalid) {
            hidePreview(preview, previewInfo);
            return;
        }
        if (!Files.isRegularFile(candidate) || !InputMediaSupport.isLikelyImageFile(candidate)) {
            hidePreview(preview, previewInfo);
            return;
        }
        InputMediaSupport.loadBoundedPreview(
            candidate,
            220,
            140,
            image -> {
                if (image == null) {
                    preview.setImage(null);
                    preview.setVisible(false);
                    preview.setManaged(false);
                } else {
                    preview.setImage(image);
                    preview.setVisible(true);
                    preview.setManaged(true);
                }
            },
            info -> {
                if (info == null || info.isBlank()) {
                    previewInfo.setVisible(false);
                    previewInfo.setManaged(false);
                } else {
                    previewInfo.setText(info);
                    previewInfo.setVisible(true);
                    previewInfo.setManaged(true);
                }
            }
        );
    }

    private static void hidePreview(ImageView preview, Label previewInfo) {
        preview.setImage(null);
        preview.setVisible(false);
        preview.setManaged(false);
        previewInfo.setVisible(false);
        previewInfo.setManaged(false);
    }

    private static Label createStatusLabel() {
        var label = new Label();
        label.setWrapText(true);
        label.setStyle("-fx-opacity: 0.85; -fx-font-size: 0.85em;");
        label.setVisible(false);
        label.setManaged(false);
        return label;
    }

    private static void showInlineMessage(Label label, String message) {
        label.setText(message == null ? "" : message);
        boolean show = message != null && !message.isBlank();
        label.setVisible(show);
        label.setManaged(show);
    }

    private static void hideInlineMessage(Label label) {
        label.setText("");
        label.setVisible(false);
        label.setManaged(false);
    }

    private static String formatTextCount(String value) {
        if (value == null || value.isEmpty()) {
            return "0 chars · 1 line";
        }
        long lines = value.chars().filter(ch -> ch == '\n').count() + 1;
        return value.length() + (value.length() == 1 ? " char · " : " chars · ")
            + lines + (lines == 1 ? " line" : " lines");
    }

    private static String formatDuration(Duration duration) {
        long seconds = Math.max(0, duration.toSeconds());
        return String.format("%d:%02d", seconds / 60, seconds % 60);
    }

    private static String promptFor(String typeName, FieldAffordance affordance) {
        if (isBoxedNumber(typeName) || "java.lang.Character".equals(typeName)) {
            return "Leave blank for no value";
        }
        return switch (affordance) {
            case DIRECTORY_PATH -> "Folder path (or choose/drop folder)";
            case IMAGE_FILE_PATH -> "Image or PDF path (choose, drop, or paste image)";
            case AUDIO_FILE_PATH -> "Audio file path (choose, drop, or record WAV)";
            case DOCUMENT_FILE_PATH -> "PDF or DOCX file path (choose or drop)";
            case FILE_PATH -> "File path (choose or drop)";
            default -> typeName;
        };
    }

    static FieldAffordance classifyField(TypeDTO type, OperationDTO context, FieldDTO field) {
        return classifyField(type, context, field, false);
    }

    private static FieldAffordance classifyField(
        TypeDTO type,
        OperationDTO context,
        FieldDTO field,
        boolean collectionElement
    ) {
        if (type == null) {
            return FieldAffordance.PLAIN_TEXT;
        }
        boolean isPathType = "java.nio.file.Path".equals(type.name());
        boolean isStringType = "java.lang.String".equals(type.name());
        if (!isPathType && !isStringType) {
            return FieldAffordance.PLAIN_TEXT;
        }

        String fieldName = field == null || field.name() == null ? "" : field.name().toLowerCase(Locale.ROOT);
        String fieldDesc = field == null || field.description() == null ? "" : field.description().toLowerCase(Locale.ROOT);
        String opClass = context == null || context.className() == null ? "" : context.className().toLowerCase(Locale.ROOT);
        String opDesc = context == null || context.description() == null ? "" : context.description().toLowerCase(Locale.ROOT);

        boolean fileLikeName = isPathType
            || fieldName.equals("filepath")
            || fieldName.equals("path")
            || fieldName.endsWith("filepath")
            || fieldName.endsWith("file")
            || fieldName.equals("imagepath")
            || fieldName.equals("audiopath")
            || fieldName.equals("documentpath")
            || fieldName.equals("modelpath");

        if (fieldName.equals("modelpath")
            || fieldName.endsWith("dir")
            || fieldName.endsWith("directory")
            || fieldName.endsWith("folder")
            || ((fileLikeName || fieldDesc.contains("path"))
                && (fieldDesc.contains("directory") || fieldDesc.contains("folder")))) {
            return FieldAffordance.DIRECTORY_PATH;
        }

        if (fileLikeName || fieldDesc.contains("path to")) {
            if (fieldName.contains("audio") || fieldName.contains("wav")
                || fieldDesc.contains("audio") || fieldDesc.contains("wav")
                || opClass.contains("speech") || opDesc.contains("audio") || opDesc.contains("wav")) {
                return FieldAffordance.AUDIO_FILE_PATH;
            }
            if (fieldName.contains("image") || fieldDesc.contains("image") || fieldDesc.contains("png")
                || fieldDesc.contains("jpg") || opClass.contains("ocr")
                || opDesc.contains("image") || opDesc.contains("scanned pdf")) {
                return FieldAffordance.IMAGE_FILE_PATH;
            }
            if (fieldName.contains("doc") || fieldDesc.contains("pdf") || fieldDesc.contains("docx")
                || opClass.contains("document") || opDesc.contains("pdf") || opDesc.contains("docx")) {
                return FieldAffordance.DOCUMENT_FILE_PATH;
            }
            return FieldAffordance.FILE_PATH;
        }

        if (collectionElement) {
            return FieldAffordance.PLAIN_TEXT;
        }

        if (isLongTextFieldName(fieldName)) {
            return FieldAffordance.LONG_TEXT;
        }
        if (isShortIdentifierFieldName(fieldName)) {
            return FieldAffordance.SHORT_IDENTIFIER;
        }
        return FieldAffordance.LONG_TEXT;
    }

    private static boolean isLongTextFieldName(String lowerName) {
        return switch (lowerName) {
            case "sourcetext", "text", "original", "revised", "statement",
                 "query", "left", "right", "reference", "description", "textvalue" -> true;
            default -> false;
        };
    }

    private static boolean isShortIdentifierFieldName(String lowerName) {
        if (lowerName.isEmpty()) {
            return false;
        }
        return switch (lowerName) {
            case "collectionname", "modelname", "baselinename", "rulesetname",
                 "language", "fieldname", "key", "factkey", "unit", "label",
                 "id", "name", "vectorcollectionname", "temporalvalue", "patternhint" -> true;
            default -> lowerName.endsWith("name")
                || lowerName.endsWith("id")
                || lowerName.endsWith("key")
                || lowerName.endsWith("lang")
                || lowerName.endsWith("language");
        };
    }

    /** Captures the current raw form state so compatible Operations can reuse it. */
    public Object captureDraft() {
        if (type == null) {
            return null;
        }
        if (type.fields() != null) {
            var values = new LinkedHashMap<String, Object>();
            for (var rf : recordFields) {
                if (rf.omitToggle() != null && rf.omitToggle().isSelected()) {
                    values.put(rf.field().name(), AbsentDraft.INSTANCE);
                } else {
                    values.put(rf.field().name(), rf.input().captureDraft());
                }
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
        if (boxedBoolean != null) {
            String selected = boxedBoolean.getValue();
            if (BOOLEAN_TRUE.equals(selected)) {
                return Boolean.TRUE;
            }
            if (BOOLEAN_FALSE.equals(selected)) {
                return Boolean.FALSE;
            }
            return AbsentDraft.INSTANCE;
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
        if (draft == AbsentDraft.INSTANCE) {
            resetControlsToAbsent();
            return;
        }
        if (type.fields() != null && draft instanceof Map<?, ?> values) {
            for (var rf : recordFields) {
                String name = rf.field().name();
                if (!values.containsKey(name)) {
                    continue;
                }
                Object childDraft = values.get(name);
                if (rf.omitToggle() != null) {
                    if (childDraft == AbsentDraft.INSTANCE || childDraft == null) {
                        rf.omitToggle().setSelected(true);
                        rf.input().restoreDraft(AbsentDraft.INSTANCE);
                    } else {
                        rf.omitToggle().setSelected(false);
                        rf.input().restoreDraft(childDraft);
                    }
                } else if (childDraft == null) {
                    if (isBoxedNumber(rf.field().type().name())) {
                        rf.input().restoreDraft("");
                    } else if ("java.lang.Boolean".equals(rf.field().type().name())) {
                        rf.input().restoreDraft(AbsentDraft.INSTANCE);
                    }
                } else {
                    rf.input().restoreDraft(childDraft);
                }
            }
            return;
        }
        if (type.elementType() != null && collectionElements != null && draft instanceof List<?> values) {
            clearCollection();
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
        if (boxedBoolean != null && draft instanceof Boolean value) {
            boxedBoolean.setValue(value ? BOOLEAN_TRUE : BOOLEAN_FALSE);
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

    private void resetControlsToAbsent() {
        if (type.fields() != null) {
            for (var rf : recordFields) {
                if (rf.omitToggle() != null) {
                    rf.omitToggle().setSelected(false);
                }
                rf.input().restoreDraft(AbsentDraft.INSTANCE);
            }
        } else if (type.elementType() != null && collectionElements != null) {
            clearCollection();
        } else if (type.enumValues() != null) {
            clearEnumerationSelection();
        } else if (boxedBoolean != null) {
            boxedBoolean.setValue(BOOLEAN_UNSET);
        } else if (checkbox != null) {
            checkbox.setSelected(false);
        } else if (text != null) {
            restoredText = null;
            text.clear();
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
        if (!isSupported(type)) {
            throw new IllegalArgumentException("This input cannot be edited in Playground.");
        }
        if (value == null || value.isNull()) {
            if ("void".equals(type.name()) || "java.lang.Void".equals(type.name())) {
                return null;
            }
            if (isPrimitive(type.name())) {
                throw new IllegalArgumentException("No value was recorded for " + type.name() + ".");
            }
            if (isBoxedNumber(type.name())) {
                return "";
            }
            return AbsentDraft.INSTANCE;
        }
        if (type.fields() != null) {
            if (!value.isObject() || value.size() != type.fields().size()) {
                throw incompatible(type);
            }
            var draft = new LinkedHashMap<String, Object>();
            for (var field : type.fields()) {
                if (!value.has(field.name())) {
                    throw incompatible(type);
                }
                try {
                    draft.put(field.name(), recordedDraft(field.type(), value.get(field.name())));
                } catch (IllegalArgumentException failure) {
                    throw new IllegalArgumentException(field.name() + ": " + failure.getMessage(), failure);
                }
            }
            return draft;
        }
        if (type.elementType() != null) {
            if (!value.isArray()) {
                throw incompatible(type);
            }
            var draft = new ArrayList<>();
            for (var item : value) {
                draft.add(recordedDraft(type.elementType(), item));
            }
            return draft;
        }
        if (type.enumValues() != null) {
            if (!value.isString() || !type.enumValues().contains(value.asString())) {
                throw incompatible(type);
            }
            return value.asString();
        }
        if ("boolean".equals(type.name()) || "java.lang.Boolean".equals(type.name())) {
            if (!value.isBoolean()) {
                throw incompatible(type);
            }
            return value.asBoolean();
        }
        if (isTextOnlyType(type.name())) {
            if (!value.isString()) {
                throw incompatible(type);
            }
        } else if (!value.isString() && !value.isNumber()) {
            throw incompatible(type);
        }
        String textValue = value.isString() ? value.asString() : value.toString();
        parseTextValue(type.name(), textValue);
        return textValue;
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
        Object result = extractValue();
        if (root) {
            media.markSubmittedValues(result);
        }
        return result;
    }

    private Object extractValue() {
        if (!isSupported()) {
            throw new IllegalArgumentException("Unsupported input type.");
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
                    "Select a value for " + ClassNames.display(type.name())
                );
            }
            return value;
        }

        return getScalarValue();
    }

    private Object getRecordValue() {
        var values = new LinkedHashMap<String, Object>();

        for (var rf : recordFields) {
            var fieldDto = rf.field();
            if (rf.omitToggle() != null && rf.omitToggle().isSelected()) {
                values.put(fieldDto.name(), null);
                continue;
            }
            try {
                values.put(fieldDto.name(), rf.input().extractValue());
            } catch (IllegalArgumentException failure) {
                throw new IllegalArgumentException(
                    fieldDto.name() + ": " + failure.getMessage(),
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
                values.add(children.get(i).extractValue());
            } catch (IllegalArgumentException failure) {
                throw new IllegalArgumentException(
                    "Element " + (i + 1) + ": " + failure.getMessage(),
                    failure
                );
            }
        }

        return values;
    }

    private Object getScalarValue() {
        return switch (type.name()) {
            case "void", "java.lang.Void" -> null;

            case "boolean" -> checkbox.isSelected();

            case "java.lang.Boolean" -> {
                String selected = boxedBoolean.getValue();
                if (BOOLEAN_TRUE.equals(selected)) {
                    yield Boolean.TRUE;
                }
                if (BOOLEAN_FALSE.equals(selected)) {
                    yield Boolean.FALSE;
                }
                yield null;
            }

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
        if (value.isEmpty() && "java.lang.Character".equals(typeName)) {
            return null;
        }

        return switch (typeName) {
            case "java.lang.String" -> value;

            case "byte", "java.lang.Byte" -> parseIntegerNumber(value, Byte::valueOf, "integer");

            case "short", "java.lang.Short" -> parseIntegerNumber(value, Short::valueOf, "integer");

            case "int", "java.lang.Integer" -> parseIntegerNumber(value, Integer::valueOf, "integer");

            case "long", "java.lang.Long" -> parseIntegerNumber(value, Long::valueOf, "integer");

            case "float", "java.lang.Float" -> parseIntegerNumber(value, Float::valueOf, "number");

            case "double", "java.lang.Double" -> parseIntegerNumber(value, Double::valueOf, "number");

            case "java.math.BigInteger" -> parseIntegerNumber(value, BigInteger::new, "integer");

            case "java.math.BigDecimal" -> parseIntegerNumber(value, BigDecimal::new, "number");

            case "java.util.UUID" -> {
                try {
                    yield UUID.fromString(value).toString();
                } catch (IllegalArgumentException failure) {
                    throw new IllegalArgumentException("Enter a valid UUID.", failure);
                }
            }

            case "java.nio.file.Path" -> Path.of(value).toString();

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
                    throw new IllegalArgumentException("Expected one character.");
                }
                yield value;
            }

            default -> throw new IllegalArgumentException("Unsupported input type: " + typeName);
        };
    }

    @FunctionalInterface
    private interface NumberParser<T> {
        T parse(String value);
    }

    private static <T> T parseIntegerNumber(String raw, NumberParser<T> parser, String noun) {
        try {
            return parser.parse(raw.strip());
        } catch (NumberFormatException failure) {
            throw new IllegalArgumentException("Enter a valid " + noun + ".", failure);
        }
    }

    private static boolean hasOmitToggle(TypeDTO fieldType) {
        if (fieldType == null) {
            return false;
        }
        String name = fieldType.name();
        if (isPrimitive(name)
            || "void".equals(name)
            || "java.lang.Void".equals(name)
            || isBoxedNumber(name)
            || "java.lang.Boolean".equals(name)) {
            return false;
        }
        return true;
    }

    private static boolean supportsBulkEntry(TypeDTO elementType) {
        return elementType != null
            && elementType.fields() == null
            && elementType.elementType() == null
            && !"boolean".equals(elementType.name())
            && !"java.lang.Boolean".equals(elementType.name())
            && !"void".equals(elementType.name())
            && !"java.lang.Void".equals(elementType.name());
    }

    private static boolean isNumericType(String typeName) {
        return switch (typeName) {
            case "byte", "java.lang.Byte",
                 "short", "java.lang.Short",
                 "int", "java.lang.Integer",
                 "long", "java.lang.Long",
                 "float", "java.lang.Float",
                 "double", "java.lang.Double",
                 "java.math.BigInteger",
                 "java.math.BigDecimal" -> true;
            default -> false;
        };
    }

    private static boolean isPrimitive(String typeName) {
        return switch (typeName) {
            case "boolean", "byte", "short", "int", "long", "float", "double", "char" -> true;
            default -> false;
        };
    }

    private static boolean isBoxedNumber(String typeName) {
        return switch (typeName) {
            case "java.lang.Byte", "java.lang.Short", "java.lang.Integer",
                 "java.lang.Long", "java.lang.Float", "java.lang.Double",
                 "java.math.BigInteger", "java.math.BigDecimal" -> true;
            default -> false;
        };
    }

    private static boolean isTextOnlyType(String typeName) {
        return switch (typeName) {
            case "java.lang.String",
                 "java.nio.file.Path",
                 "java.time.Instant",
                 "java.util.UUID",
                 "char",
                 "java.lang.Character" -> true;
            default -> false;
        };
    }
}
