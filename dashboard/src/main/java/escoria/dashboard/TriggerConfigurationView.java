package escoria.dashboard;

import escoria.protocol.DeclaredEventDTO;
import escoria.protocol.FieldDTO;
import escoria.protocol.InputHint;
import escoria.protocol.OperationDTO;
import escoria.protocol.TriggerDTO;
import escoria.protocol.TriggerTypeDTO;
import escoria.protocol.TypeDTO;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Inline Master-Detail view for managing established assistance (Core Triggers, #171).
 * Lists configured rules on the left with plain "When ... → ..." summaries and edits the
 * selected or new Trigger directly on the right without modal dialogs.
 */
final class TriggerConfigurationView extends BorderPane {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private record Discovery(
        List<TriggerDTO> triggers,
        List<TriggerTypeDTO> types,
        List<OperationDTO> operations,
        List<DeclaredEventDTO> events
    ) {}

    private final DashboardOrganization organization;

    private final TextField triggerFilter = new TextField();
    private final ListView<TriggerDTO> bindings = new ListView<>();
    private final Button newTriggerBtn = new Button("+ New trigger");
    private final Button refreshBtn = new Button("Refresh");

    private final Label editorHeading = new Label("Select a trigger or create a new one");
    private final Label editorHint = new Label(
        "Each trigger defines when an Operation or Routine runs automatically. "
            + "Disabling a trigger stops future activation without interrupting already running work."
    );
    private final TextField nameField = new TextField();
    private final ComboBox<TriggerTypeDTO> typeBox = choice(TriggerTypeDTO::title, TriggerTypeDTO::className);
    private final Label typeDescription = new Label();

    private final ComboBox<String> eventBox = new ComboBox<>();
    private final Label eventDescription = new Label();
    private final VBox eventSection;

    private final ValueEditor genericConfig = new ValueEditor();

    private final TextField operationFilter = new TextField();
    private final CheckBox showAdvancedOps = new CheckBox("Show advanced building blocks");
    private final ComboBox<OperationDTO> operationBox;
    private final Label operationDescription = new Label();

    private final CheckBox useInput = new CheckBox("Supply configured input");
    private final ValueEditor inputEditor = new ValueEditor();
    private final CheckBox enabledCheck = new CheckBox("Enabled");

    private final Button saveBtn = new Button("Save trigger");
    private final Button toggleEnabledBtn = new Button("Disable");
    private final Button deleteBtn = new Button("Delete");
    private final Label problemLabel = new Label();
    private final VBox editorForm;
    private final Label status = new Label();

    private Discovery discovery;
    private List<OperationDTO> sortedOperations = List.of();
    private TriggerDTO editingTrigger;
    private boolean creatingNew;
    private boolean busy;
    private boolean populating;

    TriggerConfigurationView() {
        this(new DashboardOrganization());
    }

    TriggerConfigurationView(DashboardOrganization organization) {
        this.organization = organization == null ? new DashboardOrganization() : organization;
        this.operationBox = choice(
            op -> this.organization.displayName(op.className(), op.title()),
            OperationDTO::className
        );
        this.organization.addListener(() -> {
            bindings.refresh();
            if (discovery != null) {
                sortedOperations = discovery.operations().stream()
                    .sorted(Comparator.comparing(
                        op -> this.organization.displayName(op.className(), op.title()),
                        String.CASE_INSENSITIVE_ORDER
                    ))
                    .toList();
                filterOperationChoices(operationFilter.getText());
            }
        });

        newTriggerBtn.getStyleClass().add("primary-action");
        newTriggerBtn.setMinWidth(Region.USE_PREF_SIZE);
        newTriggerBtn.setOnAction(e -> startNewTrigger());

        refreshBtn.setMinWidth(Region.USE_PREF_SIZE);
        refreshBtn.setOnAction(e -> refresh());

        triggerFilter.setPromptText("Filter triggers…");
        triggerFilter.textProperty().addListener((o, prev, val) -> applyTriggerFilter(selectedId()));

        bindings.setPlaceholder(new Label("No triggers configured yet."));
        bindings.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(TriggerDTO trigger, boolean empty) {
                super.updateItem(trigger, empty);
                if (empty || trigger == null) {
                    setText(null);
                    setGraphic(null);
                    setTooltip(null);
                    return;
                }
                var toggle = new CheckBox();
                toggle.setSelected(trigger.enabled());
                toggle.setTooltip(new Tooltip(trigger.enabled() ? "Disable trigger" : "Enable trigger"));
                toggle.setOnAction(e -> {
                    e.consume();
                    toggleTriggerInline(trigger, toggle);
                });

                var nameLbl = new Label(trigger.name());
                nameLbl.setStyle("-fx-font-weight: bold;");

                var badge = new Label(trigger.enabled() ? "ON" : "OFF");
                badge.getStyleClass().addAll(
                    "result-summary-badge",
                    trigger.enabled() ? "badge-success" : "badge-neutral"
                );

                var topRow = new HBox(6, toggle, nameLbl, new Region(), badge);
                topRow.setAlignment(Pos.CENTER_LEFT);
                HBox.setHgrow(topRow.getChildren().get(2), Priority.ALWAYS);

                var subLbl = new Label(TriggerLabels.describeRule(
                    trigger, triggerTypeTitle(trigger), operationTitle(trigger)
                ));
                subLbl.getStyleClass().add("dashboard-muted");
                subLbl.setWrapText(true);

                var cell = new VBox(2, topRow, subLbl);
                cell.setPadding(new Insets(4, 2, 4, 2));
                cell.prefWidthProperty().bind(view.widthProperty().subtract(24));
                cell.setMaxWidth(Double.MAX_VALUE);
                setText(null);
                setGraphic(cell);
                String fullCfg = TriggerLabels.fullSummary(trigger);
                setTooltip(new Tooltip(
                    trigger.name()
                        + (fullCfg.isEmpty() ? "" : "\n" + fullCfg)
                        + "\n" + trigger.triggerClass() + " → " + trigger.operationClass()
                ));
            }
        });
        bindings.getSelectionModel().selectedItemProperty().addListener((o, prev, current) -> {
            if (populating || current == null) return;
            if (isFormDirty() && !confirmDiscard("Discard unsaved trigger changes?")) {
                populating = true;
                try {
                    if (prev != null) bindings.getSelectionModel().select(prev);
                    else bindings.getSelectionModel().clearSelection();
                } finally {
                    populating = false;
                }
                return;
            }
            creatingNew = false;
            loadTriggerIntoForm(current);
        });

        var railHeader = new FlowPane(6, 4, newTriggerBtn, refreshBtn);
        var rail = new VBox(8, railHeader, triggerFilter, bindings);
        rail.setPadding(new Insets(8));
        VBox.setVgrow(bindings, Priority.ALWAYS);

        editorHeading.getStyleClass().add("dashboard-heading");
        editorHint.getStyleClass().add("dashboard-muted");
        editorHint.setWrapText(true);

        nameField.setPromptText("e.g. Global hotkey Ctrl+Alt+T, Right-click summarize, or Inbox watcher");
        typeDescription.getStyleClass().add("dashboard-muted");
        typeDescription.setWrapText(true);

        eventBox.setEditable(true);
        eventBox.setMaxWidth(Double.MAX_VALUE);
        eventBox.setPromptText("Select or enter an event name");
        eventDescription.getStyleClass().add("dashboard-muted");
        eventDescription.setWrapText(true);
        eventBox.getEditor().textProperty().addListener((o, old, text) -> updateEventDescription(text));
        eventSection = new VBox(4, new Label("Event name"), eventBox, eventDescription);
        eventSection.setVisible(false);
        eventSection.managedProperty().bind(eventSection.visibleProperty());

        genericConfig.visibleProperty().bind(eventSection.visibleProperty().not().and(typeBox.valueProperty().isNotNull()));
        genericConfig.managedProperty().bind(genericConfig.visibleProperty());

        typeBox.valueProperty().addListener((o, old, selected) -> {
            if (!populating) onTypeChanged(selected);
        });

        operationFilter.setPromptText("Filter Operations & Routines…");
        operationFilter.textProperty().addListener((o, old, query) -> filterOperationChoices(query));
        showAdvancedOps.getStyleClass().add("dashboard-muted");
        showAdvancedOps.selectedProperty().addListener((o, old, show) -> filterOperationChoices(operationFilter.getText()));
        operationDescription.getStyleClass().add("dashboard-muted");
        operationDescription.setWrapText(true);
        operationBox.valueProperty().addListener((o, old, selected) -> {
            if (!populating) onOperationChanged(selected);
        });

        inputEditor.visibleProperty().bind(useInput.selectedProperty());
        inputEditor.managedProperty().bind(inputEditor.visibleProperty());

        saveBtn.getStyleClass().add("primary-action");
        saveBtn.setMinWidth(Region.USE_PREF_SIZE);
        saveBtn.setOnAction(e -> saveCurrent());

        toggleEnabledBtn.setMinWidth(Region.USE_PREF_SIZE);
        toggleEnabledBtn.setOnAction(e -> toggleSelectedEnabled());

        deleteBtn.setMinWidth(Region.USE_PREF_SIZE);
        deleteBtn.setOnAction(e -> deleteSelected());

        problemLabel.setWrapText(true);
        problemLabel.getStyleClass().add("dashboard-error-text");

        var actionRow = new FlowPane(8, 6, saveBtn, toggleEnabledBtn, deleteBtn);

        editorForm = new VBox(
            8,
            new Label("Name"), nameField,
            new Label("When (trigger source)"), typeBox, typeDescription,
            eventSection, genericConfig,
            new Label("Do (Operation or Routine)"), operationFilter, showAdvancedOps, operationBox, operationDescription,
            useInput, inputEditor,
            enabledCheck,
            actionRow,
            problemLabel
        );
        editorForm.setPadding(new Insets(8, 12, 12, 12));
        editorForm.setVisible(false);
        editorForm.managedProperty().bind(editorForm.visibleProperty());

        var editorTop = new VBox(3, editorHeading, editorHint);
        editorTop.setPadding(new Insets(8, 12, 4, 12));

        var editorScroll = new ScrollPane(editorForm);
        editorScroll.setFitToWidth(true);
        var editorPane = new BorderPane(editorScroll);
        editorPane.setTop(editorTop);

        var split = new SplitPane(rail, editorPane);
        split.setDividerPositions(0.36);

        status.setPadding(new Insets(4, 10, 6, 10));
        status.getStyleClass().add("dashboard-muted");
        status.setWrapText(true);

        setCenter(split);
        setBottom(status);
        updateControlStates();
    }

    void refresh() {
        if (busy) return;
        refresh(selectedId(), true);
    }

    private void refresh(UUID selectId) {
        refresh(selectId, false);
    }

    private void refresh(UUID selectId, boolean preserveDirty) {
        busy = true;
        updateControlStates();
        status.setText("Loading triggers…");
        var task = CoreRequest.createInspection(client -> new Discovery(
            client.getTriggers(),
            client.getTriggerTypes(),
            client.getOperations(),
            client.getDeclaredEvents()
        ));
        task.setOnSucceeded(event -> {
            discovery = task.getValue();
            sortedOperations = discovery.operations().stream()
                .sorted(Comparator.comparing(
                    op -> organization.displayName(op.className(), op.title()),
                    String.CASE_INSENSITIVE_ORDER
                ))
                .toList();

            populating = true;
            try {
                typeBox.getItems().setAll(discovery.types());
                eventBox.getItems().setAll(discovery.events().stream().map(DeclaredEventDTO::name).toList());
                applyTriggerFilter(selectId);
            } finally {
                populating = false;
            }
            filterOperationChoices(operationFilter.getText());

            busy = false;
            status.setText("");

            if (preserveDirty && isFormDirty()) {
                status.setText("Unsaved trigger edits preserved. Save or select another trigger to discard.");
                updateControlStates();
                return;
            }

            TriggerDTO current = bindings.getSelectionModel().getSelectedItem();
            if (current != null) {
                creatingNew = false;
                loadTriggerIntoForm(current);
            } else if (!creatingNew) {
                editingTrigger = null;
                editorForm.setVisible(false);
                editorHeading.setText(discovery.triggers().isEmpty()
                    ? "No triggers configured yet — click \"+ New trigger\""
                    : "Select a trigger to inspect or edit");
            }
            updateControlStates();
        });
        task.setOnFailed(event -> {
            busy = false;
            discovery = null;
            status.setText("Core is not reachable. Start Core from Home to manage triggers.");
            updateControlStates();
        });
        start(task);
    }

    private void applyTriggerFilter(UUID selectId) {
        if (discovery == null) return;
        String needle = triggerFilter.getText() == null ? "" : triggerFilter.getText().strip().toLowerCase(Locale.ROOT);
        var filtered = discovery.triggers().stream()
            .filter(t -> needle.isEmpty()
                || t.name().toLowerCase(Locale.ROOT).contains(needle)
                || TriggerLabels.sourceSummary(t).toLowerCase(Locale.ROOT).contains(needle)
                || operationTitle(t).toLowerCase(Locale.ROOT).contains(needle)
                || t.operationClass().toLowerCase(Locale.ROOT).contains(needle))
            .toList();
        bindings.getItems().setAll(filtered);
        if (selectId != null) {
            filtered.stream().filter(t -> selectId.equals(t.id())).findFirst()
                .ifPresent(bindings.getSelectionModel()::select);
        } else if (!filtered.isEmpty() && !creatingNew) {
            bindings.getSelectionModel().selectFirst();
        }
    }

    private void startNewTrigger() {
        if (discovery == null || discovery.types().isEmpty() || sortedOperations.isEmpty()) return;
        if (isFormDirty() && !confirmDiscard("Discard unsaved trigger changes and start a new trigger?")) return;
        creatingNew = true;
        editingTrigger = null;
        populating = true;
        try {
            bindings.getSelectionModel().clearSelection();
            editorHeading.setText("New trigger");
            nameField.clear();
            typeBox.setDisable(false);
            typeBox.getSelectionModel().selectFirst();
            operationFilter.clear();
            operationBox.getSelectionModel().clearSelection();
            operationDescription.setText("");
            useInput.setSelected(false);
            enabledCheck.setSelected(true);
            problemLabel.setText("");
            editorForm.setVisible(true);
        } finally {
            populating = false;
        }
        filterOperationChoices("");
        onTypeChanged(typeBox.getValue());
        updateControlStates();
        nameField.requestFocus();
    }

    private void loadTriggerIntoForm(TriggerDTO trigger) {
        if (discovery == null || trigger == null) return;
        editingTrigger = trigger;
        populating = true;
        try {
            editorHeading.setText(trigger.name());
            nameField.setText(trigger.name());
            typeBox.setDisable(true);
            TriggerTypeDTO matchedType = discovery.types().stream()
                .filter(t -> t.className().equals(trigger.triggerClass()))
                .findFirst().orElse(null);
            typeBox.setValue(matchedType);

            operationFilter.clear();
            OperationDTO matchedOp = sortedOperations.stream()
                .filter(op -> op.className().equals(trigger.operationClass()))
                .findFirst().orElse(null);
            operationBox.setValue(matchedOp);

            useInput.setSelected(trigger.input() != null && !trigger.input().isNull());
            enabledCheck.setSelected(trigger.enabled());
            problemLabel.setText("");
            if (matchedType == null) {
                problemLabel.setText("Trigger type unavailable: " + trigger.triggerClass());
            } else if (matchedOp == null) {
                problemLabel.setText("Operation unavailable: " + trigger.operationClass()
                    + ". Select a discovered replacement and save.");
            }
            editorForm.setVisible(true);
        } finally {
            populating = false;
        }
        filterOperationChoices("");
        onTypeChanged(typeBox.getValue());
        onOperationChanged(operationBox.getValue());
        updateControlStates();
    }

    boolean isFormDirty() {
        if (!editorForm.isVisible()) return false;
        if (creatingNew) {
            if (!nameField.getText().isBlank() || operationBox.getValue() != null || useInput.isSelected()) {
                return true;
            }
            if (eventSection.isVisible()) {
                String currentEvent = eventBox.getEditor().getText();
                if (currentEvent != null && !currentEvent.isBlank()) return true;
            } else {
                try {
                    Object cfg = genericConfig.value();
                    if (cfg != null) {
                        JsonNode node = MAPPER.valueToTree(cfg);
                        if (node != null && !node.isNull() && (!node.isObject() || !node.isEmpty())) return true;
                    }
                } catch (RuntimeException invalidEdit) {
                    return true;
                }
            }
            return false;
        }
        if (editingTrigger == null) return false;
        if (!Objects.equals(nameField.getText().strip(), editingTrigger.name())) return true;
        if (enabledCheck.isSelected() != editingTrigger.enabled()) return true;
        OperationDTO selectedOp = operationBox.getValue();
        boolean savedOpAvailable = sortedOperations.stream()
            .anyMatch(op -> op.className().equals(editingTrigger.operationClass()));
        if (selectedOp == null) {
            if (savedOpAvailable) return true;
        } else if (!Objects.equals(selectedOp.className(), editingTrigger.operationClass())) {
            return true;
        }
        boolean hadInput = editingTrigger.input() != null && !editingTrigger.input().isNull();
        if (useInput.isSelected() != hadInput) return true;
        try {
            if (typeBox.getValue() != null) {
                FieldDTO eventField = declaredEventField(typeBox.getValue());
                if (eventField != null) {
                    JsonNode saved = editingTrigger.config() == null ? null : editingTrigger.config().get(eventField.name());
                    String savedEvent = saved == null || saved.isNull() ? "" : saved.asString();
                    String currentEvent = eventBox.getEditor().getText() == null ? "" : eventBox.getEditor().getText().strip();
                    if (!Objects.equals(currentEvent, savedEvent)) return true;
                } else {
                    JsonNode currentConfig = MAPPER.valueToTree(genericConfig.value());
                    JsonNode savedConfig = editingTrigger.config();
                    if (!Objects.equals(currentConfig, savedConfig)) return true;
                }
            }
            if (useInput.isSelected()) {
                JsonNode currentInput = MAPPER.valueToTree(inputEditor.value());
                if (!Objects.equals(currentInput, editingTrigger.input())) return true;
            }
        } catch (RuntimeException invalidEdit) {
            return true;
        }
        return false;
    }

    private boolean confirmDiscard(String message) {
        var discard = new ButtonType("Discard");
        var cancel = new ButtonType("Cancel", javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);
        var alert = new Alert(Alert.AlertType.CONFIRMATION, message, discard, cancel);
        alert.setTitle("Unsaved trigger changes");
        if (getScene() != null && getScene().getWindow() != null) alert.initOwner(getScene().getWindow());
        return alert.showAndWait().orElse(cancel) == discard;
    }

    private static FieldDTO declaredEventField(TriggerTypeDTO trigger) {
        if (trigger == null || trigger.configType() == null || trigger.configType().fields() == null) return null;
        var fields = trigger.configType().fields();
        if (fields.size() != 1) return null;
        FieldDTO field = fields.getFirst();
        return field.inputHint() == InputHint.EVENT ? field : null;
    }

    private void onTypeChanged(TriggerTypeDTO selected) {
        FieldDTO eventField = declaredEventField(selected);
        boolean isEvent = eventField != null;
        eventSection.setVisible(isEvent);
        if (selected == null) {
            typeDescription.setText("");
            return;
        }
        typeDescription.setText(selected.description() == null ? "" : selected.description());
        JsonNode existingConfig = editingTrigger != null && selected.className().equals(editingTrigger.triggerClass())
            ? editingTrigger.config() : null;
        if (isEvent) {
            JsonNode eventName = existingConfig == null ? null : existingConfig.get(eventField.name());
            String savedName = eventName == null || eventName.isNull() ? "" : eventName.asString();
            eventBox.setValue(savedName.isEmpty() ? null : savedName);
            eventBox.getEditor().setText(savedName);
            updateEventDescription(savedName);
        } else {
            genericConfig.show(selected.configType(), existingConfig);
        }
    }

    private void onOperationChanged(OperationDTO selected) {
        if (selected == null) {
            operationDescription.setText("");
            return;
        }
        operationDescription.setText(selected.description() == null ? "" : selected.description());
        JsonNode existingInput = editingTrigger != null && selected.className().equals(editingTrigger.operationClass())
            ? editingTrigger.input() : null;
        inputEditor.show(selected.inputType(), existingInput);
    }

    private void filterOperationChoices(String query) {
        if (populating) return;
        String needle = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
        boolean includeAdvanced = showAdvancedOps.isSelected() || !needle.isEmpty();
        OperationDTO current = operationBox.getValue();
        var filtered = sortedOperations.stream()
            .filter(op -> includeAdvanced || !op.advanced() || (current != null && op.className().equals(current.className())))
            .filter(op -> needle.isEmpty()
                || organization.displayName(op.className(), op.title()).toLowerCase(Locale.ROOT).contains(needle)
                || op.className().toLowerCase(Locale.ROOT).contains(needle)
                || (op.description() != null && op.description().toLowerCase(Locale.ROOT).contains(needle)))
            .toList();
        populating = true;
        try {
            operationBox.getItems().setAll(filtered);
            if (current != null && filtered.contains(current)) {
                operationBox.setValue(current);
            }
        } finally {
            populating = false;
        }
    }

    private void updateEventDescription(String raw) {
        if (discovery == null) return;
        String eventName = raw == null ? "" : raw.strip();
        String desc = discovery.events().stream()
            .filter(item -> item.name().equals(eventName))
            .map(item -> item.description() == null ? "" : item.description())
            .findFirst()
            .orElse(eventName.isEmpty() ? "" : "Custom event name (not yet declared by a frontend).");
        eventDescription.setText(desc);
    }

    private void saveCurrent() {
        Object configValue;
        Object inputValue;
        try {
            if (nameField.getText().isBlank() || typeBox.getValue() == null || operationBox.getValue() == null) {
                throw new IllegalArgumentException("Choose a trigger source and Operation and enter a name.");
            }
            if (eventSection.isVisible()) {
                String eventName = eventBox.getEditor().getText().strip();
                if (eventName.isEmpty()) throw new IllegalArgumentException("Enter an event name.");
                configValue = Map.of(declaredEventField(typeBox.getValue()).name(), eventName);
            } else {
                configValue = genericConfig.value();
            }
            inputValue = useInput.isSelected() ? inputEditor.value() : null;
        } catch (RuntimeException failure) {
            problemLabel.setText(failure.getMessage());
            return;
        }

        String newName = nameField.getText().strip();
        String triggerClass = typeBox.getValue().className();
        String operationClass = operationBox.getValue().className();
        boolean newEnabled = enabledCheck.isSelected();
        TriggerDTO existing = editingTrigger;

        busy = true;
        problemLabel.setText("Saving…");
        updateControlStates();

        var task = CoreRequest.create(client -> existing == null
            ? client.createTrigger(triggerClass, newName, operationClass, inputValue, configValue, newEnabled)
            : client.updateTrigger(existing.id(), newName, operationClass, inputValue, configValue, newEnabled));
        task.setOnSucceeded(e -> {
            creatingNew = false;
            busy = false;
            problemLabel.setText("");
            refresh(task.getValue().id());
        });
        task.setOnFailed(e -> {
            busy = false;
            problemLabel.setText(task.getException().getMessage());
            updateControlStates();
        });
        start(task);
    }

    private void toggleSelectedEnabled() {
        TriggerDTO trigger = editingTrigger;
        if (trigger == null) return;
        if (isFormDirty() && !confirmDiscard("Discard unsaved trigger changes?")) return;
        busy = true;
        updateControlStates();
        var task = CoreRequest.create(client -> client.setTriggerEnabled(trigger.id(), !trigger.enabled()));
        task.setOnSucceeded(e -> {
            busy = false;
            refresh(trigger.id());
        });
        task.setOnFailed(e -> {
            busy = false;
            problemLabel.setText(task.getException().getMessage());
            updateControlStates();
        });
        start(task);
    }

    private void deleteSelected() {
        TriggerDTO trigger = editingTrigger;
        if (trigger == null) return;
        var dialog = new Alert(
            Alert.AlertType.CONFIRMATION,
            "Delete trigger \"" + trigger.name() + "\"?",
            ButtonType.OK,
            ButtonType.CANCEL
        );
        if (getScene() != null) dialog.initOwner(getScene().getWindow());
        dialog.showAndWait().filter(ButtonType.OK::equals).ifPresent(button -> {
            busy = true;
            updateControlStates();
            var task = CoreRequest.create(client -> {
                client.deleteTrigger(trigger.id());
                return null;
            });
            task.setOnSucceeded(e -> {
                editingTrigger = null;
                creatingNew = false;
                busy = false;
                refresh(null);
            });
            task.setOnFailed(e -> {
                busy = false;
                problemLabel.setText(task.getException().getMessage());
                updateControlStates();
            });
            start(task);
        });
    }

    private UUID selectedId() {
        TriggerDTO selected = bindings.getSelectionModel().getSelectedItem();
        return selected == null ? null : selected.id();
    }

    private void updateControlStates() {
        boolean ready = discovery != null && !busy;
        newTriggerBtn.setDisable(!ready || discovery.types().isEmpty() || sortedOperations.isEmpty());
        refreshBtn.setDisable(busy);
        bindings.setDisable(busy);
        saveBtn.setDisable(!ready || !editorForm.isVisible());
        toggleEnabledBtn.setVisible(editingTrigger != null);
        toggleEnabledBtn.setManaged(editingTrigger != null);
        if (editingTrigger != null) {
            toggleEnabledBtn.setText(editingTrigger.enabled() ? "Disable" : "Enable");
            toggleEnabledBtn.setDisable(!ready);
        }
        deleteBtn.setVisible(editingTrigger != null);
        deleteBtn.setManaged(editingTrigger != null);
        deleteBtn.setDisable(!ready || editingTrigger == null);
    }

    private String triggerTypeTitle(TriggerDTO trigger) {
        if (discovery == null) return ClassNames.display(trigger.triggerClass());
        return discovery.types().stream()
            .filter(type -> type.className().equals(trigger.triggerClass()))
            .map(type -> label(type.title(), type.className()))
            .findFirst().orElse("Unavailable: " + trigger.triggerClass());
    }

    private String operationTitle(TriggerDTO trigger) {
        if (discovery == null) return organization.displayName(trigger.operationClass(), null);
        return discovery.operations().stream()
            .filter(op -> op.className().equals(trigger.operationClass()))
            .map(op -> organization.displayName(op.className(), op.title()))
            .findFirst().orElse("Unavailable: " + trigger.operationClass());
    }

    private static String label(String title, String identifier) {
        return title == null || title.isBlank() ? identifier : title;
    }

    private static <T> ComboBox<T> choice(Function<T, String> title, Function<T, String> identifier) {
        var box = new ComboBox<T>();
        box.setMaxWidth(Double.MAX_VALUE);
        box.setConverter(new StringConverter<>() {
            @Override public String toString(T item) {
                return item == null ? "" : label(title.apply(item), identifier.apply(item));
            }
            @Override public T fromString(String value) { return null; }
        });
        box.setCellFactory(list -> new ListCell<>() {
            @Override protected void updateItem(T item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : box.getConverter().toString(item));
                setTooltip(empty || item == null ? null : new Tooltip(identifier.apply(item)));
            }
        });
        return box;
    }

    private void toggleTriggerInline(TriggerDTO trigger, CheckBox toggle) {
        if (busy || trigger == null) {
            return;
        }
        boolean editingSame = editingTrigger != null && trigger.id().equals(editingTrigger.id());
        boolean preserveDirty = isFormDirty();
        if (editingSame && preserveDirty && !confirmDiscard("Discard unsaved trigger changes?")) {
            toggle.setSelected(trigger.enabled());
            return;
        }
        boolean desired = toggle.isSelected();
        busy = true;
        toggle.setDisable(true);
        updateControlStates();
        var task = CoreRequest.create(client -> client.setTriggerEnabled(trigger.id(), desired));
        task.setOnSucceeded(e -> {
            busy = false;
            problemLabel.setText("");
            if (!editingSame && preserveDirty) {
                refresh(selectedId(), true);
            } else {
                refresh(trigger.id());
            }
        });
        task.setOnFailed(e -> {
            busy = false;
            toggle.setSelected(!desired);
            toggle.setDisable(false);
            problemLabel.setText(task.getException().getMessage());
            updateControlStates();
        });
        start(task);
    }

    private static void start(Task<?> task) {
        CoreRequest.execute(task);
    }

    private static final class ValueEditor extends VBox {
        private final OperationInput input = new OperationInput();
        private final TextArea raw = new TextArea();
        private boolean useRaw;

        ValueEditor() {
            setSpacing(4);
            raw.setPromptText("JSON value");
            raw.setPrefRowCount(4);
        }

        void show(TypeDTO type, JsonNode value) {
            input.show(type);
            useRaw = !input.isSupported();
            if (!useRaw && value != null && !value.isNull()) {
                try {
                    input.restoreDraft(OperationInput.recordedDraft(type, value));
                } catch (IllegalArgumentException incompatible) {
                    useRaw = true;
                }
            }
            if (useRaw) {
                raw.setText(value == null ? "null" : MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(value));
                getChildren().setAll(new Label("Edit JSON (typed form unavailable)"), raw);
            } else {
                getChildren().setAll(input);
            }
        }

        Object value() {
            return useRaw ? MAPPER.readTree(raw.getText()) : input.getValue();
        }
    }
}
