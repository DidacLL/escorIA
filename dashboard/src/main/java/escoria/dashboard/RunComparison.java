package escoria.dashboard;

import escoria.protocol.OperationDTO;
import escoria.protocol.RunDTO;
import escoria.protocol.RunSummary;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.StringJoiner;
import java.util.UUID;
import java.util.function.Consumer;

import javafx.beans.binding.Bindings;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.TitledPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import tools.jackson.databind.JsonNode;

public class RunComparison extends BorderPane {

    private static final double MIN_SLOT_WIDTH = 380.0;
    private static final double PREF_SLOT_WIDTH = 440.0;

    private record LoadedRuns(List<RunSummary> runs, List<OperationDTO> operations) {}

    record ComparedSlot(String label, RunDTO run, OperationDTO operation) {}

    private static final class RunSlot {
        final Label title = new Label();
        final Button remove = new Button("Remove");
        final ComboBox<RunSummary> selector = new ComboBox<>();
        final RunDetails details;
        final VBox container;
        RunDTO loadedRun;
        long inspectGeneration;
        boolean removed;

        RunSlot(RunLabels labels) {
            this.details = new RunDetails(labels);
            this.details.setMinWidth(0);
            this.details.setMinHeight(0);

            this.title.setStyle("-fx-font-weight: bold;");
            this.remove.setMinWidth(Region.USE_PREF_SIZE);
            this.remove.managedProperty().bind(this.remove.visibleProperty());

            var spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            var header = new HBox(8, this.title, spacer, this.remove);
            header.setAlignment(Pos.CENTER_LEFT);

            this.container = new VBox(8, header, this.selector, this.details);
            this.container.setMinWidth(MIN_SLOT_WIDTH);
            this.container.setPrefWidth(PREF_SLOT_WIDTH);
            this.container.setMaxWidth(Double.MAX_VALUE);
            this.container.setMinHeight(0);
            VBox.setVgrow(this.details, Priority.ALWAYS);
            HBox.setHgrow(this.container, Priority.ALWAYS);
        }
    }

    private final List<RunSummary> allRuns = new ArrayList<>();
    private final ComboBox<String> familyFilter = new ComboBox<>();
    private final ComboBox<String> operationFilter = new ComboBox<>();
    private final ComboBox<String> stateFilter = new ComboBox<>();
    private final TextField search = new TextField();
    private final Label matchCount = new Label();

    private final RunLabels labels;
    private final List<RunSlot> slots = new ArrayList<>();
    private final HBox slotsBox = new HBox(10);
    private final ScrollPane slotsScroll = new ScrollPane(slotsBox);

    private final GridPane summaryTable = new GridPane();
    private final Label inputs = new Label();
    private final Label outputs = new Label();
    private final Label methodNote = new Label();
    private final Label status = new Label();

    private final List<UUID> pendingRunIds = new ArrayList<>();
    private Consumer<RunDTO> onReuseInput;
    private Consumer<JsonNode> onReuseValue;
    private boolean updatingSelectors;
    private boolean loadingRuns;
    private boolean reloadRequested;
    private boolean observing;

    public RunComparison() {
        this(null, null);
    }

    public RunComparison(Consumer<RunDTO> reuseInput) {
        this(reuseInput, null);
    }

