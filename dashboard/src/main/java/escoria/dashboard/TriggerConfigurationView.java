package escoria.dashboard;

import escoria.protocol.DeclaredEventDTO;
import escoria.protocol.OperationDTO;
import escoria.protocol.TriggerDTO;
import escoria.protocol.TriggerTypeDTO;
import escoria.protocol.TypeDTO;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Edits established assistance bindings through the resident Core. */
final class TriggerConfigurationView extends BorderPane {
    private static final String EVENT_TRIGGER_CLASS = "escoria.core.EventTrigger";
    private record Discovery(List<TriggerDTO> triggers, List<TriggerTypeDTO> types,
                             List<OperationDTO> operations, List<DeclaredEventDTO> events) {}

    private final ListView<TriggerDTO> bindings = new ListView<>();
    private final Button add = new Button("Add trigger");
    private final Button edit = new Button("Edit");
    private final Button activation = new Button("Enable");
    private final Button remove = new Button("Delete");
    private final Button refresh = new Button("Refresh");
    private final Label status = new Label();
    private Discovery discovery;
    private boolean busy;

    TriggerConfigurationView() {
        bindings.setPlaceholder(new Label("No configured triggers"));
        bindings.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(TriggerDTO trigger, boolean empty) {
                super.updateItem(trigger, empty);
                if (empty || trigger == null) {
                    setText(null);
                    setTooltip(null);
                    return;
                }
                setText(trigger.name() + " · " + (trigger.enabled() ? "Enabled" : "Disabled")
                    + "\n" + triggerTypeTitle(trigger) + " → " + operationTitle(trigger));
                setTooltip(new Tooltip(trigger.operationClass()));
            }
        });
        var heading = new Label("Established assistance");
        heading.setStyle("-fx-font-weight: bold;");
        var hint = new Label("Each trigger has its own source, Operation or Routine, input and enabled state. "
            + "Disabling a trigger prevents future activation; already running work is independent.");
        hint.setWrapText(true);
        setTop(new VBox(8, heading, hint, new FlowPane(6, 6, add, edit, activation, remove, refresh)));
        setCenter(bindings);
        status.setWrapText(true);
        setBottom(status);
        setPadding(new Insets(10));
        BorderPane.setMargin(bindings, new Insets(8, 0, 8, 0));
        refresh.setOnAction(event -> refresh());
        add.setOnAction(event -> openEditor(null));
        edit.setOnAction(event -> openEditor(selected()));
        activation.setOnAction(event -> {
            TriggerDTO trigger = selected();
            if (trigger != null) {
                mutate(client -> client.setTriggerEnabled(trigger.id(), !trigger.enabled()), trigger.id());
            }
        });
        remove.setOnAction(event -> removeSelected());
        bindings.getSelectionModel().selectedItemProperty().addListener((o, previous, current) -> updateActions());
        updateActions();
    }

    void refresh() {
        if (busy) return;
        TriggerDTO trigger = selected();
        refresh(trigger == null ? null : trigger.id());
    }

    private void refresh(UUID selectId) {
        busy = true;
        updateActions();
        status.setText("Loading established assistance…");
        var task = CoreRequest.create(client -> new Discovery(client.getTriggers(), client.getTriggerTypes(),
            client.getOperations(), client.getDeclaredEvents()));
        task.setOnSucceeded(event -> {
            discovery = task.getValue();
            bindings.getItems().setAll(discovery.triggers());
            if (selectId != null) {
                discovery.triggers().stream().filter(trigger -> selectId.equals(trigger.id())).findFirst()
                    .ifPresent(bindings.getSelectionModel()::select);
            }
            busy = false;
            status.setText("");
            updateActions();
        });
        task.setOnFailed(event -> failed(task.getException()));
        start(task);
    }

    private TriggerDTO selected() {
        return bindings.getSelectionModel().getSelectedItem();
    }

    private void updateActions() {
        TriggerDTO trigger = selected();
        boolean available = discovery != null && !busy;
        boolean knownType = available && trigger != null && discovery.types().stream()
            .anyMatch(type -> type.className().equals(trigger.triggerClass()));
        boolean knownOperation = available && trigger != null && discovery.operations().stream()
            .anyMatch(operation -> operation.className().equals(trigger.operationClass()));
        add.setDisable(!available || discovery.types().isEmpty() || discovery.operations().isEmpty());
        edit.setDisable(!knownType || discovery.operations().isEmpty());
        edit.setTooltip(trigger != null && available && !knownType
            ? new Tooltip("The saved trigger type is unavailable.") : null);
        activation.setDisable(!available || trigger == null || (!knownType || !knownOperation) && !trigger.enabled());
        activation.setText(trigger != null && trigger.enabled() ? "Disable" : "Enable");
        activation.setTooltip(trigger != null && available && (!knownType || !knownOperation)
            ? new Tooltip("The saved trigger needs a discovered trigger type and Operation before it can be enabled.") : null);
        remove.setDisable(!available || trigger == null);
        refresh.setDisable(busy);
        bindings.setDisable(busy);
    }

    private void failed(Throwable failure) {
        busy = false;
        discovery = null;
        status.setText("Could not access trigger configuration: " + failure.getMessage());
        updateActions();
    }

    private void mutate(CoreRequest.Request<?> request, UUID selectId) {
        busy = true;
        updateActions();
        var task = CoreRequest.create(request);
        task.setOnSucceeded(event -> refresh(selectId));
        task.setOnFailed(event -> failed(task.getException()));
        start(task);
    }

    private void removeSelected() {
        TriggerDTO trigger = selected();
        if (trigger == null) return;
        var dialog = new Alert(Alert.AlertType.CONFIRMATION, "Delete trigger \"" + trigger.name() + "\"?",
            ButtonType.OK, ButtonType.CANCEL);
        if (getScene() != null) dialog.initOwner(getScene().getWindow());
        dialog.showAndWait().filter(ButtonType.OK::equals).ifPresent(button -> mutate(client -> {
            client.deleteTrigger(trigger.id());
            return null;
        }, null));
    }

    private void openEditor(TriggerDTO existing) {
        var dialog = new Dialog<ButtonType>();
        if (getScene() != null) dialog.initOwner(getScene().getWindow());
        dialog.setTitle(existing == null ? "Add trigger" : "Edit trigger");
        dialog.setResizable(true);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        var name = new TextField(existing == null ? "" : existing.name());
        var type = choice(discovery.types(), TriggerTypeDTO::title, TriggerTypeDTO::className);
        var operation = choice(discovery.operations(), OperationDTO::title, OperationDTO::className);
        var enabled = new CheckBox("Enabled");
        enabled.setSelected(existing == null || existing.enabled());
        var config = new ValueEditor();
        var input = new ValueEditor();
        var useInput = new CheckBox("Supply configured input");
        useInput.setSelected(existing != null && existing.input() != null);
        input.visibleProperty().bind(useInput.selectedProperty());
        input.managedProperty().bind(input.visibleProperty());
        var typeDescription = new Label();
        typeDescription.setWrapText(true);
        var operationDescription = new Label();
        operationDescription.setWrapText(true);
        var problem = new Label();
        problem.setWrapText(true);

        var events = new ComboBox<String>();
        events.getItems().setAll(discovery.events().stream().map(DeclaredEventDTO::name).toList());
        events.setEditable(true);
        events.setPromptText("Select or enter an event name");
        events.setMaxWidth(Double.MAX_VALUE);
        var eventDescription = new Label();
        eventDescription.setWrapText(true);
        events.getEditor().textProperty().addListener((o, old, selected) -> {
            String eventName = selected == null ? "" : selected.strip();
            String description = discovery.events().stream()
                .filter(item -> item.name().equals(eventName)).map(item -> item.description() == null ? "" : item.description())
                .findFirst().orElse(eventName.isEmpty() ? "" : "This event name has not been declared yet.");
            eventDescription.setText(description);
        });
        var eventHint = new Label("Event data may supply a compatible input or matching record fields. "
            + "Use configured input for values needed by the selected Operation.");
        eventHint.setWrapText(true);
        var eventBox = new VBox(4, new Label("Event name"), events, eventDescription, eventHint);
        eventBox.setVisible(false);
        eventBox.managedProperty().bind(eventBox.visibleProperty());
        config.visibleProperty().bind(eventBox.visibleProperty().not());
        config.managedProperty().bind(config.visibleProperty());

        type.valueProperty().addListener((o, old, selected) -> {
            eventBox.setVisible(selected != null && EVENT_TRIGGER_CLASS.equals(selected.className()));
            if (selected == null) return;
            typeDescription.setText(selected.description());
            JsonNode existingConfig = existing != null && selected.className().equals(existing.triggerClass())
                ? existing.config() : null;
            if (eventBox.isVisible()) {
                JsonNode eventName = existingConfig == null ? null : existingConfig.get("eventName");
                String savedName = eventName == null || eventName.isNull() ? "" : eventName.asString();
                events.setValue(savedName.isEmpty() ? null : savedName);
                events.getEditor().setText(savedName);
            } else {
                config.show(selected.configType(), existingConfig);
            }
        });
        operation.valueProperty().addListener((o, old, selected) -> {
            if (selected == null) return;
            operationDescription.setText(selected.description());
            input.show(selected.inputType(), existing != null && selected.className().equals(existing.operationClass())
                ? existing.input() : null);
        });
        if (existing != null) {
            type.setValue(discovery.types().stream().filter(item -> item.className().equals(existing.triggerClass()))
                .findFirst().orElse(null));
            operation.setValue(discovery.operations().stream().filter(item -> item.className().equals(existing.operationClass()))
                .findFirst().orElse(null));
            type.setDisable(true);
            if (type.getValue() == null) problem.setText("Trigger type unavailable: " + existing.triggerClass());
            else if (operation.getValue() == null) problem.setText("Operation unavailable: " + existing.operationClass()
                + ". Select a discovered replacement.");
        } else {
            type.getSelectionModel().selectFirst();
        }
        var form = new VBox(8, new Label("Name"), name, new Label("Trigger type"), type, typeDescription,
            eventBox, config, new Label("Operation or Routine"), operation, operationDescription,
            useInput, input, enabled, problem);
        form.setPadding(new Insets(8));
        var scroll = new ScrollPane(form);
        scroll.setFitToWidth(true);
        scroll.setPrefViewportWidth(520);
        scroll.setPrefViewportHeight(560);
        dialog.getDialogPane().setContent(scroll);

        var save = dialog.getDialogPane().lookupButton(ButtonType.OK);
        var cancel = dialog.getDialogPane().lookupButton(ButtonType.CANCEL);
        save.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            event.consume();
            Object configValue;
            Object inputValue;
            try {
                if (name.getText().isBlank() || type.getValue() == null || operation.getValue() == null) {
                    throw new IllegalArgumentException("Choose a trigger type and Operation and supply a name.");
                }
                if (eventBox.isVisible()) {
                    String eventName = events.getEditor().getText().strip();
                    if (eventName.isEmpty()) throw new IllegalArgumentException("Enter an event name.");
                    configValue = Map.of("eventName", eventName);
                } else {
                    configValue = config.value();
                }
                inputValue = useInput.isSelected() ? input.value() : null;
            } catch (RuntimeException failure) {
                problem.setText(failure.getMessage());
                return;
            }
            String newName = name.getText().strip();
            String triggerClass = type.getValue().className();
            String operationClass = operation.getValue().className();
            boolean newEnabled = enabled.isSelected();
            var task = CoreRequest.create(client -> existing == null
                ? client.createTrigger(triggerClass, newName, operationClass, inputValue, configValue, newEnabled)
                : client.updateTrigger(existing.id(), newName, operationClass, inputValue, configValue, newEnabled));
            form.setDisable(true);
            save.setDisable(true);
            cancel.setDisable(true);
            problem.setText("Saving…");
            dialog.setOnCloseRequest(close -> close.consume());
            task.setOnSucceeded(done -> {
                dialog.setOnCloseRequest(null);
                dialog.setResult(ButtonType.OK);
                dialog.close();
                refresh(task.getValue().id());
            });
            task.setOnFailed(done -> {
                dialog.setOnCloseRequest(null);
                form.setDisable(false);
                save.setDisable(false);
                cancel.setDisable(false);
                problem.setText(task.getException().getMessage());
            });
            start(task);
        });
        dialog.showAndWait();
    }

    private String triggerTypeTitle(TriggerDTO trigger) {
        if (discovery == null) return ClassNames.display(trigger.triggerClass());
        return discovery.types().stream().filter(type -> type.className().equals(trigger.triggerClass()))
            .map(type -> label(type.title(), type.className())).findFirst().orElse("Unavailable: " + trigger.triggerClass());
    }

    private String operationTitle(TriggerDTO trigger) {
        if (discovery == null) return ClassNames.display(trigger.operationClass());
        return discovery.operations().stream().filter(operation -> operation.className().equals(trigger.operationClass()))
            .map(operation -> label(operation.title(), operation.className())).findFirst().orElse("Unavailable: " + trigger.operationClass());
    }

    private static String label(String title, String identifier) {
        return title == null || title.isBlank() ? identifier : title;
    }

    private static <T> ComboBox<T> choice(List<T> values, Function<T, String> title, Function<T, String> identifier) {
        var box = new ComboBox<T>();
        box.getItems().setAll(values);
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

    private static void start(Task<?> task) {
        Thread.ofVirtual().name("Trigger configuration").start(task);
    }

    /** The same reflective input form used in Playground, with raw JSON for older or unsupported contracts. */
    private static final class ValueEditor extends VBox {
        private static final JsonMapper JSON = JsonMapper.builder().build();
        private final OperationInput input = new OperationInput();
        private final TextArea raw = new TextArea();
        private boolean useRaw;

        ValueEditor() {
            setSpacing(4);
            raw.setPromptText("JSON value");
            raw.setPrefRowCount(5);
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
                raw.setText(value == null ? "null" : JSON.writerWithDefaultPrettyPrinter().writeValueAsString(value));
                getChildren().setAll(new Label("Edit JSON (typed form unavailable)"), raw);
            } else {
                getChildren().setAll(input);
            }
        }

        Object value() {
            return useRaw ? JSON.readTree(raw.getText()) : input.getValue();
        }
    }
}