    RunComparison(Consumer<RunDTO> reuseInput, DashboardOrganization organization) {
        this.labels = new RunLabels(organization);
        this.onReuseInput = reuseInput;
        if (organization != null) {
            organization.addListener(() -> {
                if (!allRuns.isEmpty()) {
                    applyFilter();
                }
            });
        }

        var css = RunComparison.class.getResource("direct-use.css");
        if (css != null) {
            getStylesheets().add(css.toExternalForm());
        }

        familyFilter.setPromptText("All families");
        familyFilter.setCellFactory(view -> familyFilterCell());
        familyFilter.setButtonCell(familyFilterCell());
        familyFilter.valueProperty().addListener((o, previous, value) -> {
            if (!updatingSelectors) {
                applyFilter();
            }
        });

        var clearFamily = new Button("All");
        clearFamily.setMinWidth(Region.USE_PREF_SIZE);
        clearFamily.setTooltip(new Tooltip("Show Runs from all families"));
        clearFamily.setOnAction(event -> familyFilter.setValue(null));

        operationFilter.setPromptText("All Operations");
        operationFilter.setCellFactory(view -> operationFilterCell());
        operationFilter.setButtonCell(operationFilterCell());
        operationFilter.valueProperty().addListener((o, previous, value) -> {
            if (!updatingSelectors) {
                applyFilter();
            }
        });

        var clearOperation = new Button("All");
        clearOperation.setMinWidth(Region.USE_PREF_SIZE);
        clearOperation.setTooltip(new Tooltip("Show all Operations"));
        clearOperation.setOnAction(event -> operationFilter.setValue(null));

        stateFilter.getItems().addAll("All states", "Completed", "Failed", "Unfinished");
        stateFilter.setValue("All states");
        stateFilter.valueProperty().addListener((o, previous, value) -> {
            if (!updatingSelectors) {
                applyFilter();
            }
        });

        search.setPromptText("Filter by ID, Operation, caller, time");
        search.textProperty().addListener((o, previous, value) -> applyFilter());

        var refresh = new Button("Refresh Runs");
        refresh.setMinWidth(Region.USE_PREF_SIZE);
        refresh.setOnAction(event -> refresh());

        var addRun = new Button("Add Run");
        addRun.setMinWidth(Region.USE_PREF_SIZE);
        addRun.setOnAction(event -> addSlot());

        var controls = new FlowPane(
            8, 6,
            refresh,
            addRun,
            familyFilter,
            clearFamily,
            operationFilter,
            clearOperation,
            stateFilter,
            search,
            matchCount
        );
        controls.setAlignment(Pos.CENTER_LEFT);
        controls.setPadding(new Insets(0, 0, 8, 0));

        configureSummaryTable();

        inputs.setWrapText(true);
        inputs.managedProperty().bind(inputs.visibleProperty());
        outputs.setWrapText(true);
        outputs.managedProperty().bind(outputs.visibleProperty());
        methodNote.getStyleClass().add("result-summary-note");
        methodNote.setWrapText(true);
        methodNote.managedProperty().bind(methodNote.visibleProperty());

        var summaryCard = new VBox(6, summaryTable, inputs, outputs, methodNote);
        summaryCard.getStyleClass().add("result-summary-card");
        var summaryPane = new TitledPane("Comparison summary", summaryCard);
        summaryPane.getStyleClass().add("direct-use-section");
        summaryPane.setExpanded(true);

        slotsBox.setFillHeight(true);
        slotsBox.setPadding(new Insets(4, 0, 4, 0));
        slotsBox.prefWidthProperty().bind(Bindings.createDoubleBinding(
            () -> Math.max(0.0, slotsScroll.getViewportBounds().getWidth()),
            slotsScroll.viewportBoundsProperty()
        ));

        slotsScroll.setFitToHeight(true);
        slotsScroll.setFitToWidth(false);
        slotsScroll.setMinWidth(0);
        slotsScroll.setMinHeight(0);

        addSlot();
        addSlot();

        setPadding(new Insets(8));
        setTop(new VBox(8, controls, summaryPane));
        setCenter(slotsScroll);
        setBottom(status);

        updateComparisonSummary();
    }

    public void setOnUseInput(Consumer<RunDTO> reuseInput) {
        this.onReuseInput = reuseInput;
        for (var slot : slots) {
            slot.details.setOnReuseInput(reuseInput);
        }
    }

    public void setOnReuseInput(Consumer<RunDTO> reuseInput) {
        setOnUseInput(reuseInput);
    }

    public void setOnReuseValue(Consumer<JsonNode> reuseValue) {
        this.onReuseValue = reuseValue;
        for (var slot : slots) {
            slot.details.setOnReuseValue(reuseValue);
        }
    }

    public void setObserving(boolean observing) {
        this.observing = observing;
        if (observing) {
            refresh();
        }
    }

    /** Brings a specific Run into Comparison (reusing an existing slot, filling an empty slot, or adding a new slot). */
    public void openRun(UUID runId) {
        if (runId == null) {
            return;
        }
        boolean alreadyPresent = pendingRunIds.contains(runId) || slots.stream()
            .anyMatch(slot -> slot.selector.getValue() != null && runId.equals(slot.selector.getValue().id()));
        if (!alreadyPresent) {
            pendingRunIds.add(runId);
        }
        refresh();
    }

    private void configureSummaryTable() {
        summaryTable.setHgap(14);
        summaryTable.setVgap(4);

        var slotCol = new ColumnConstraints();
        slotCol.setMinWidth(Region.USE_PREF_SIZE);
        var opCol = new ColumnConstraints();
        opCol.setMinWidth(110);
        opCol.setHgrow(Priority.SOMETIMES);
        var stateCol = new ColumnConstraints();
        stateCol.setMinWidth(Region.USE_PREF_SIZE);
        var elapsedCol = new ColumnConstraints();
        elapsedCol.setMinWidth(Region.USE_PREF_SIZE);
        var interCol = new ColumnConstraints();
        interCol.setMinWidth(Region.USE_PREF_SIZE);
        var resultCol = new ColumnConstraints();
        resultCol.setMinWidth(140);
        resultCol.setHgrow(Priority.ALWAYS);

        summaryTable.getColumnConstraints().addAll(
            slotCol, opCol, stateCol, elapsedCol, interCol, resultCol
        );
    }

    private RunSlot addSlot() {
        var slot = new RunSlot(labels);
        slot.details.setOnReuseInput(onReuseInput);
        slot.details.setOnReuseValue(onReuseValue);
        configureSelector(slot.selector);

        slot.selector.valueProperty().addListener((o, previous, value) -> {
            if (!updatingSelectors) {
                inspect(slot);
            }
        });
        slot.remove.setOnAction(event -> removeSlot(slot));

        slots.add(slot);
        slotsBox.getChildren().add(slot.container);

        updatingSelectors = true;
        try {
            slot.selector.getItems().setAll(filteredRuns());
        } finally {
            updatingSelectors = false;
        }

        updateSlotChrome();
        updateComparisonSummary();
        return slot;
    }

    private void removeSlot(RunSlot slot) {
        if (slots.size() <= 2) {
            return;
        }
        slot.removed = true;
        slot.inspectGeneration++;
        slot.loadedRun = null;
        slots.remove(slot);
        slotsBox.getChildren().remove(slot.container);

        updateSlotChrome();
        updateComparisonSummary();
    }

    private void updateSlotChrome() {
        boolean canRemove = slots.size() > 2;
        for (int i = 0; i < slots.size(); i++) {
            var slot = slots.get(i);
            slot.title.setText(slotLabel(i));
            slot.remove.setVisible(canRemove);
        }
    }

    static String slotLabel(int index) {
        int n = index;
        var letters = new StringBuilder();
        do {
            letters.insert(0, (char) ('A' + (n % 26)));
            n = (n / 26) - 1;
        } while (n >= 0);
        return "Run " + letters;
    }

    private ListCell<String> familyFilterCell() {
        return new ListCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : ClassNames.display(item));
                setTooltip(empty || item == null ? null : new Tooltip(item));
            }
        };
    }

    private ListCell<String> operationFilterCell() {
        return new ListCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : labels.title(item));
                setTooltip(empty || item == null ? null : new Tooltip(item));
            }
        };
    }

    private void configureSelector(ComboBox<RunSummary> selector) {
        selector.setPromptText("Select Run");
        selector.setMaxWidth(Double.MAX_VALUE);
        selector.setMinWidth(0);

        selector.setCellFactory(view -> runCell());
        selector.setButtonCell(runCell());
    }

    private ListCell<RunSummary> runCell() {
        return new ListCell<>() {
            @Override
            protected void updateItem(RunSummary run, boolean empty) {
                super.updateItem(run, empty);

                if (empty || run == null) {
                    setText(null);
                    setTooltip(null);
                    return;
                }
                String state = RunLabels.state(run);
                String shortId = run.id().toString().substring(0, 8);
                setText(
                    labels.title(run.operationClass())
                        + " | " + state
                        + (run.startedAt() == null ? "" : " | " + RunLabels.time(run.startedAt()))
                        + " | " + shortId
                );
                setTooltip(new Tooltip(
                    run.operationClass()
                        + "\nRun: " + run.id()
                        + (run.callerId() == null ? "" : "\nCalled by: " + run.callerId())
                ));
            }
        };
    }

    private List<RunSummary> filteredRuns() {
        var selectedFamily = familyFilter.getValue();
        var selectedOperation = operationFilter.getValue();
        var selectedState = stateFilter.getValue();
        var query = search.getText() == null ? "" : search.getText().strip().toLowerCase(Locale.ROOT);

        return allRuns.stream()
            .filter(run -> {
                if (selectedFamily == null) {
                    return true;
                }
                var op = labels.operation(run.operationClass());
                return op != null && op.families() != null && op.families().contains(selectedFamily);
            })
            .filter(run -> selectedOperation == null
                || selectedOperation.equals(run.operationClass()))
            .filter(run -> "All states".equals(selectedState)
                || selectedState == null
                || ("Unfinished".equals(selectedState)
                    ? (!run.failed() && run.finishedAt() == null)
                    : selectedState.equals(RunLabels.state(run))))
            .filter(run -> query.isEmpty()
                || run.id().toString().toLowerCase(Locale.ROOT).contains(query)
                || run.operationClass().toLowerCase(Locale.ROOT).contains(query)
                || labels.title(run.operationClass()).toLowerCase(Locale.ROOT).contains(query)
                || (run.callerId() != null && run.callerId().toLowerCase(Locale.ROOT).contains(query))
                || (run.startedAt() != null
                    && (RunLabels.time(run.startedAt()).contains(query)
                        || run.startedAt().toString().toLowerCase(Locale.ROOT).contains(query))))
            .toList();
    }

    private void applyFilter() {
        var filtered = filteredRuns();
        matchCount.setText(filtered.size() + " / " + allRuns.size() + " Runs");

        updatingSelectors = true;
        try {
            for (var slot : slots) {
                var current = slot.selector.getValue();
                slot.selector.getItems().setAll(filtered);
                slot.selector.setValue(current);
            }
        } finally {
            updatingSelectors = false;
        }
    }

    public void refresh() {
        if (loadingRuns) {
            reloadRequested = true;
            return;
        }
        loadingRuns = true;
        var task = CoreRequest.createInspection(client -> new LoadedRuns(client.getRunSummaries(), client.getOperations()));

        setDisable(true);
        status.setText("Loading Runs...");

        task.setOnSucceeded(event -> {
            loadingRuns = false;
            var runs = task.getValue().runs();
            var operationsMeta = task.getValue().operations();
            labels.update(operationsMeta);
            allRuns.clear();
            allRuns.addAll(runs);

            var selectedFamily = familyFilter.getValue();
            var families = operationsMeta.stream()
                .flatMap(op -> op.families() == null ? java.util.stream.Stream.<String>empty() : op.families().stream())
                .distinct()
                .sorted()
                .toList();

            var selectedOperation = operationFilter.getValue();
            var operations = runs.stream()
                .map(RunSummary::operationClass)
                .distinct()
                .sorted()
                .toList();

            var targetIds = new ArrayList<UUID>(slots.size());
            for (var slot : slots) {
                var current = slot.selector.getValue();
                targetIds.add(current == null ? null : current.id());
            }

            var availableIds = runs.stream()
                .map(RunSummary::id)
                .collect(java.util.stream.Collectors.toSet());

            var remainingPending = new ArrayList<UUID>();
            for (var pendingId : pendingRunIds) {
                if (reloadRequested && !availableIds.contains(pendingId)) {
                    remainingPending.add(pendingId);
                    continue;
                }
                if (targetIds.contains(pendingId)) {
                    continue;
                }
                int emptyIndex = targetIds.indexOf(null);
                if (emptyIndex >= 0) {
                    targetIds.set(emptyIndex, pendingId);
                } else {
                    addSlot();
                    targetIds.add(pendingId);
                }
            }
            pendingRunIds.clear();
            pendingRunIds.addAll(remainingPending);

            updatingSelectors = true;
            try {
                familyFilter.getItems().setAll(families);
                familyFilter.setValue(
                    families.contains(selectedFamily) ? selectedFamily : null
                );

                operationFilter.getItems().setAll(operations);
                operationFilter.setValue(
                    operations.contains(selectedOperation) ? selectedOperation : null
                );

                for (int i = 0; i < slots.size(); i++) {
                    var targetId = targetIds.get(i);
                    slots.get(i).selector.setValue(targetId == null ? null : runs.stream()
                        .filter(run -> run.id().equals(targetId))
                        .findFirst()
                        .orElse(null));
                }
            } finally {
                updatingSelectors = false;
            }

            applyFilter();

            setDisable(false);
            status.setText("");

            for (var slot : List.copyOf(slots)) {
                inspect(slot);
            }

            if (reloadRequested) {
                reloadRequested = false;
                refresh();
            }
        });

        task.setOnFailed(event -> {
            loadingRuns = false;
            reloadRequested = false;
            setDisable(false);
            status.setText(task.getException().toString());
        });

        CoreRequest.execute(task);
    }

    private void inspect(RunSlot slot) {
        if (slot.removed) {
            return;
        }
        long generation = ++slot.inspectGeneration;
        var selected = slot.selector.getValue();

        if (selected == null) {
            slot.details.clear();
            slot.loadedRun = null;
            updateComparisonSummary();
            return;
        }

        var id = selected.id();
        if (slot.loadedRun == null || !id.equals(slot.loadedRun.id())) {
            slot.details.clear();
            slot.loadedRun = null;
            updateComparisonSummary();
        }

        var task = CoreRequest.createInspection(client -> client.getRun(id));

        task.setOnSucceeded(event -> {
            if (slot.removed || slot.inspectGeneration != generation) {
                return;
            }
            var current = slot.selector.getValue();
            if (current == null || !id.equals(current.id())) {
                return;
            }

            var run = task.getValue();
            if (run == null) {
                slot.details.showMessage("Run information not available.");
                slot.loadedRun = null;
                updateComparisonSummary();
                return;
            }

            slot.details.show(run);
            slot.loadedRun = run;
            updateComparisonSummary();
        });

        task.setOnFailed(event -> {
            if (slot.removed || slot.inspectGeneration != generation) {
                return;
            }
            var current = slot.selector.getValue();
            if (current != null && id.equals(current.id())) {
                slot.details.showMessage(task.getException().toString());
            }
        });

        CoreRequest.execute(task);
    }

    private void updateComparisonSummary() {
        summaryTable.getChildren().clear();
        addHeaderRow();

        var loadedSlots = new ArrayList<ComparedSlot>();
        for (int i = 0; i < slots.size(); i++) {
            var slot = slots.get(i);
            var run = slot.loadedRun;
            if (run != null) {
                loadedSlots.add(new ComparedSlot(
                    slotLabel(i),
                    run,
                    labels.operation(run.operationClass())
                ));
            }
        }

        Long fastestNanos = fastestElapsedNanos(loadedSlots);

        for (int i = 0; i < slots.size(); i++) {
            int row = i + 1;
            var slot = slots.get(i);
            String label = slotLabel(i);
            var run = slot.loadedRun;
            if (run == null) {
                String stateText = slot.selector.getValue() == null ? "No Run selected" : "Loading…";
                addSummaryRow(row, label, "—", stateText, "—", "—", "—");
                continue;
            }
            var op = labels.operation(run.operationClass());
            String opText = formatOperationAndFamilies(run, op, labels);
            String stateText = runState(run);
            String elapsedText = formatElapsedCell(run, fastestNanos);
            int intermediateCount = run.intermediateOutputs() == null ? 0 : run.intermediateOutputs().size();
            String resultText = formatKeyResult(run, op, labels);
            addSummaryRow(row, label, opText, stateText, elapsedText, String.valueOf(intermediateCount), resultText);
        }

        if (loadedSlots.size() < 2) {
            setLabel(inputs, "Select 2 or more Runs to compare recorded inputs, outputs, and timings.");
            setLabel(outputs, "");
            setLabel(methodNote, "");
            return;
        }

        setLabel(inputs, summarizeInputs(loadedSlots));
        setLabel(outputs, summarizeOutputs(loadedSlots));
        setLabel(methodNote, summarizeMethodContext(loadedSlots, labels));
    }

    private void addHeaderRow() {
        String[] headers = {"Slot", "Operation", "State", "Elapsed", "Intermediates", "Key result / Failure"};
        for (int col = 0; col < headers.length; col++) {
            var header = new Label(headers[col]);
            header.setStyle("-fx-font-weight: bold;");
            summaryTable.add(header, col, 0);
        }
    }

    private void addSummaryRow(
        int row,
        String slotText,
        String opText,
        String stateText,
        String elapsedText,
        String intermediateText,
        String resultText
    ) {
        var slotLabel = new Label(slotText);
        slotLabel.setStyle("-fx-font-weight: bold;");
        var opLabel = new Label(opText);
        opLabel.setWrapText(true);
        var stateLabel = new Label(stateText);
        var elapsedLabel = new Label(elapsedText);
        var interLabel = new Label(intermediateText);
        var resultLabel = new Label(resultText);
        resultLabel.setWrapText(true);

        summaryTable.addRow(row, slotLabel, opLabel, stateLabel, elapsedLabel, interLabel, resultLabel);
    }

    private static void setLabel(Label label, String text) {
        boolean visible = text != null && !text.isBlank();
        label.setText(visible ? text : "");
        label.setVisible(visible);
    }

    static String formatOperationAndFamilies(RunDTO run, OperationDTO op, RunLabels labels) {
        String title = labels.title(run.operationClass());
        if (op == null) {
            return title + " (undiscovered)";
        }
        if (op.families() == null || op.families().isEmpty()) {
            return title;
        }
        var joiner = new StringJoiner(", ");
        for (String family : op.families()) {
            joiner.add(ClassNames.display(family));
        }
        return title + " [" + joiner + "]";
    }

    static String runState(RunDTO run) {
        if (run.exception() != null) {
            return "Failed";
        }
        if (run.finishedAt() != null) {
            return "Completed";
        }
        return run.startedAt() == null ? "Queued" : "Unfinished";
    }

    static Long elapsedNanos(RunDTO run) {
        if (run == null || run.startedAt() == null || run.finishedAt() == null) {
            return null;
        }
        long nanos = Duration.between(run.startedAt(), run.finishedAt()).toNanos();
        return nanos < 0 ? null : nanos;
    }

    static Long fastestElapsedNanos(List<ComparedSlot> slots) {
        int validCount = 0;
        long min = Long.MAX_VALUE;
        for (var slot : slots) {
            Long nanos = elapsedNanos(slot.run());
            if (nanos != null) {
                validCount++;
                if (nanos < min) {
                    min = nanos;
                }
            }
        }
        return validCount >= 2 ? min : null;
    }

    static String formatElapsedCell(RunDTO run, Long fastestNanos) {
        Long nanos = elapsedNanos(run);
        if (nanos == null) {
            return run.finishedAt() == null
                ? (run.startedAt() == null ? "N/A (queued)" : "N/A (unfinished)")
                : "N/A (missing timestamp)";
        }
        String base = String.format(Locale.ROOT, "%.2f ms", nanos / 1_000_000.0);
        if (fastestNanos == null) {
            return base;
        }
        if (nanos.longValue() == fastestNanos.longValue()) {
            return base + " (fastest)";
        }
        double deltaMs = (nanos - fastestNanos) / 1_000_000.0;
        return base + String.format(Locale.ROOT, " (+%.2f ms)", deltaMs);
    }

    static String formatKeyResult(RunDTO run, OperationDTO op, RunLabels labels) {
        var summary = ResultSummary.summarize(run, op, labels.title(run.operationClass()));
        String badge = summary.badge();
        String headline = summary.headline();
        String combined;
        if (badge.isBlank()) {
            combined = headline;
        } else if (headline.startsWith(badge)) {
            combined = headline;
        } else {
            combined = badge + " — " + headline;
        }
        return preview(combined, 160);
    }

    static String summarizeInputs(List<ComparedSlot> slots) {
        if (slots.size() < 2) {
            return "";
        }
        var withInput = new ArrayList<ComparedSlot>();
        var withoutInput = new ArrayList<ComparedSlot>();
        for (var slot : slots) {
            if (slot.run().input() == null) {
                withoutInput.add(slot);
            } else {
                withInput.add(slot);
            }
        }
        if (withInput.isEmpty()) {
            return "Inputs: None of the selected Runs have a recorded input.";
        }
        if (!withoutInput.isEmpty()) {
            return "Inputs differ: no recorded input on " + joinSlotNames(withoutInput)
                + "; recorded input present on " + joinSlotNames(withInput) + ".";
        }

        JsonNode first = withInput.getFirst().run().input();
        boolean allEqual = true;
        for (int i = 1; i < withInput.size(); i++) {
            if (!Objects.equals(first, withInput.get(i).run().input())) {
                allEqual = false;
                break;
            }
        }
        if (allEqual) {
            return sameOperationClass(withInput)
                ? "Inputs match across all " + withInput.size() + " Runs."
                : "Inputs match (identical JSON across different Operations).";
        }

        return "Inputs: " + diffJsonValues("input", withInput.stream()
            .collect(LinkedHashMap::new, (map, s) -> map.put(s.label(), s.run().input()), Map::putAll));
    }

    static String summarizeOutputs(List<ComparedSlot> slots) {
        if (slots.size() < 2) {
            return "";
        }
        var withOutput = new ArrayList<ComparedSlot>();
        var withoutReasons = new ArrayList<String>();
        for (var slot : slots) {
            RunDTO run = slot.run();
            if (run.exception() != null) {
                withoutReasons.add(slot.label() + " (failed)");
            } else if (run.finishedAt() == null) {
                withoutReasons.add(slot.label() + " (unfinished)");
            } else if (run.output() == null) {
                withoutReasons.add(slot.label() + " (no output)");
            } else {
                withOutput.add(slot);
            }
        }

        if (withOutput.isEmpty()) {
            return "Outputs: N/A (failed / unfinished / no output) — " + String.join(", ", withoutReasons) + ".";
        }
        if (withOutput.size() == 1) {
            return "Outputs: N/A (failed / unfinished / no output) on " + String.join(", ", withoutReasons)
                + "; only " + withOutput.getFirst().label() + " produced an output.";
        }

        String prefix = withoutReasons.isEmpty()
            ? ""
            : "N/A (failed / unfinished / no output) on " + String.join(", ", withoutReasons) + "; ";

        JsonNode first = withOutput.getFirst().run().output();
        boolean allEqual = true;
        for (int i = 1; i < withOutput.size(); i++) {
            if (!Objects.equals(first, withOutput.get(i).run().output())) {
                allEqual = false;
                break;
            }
        }
        if (allEqual) {
            String target = withoutReasons.isEmpty()
                ? "all " + withOutput.size() + " Runs"
                : joinSlotNames(withOutput);
            return "Outputs: " + prefix + "outputs match across " + target + ".";
        }

        var values = new LinkedHashMap<String, JsonNode>();
        for (var slot : withOutput) {
            values.put(slot.label(), slot.run().output());
        }
        return "Outputs: " + prefix + diffJsonValues("output", values);
    }

    static String summarizeMethodContext(List<ComparedSlot> slots, RunLabels labels) {
        if (slots.size() < 2) {
            return "";
        }
        var operationClasses = new LinkedHashSet<String>();
        var operationNames = new LinkedHashSet<String>();
        var families = new LinkedHashSet<String>();
        var familyMemberships = new LinkedHashSet<java.util.Set<String>>();
        boolean hasUndiscovered = false;

        for (var slot : slots) {
            String opClass = slot.run().operationClass();
            operationClasses.add(opClass);
            operationNames.add(labels.title(opClass));
            OperationDTO op = slot.operation();
            if (op == null) {
                hasUndiscovered = true;
            } else if (op.families() != null) {
                familyMemberships.add(java.util.Set.copyOf(op.families()));
                for (String family : op.families()) {
                    families.add(ClassNames.display(family));
                }
            }
        }

        if (familyMemberships.size() > 1) {
            return "Method note: Selected Runs span different Families ("
                + String.join(", ", families)
                + "); compare the recorded values in light of each Operation's contract.";
        }
        if (operationClasses.size() > 1) {
            return "Method note: Comparing different methods ("
                + String.join(" vs ", operationNames)
                + "); compare the recorded values in light of each method's contract."
                + (hasUndiscovered ? " Some historical Operations are currently undiscovered." : "");
        }
        return "";
    }

    private static String diffJsonValues(String subject, Map<String, JsonNode> values) {
        boolean allObjects = values.values().stream().allMatch(JsonNode::isObject);
        boolean allArrays = values.values().stream().allMatch(JsonNode::isArray);
        boolean allScalars = values.values().stream().allMatch(node -> !node.isObject() && !node.isArray());

        if (allObjects) {
            var fieldSets = new LinkedHashMap<String, Set<String>>();
            for (var entry : values.entrySet()) {
                var keys = new LinkedHashSet<String>();
                for (var field : entry.getValue().properties()) {
                    keys.add(field.getKey());
                }
                fieldSets.put(entry.getKey(), keys);
            }
            Set<String> firstKeys = fieldSets.values().iterator().next();
            boolean identicalSchemas = fieldSets.values().stream().allMatch(keys -> keys.equals(firstKeys));
            if (!identicalSchemas) {
                var schemaSummary = new StringJoiner("; ");
                for (var entry : fieldSets.entrySet()) {
                    schemaSummary.add(entry.getKey() + " fields=[" + String.join(", ", entry.getValue()) + "]");
                }
                return "differing " + subject + " schemas (" + schemaSummary + ").";
            }

            var matching = new ArrayList<String>();
            var differing = new ArrayList<String>();
            var iterator = values.values().iterator();
            JsonNode first = iterator.next();
            for (String key : firstKeys) {
                JsonNode baseline = first.get(key);
                boolean fieldMatches = true;
                for (var node : values.values()) {
                    if (!Objects.equals(baseline, node.get(key))) {
                        fieldMatches = false;
                        break;
                    }
                }
                if (fieldMatches) {
                    matching.add(key);
                } else {
                    differing.add(key);
                }
            }
            return "matching fields: "
                + (matching.isEmpty() ? "none" : String.join(", ", matching))
                + "; differing fields: " + String.join(", ", differing) + ".";
        }

        if (allArrays) {
            int firstSize = values.values().iterator().next().size();
            boolean sameLength = values.values().stream().allMatch(node -> node.size() == firstSize);
            if (!sameLength) {
                var sizes = new StringJoiner(", ");
                for (var entry : values.entrySet()) {
                    sizes.add(entry.getKey() + "=" + entry.getValue().size());
                }
                return subject + " arrays differ in length (" + sizes + ").";
            }
            var differingIndices = new ArrayList<String>();
            JsonNode first = values.values().iterator().next();
            for (int i = 0; i < firstSize; i++) {
                JsonNode baseline = first.get(i);
                boolean indexMatches = true;
                for (var node : values.values()) {
                    if (!Objects.equals(baseline, node.get(i))) {
                        indexMatches = false;
                        break;
                    }
                }
                if (!indexMatches) {
                    differingIndices.add(String.valueOf(i));
                }
            }
            return subject + " arrays (length " + firstSize + ") differ at index(es): "
                + String.join(", ", differingIndices) + ".";
        }

        if (allScalars) {
            var previews = new StringJoiner(", ");
            for (var entry : values.entrySet()) {
                previews.add(entry.getKey() + "=" + formatScalarPreview(entry.getValue()));
            }
            return "scalar " + subject + " values differ (" + previews + ").";
        }

        var kinds = new StringJoiner(", ");
        for (var entry : values.entrySet()) {
            kinds.add(entry.getKey() + "=" + jsonKind(entry.getValue()));
        }
        return "differing " + subject + " schemas/value kinds (" + kinds + ").";
    }

    private static boolean sameOperationClass(List<ComparedSlot> slots) {
        if (slots.isEmpty()) {
            return true;
        }
        String first = slots.getFirst().run().operationClass();
        for (int i = 1; i < slots.size(); i++) {
            if (!Objects.equals(first, slots.get(i).run().operationClass())) {
                return false;
            }
        }
        return true;
    }

    private static String joinSlotNames(List<ComparedSlot> slots) {
        var joiner = new StringJoiner(", ");
        for (var slot : slots) {
            joiner.add(slot.label());
        }
        return joiner.toString();
    }

    private static String jsonKind(JsonNode node) {
        if (node.isObject()) return "object";
        if (node.isArray()) return "array";
        if (node.isString()) return "string";
        if (node.isNumber()) return "number";
        if (node.isBoolean()) return "boolean";
        if (node.isNull()) return "null";
        return "value";
    }

    private static String formatScalarPreview(JsonNode node) {
        if (node.isString()) {
            return "\"" + preview(node.asString(""), 40) + "\"";
        }
        return preview(node.toString(), 40);
    }

    private static String preview(String raw, int limit) {
        String singleLine = raw.replace('\r', ' ').replace('\n', ' ').strip();
        if (singleLine.length() <= limit) {
            return singleLine;
        }
        return singleLine.substring(0, limit) + "…";
    }
}
