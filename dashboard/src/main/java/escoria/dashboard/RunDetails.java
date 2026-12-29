package escoria.dashboard;

import escoria.protocol.OperationDTO;
import escoria.protocol.RunDTO;
import escoria.protocol.TypeDTO;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TitledPane;
import javafx.scene.control.Tooltip;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import tools.jackson.databind.JsonNode;

public class RunDetails extends ScrollPane {

    private final TextField id = new TextField();
    private final Label caller = new Label();
    private final Label operation = new Label();
    private final Button copyOperation = new Button("Copy");
    private final Label started = new Label();
    private final Label finished = new Label();
    private final Label duration = new Label();
    private String operationClassName;

    private final VBox outcomeBanner = new VBox(4);
    private final Label message = new Label();
    private final Label outcomeDuration = new Label();
    private final Label outcomeMeta = new Label();
    private final ResultSummary summary = new ResultSummary();

    private final RunLabels labels;
    private final Button reuseInput = new Button("Use recorded input");
    private RunDTO displayed;
    private OperationDTO displayedOperation;
    private Consumer<RunDTO> onReuseInput;
    private Consumer<JsonNode> onReuseValue;

    private final ValueView input = new ValueView();
    private final ValueView output = new ValueView();
    private final ValueView checkpoint = new ValueView();

    private final VBox intermediate = new VBox(6);
    private final List<ValueView> intermediateViews = new ArrayList<>();

    private final TextArea exception = new TextArea();
    private final TitledPane exceptionSection;
    private final TitledPane outputSection;
    private final TitledPane intermediateSection;
    private UUID displayedRun;

    private final VBox content;

    public RunDetails() {
        this(new RunLabels());
    }

    RunDetails(RunLabels labels) {
        this.labels = labels;

        var css = RunDetails.class.getResource("direct-use.css");
        if (css != null) {
            getStylesheets().add(css.toExternalForm());
        }
        getStyleClass().add("direct-use-details");

        var labelColumn = new ColumnConstraints();
        labelColumn.setMinWidth(Region.USE_PREF_SIZE);
        var valueColumn = new ColumnConstraints();
        valueColumn.setHgrow(Priority.ALWAYS);
        valueColumn.setMinWidth(0);

        var metadata = new GridPane();
        metadata.getColumnConstraints().addAll(labelColumn, valueColumn);
        metadata.setHgap(12);
        metadata.setVgap(6);

        id.setEditable(false);
        id.setMaxWidth(Double.MAX_VALUE);
        id.getStyleClass().add("direct-use-mono");
        id.setStyle("-fx-background-color: transparent; -fx-background-insets: 0; -fx-padding: 0;");

        caller.setWrapText(true);
        operation.setWrapText(true);
        started.setWrapText(true);
        finished.setWrapText(true);
        duration.setWrapText(true);

        copyOperation.setMinWidth(Region.USE_PREF_SIZE);
        copyOperation.setDisable(true);
        copyOperation.setOnAction(event -> {
            if (operationClassName != null) {
                var clip = new ClipboardContent();
                clip.putString(operationClassName);
                Clipboard.getSystemClipboard().setContent(clip);
            }
        });
        var operationRow = new HBox(8, operation, copyOperation);
        operationRow.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(operation, Priority.ALWAYS);

        metadata.addRow(0, new Label("Run"), id);
        metadata.addRow(1, new Label("Called by"), caller);
        metadata.addRow(2, new Label("Operation"), operationRow);
        metadata.addRow(3, new Label("Started"), started);
        metadata.addRow(4, new Label("Finished"), finished);
        metadata.addRow(5, new Label("Duration"), duration);

        exception.setEditable(false);
        exception.setWrapText(true);
        exception.setPrefRowCount(4);
        exception.setMinHeight(Region.USE_PREF_SIZE);
        exception.getStyleClass().add("direct-use-mono");

        exceptionSection = section("Failure details", exception, false);
        exceptionSection.managedProperty().bind(exceptionSection.visibleProperty());
        outputSection = section("Output", output, true);
        outputSection.managedProperty().bind(outputSection.visibleProperty());
        intermediateSection = section("Intermediate outputs", intermediate, true);
        intermediateSection.managedProperty().bind(intermediateSection.visibleProperty());

        message.setWrapText(true);
        message.getStyleClass().add("run-outcome-title");
        HBox.setHgrow(message, Priority.ALWAYS);

        outcomeDuration.getStyleClass().add("run-outcome-duration");
        outcomeDuration.setMinWidth(Region.USE_PREF_SIZE);
        outcomeDuration.managedProperty().bind(outcomeDuration.visibleProperty());

        outcomeMeta.setWrapText(true);
        outcomeMeta.getStyleClass().add("run-outcome-meta");
        outcomeMeta.managedProperty().bind(outcomeMeta.visibleProperty());

        var bannerHeader = new HBox(8, message, outcomeDuration, reuseInput);
        bannerHeader.setAlignment(Pos.CENTER_LEFT);
        outcomeBanner.getStyleClass().add("run-outcome-banner");
        outcomeBanner.getChildren().addAll(bannerHeader, outcomeMeta);

        reuseInput.setMinWidth(Region.USE_PREF_SIZE);
        reuseInput.managedProperty().bind(reuseInput.visibleProperty());
        reuseInput.setOnAction(event -> {
            if (onReuseInput != null && displayed != null) {
                onReuseInput.accept(displayed);
            }
        });

        content = new VBox(
            8,
            summary,
            exceptionSection,
            outputSection,
            intermediateSection,
            section("Technical details", metadata, false),
            section("Input", input, false),
            section("Checkpoint", checkpoint, false)
        );

        var layout = new VBox(8, outcomeBanner, content);
        layout.getStyleClass().add("direct-use-details-content");
        layout.setPadding(new Insets(8));

        setContent(layout);
        setFitToWidth(true);

        clear();
    }

    private TitledPane section(
        String title,
        javafx.scene.Node node,
        boolean expanded
    ) {
        var pane = new TitledPane(title, node);
        pane.getStyleClass().add("direct-use-section");
        pane.setExpanded(expanded);
        return pane;
    }

    public void show(RunDTO run) {
        if (run == null) {
            clear();
            return;
        }
        var operationInfo = labels.operation(run.operationClass());
        if (Objects.equals(displayed, run) && Objects.equals(displayedOperation, operationInfo)) {
            return;
        }

        displayed = run;
        displayedOperation = operationInfo;
        reuseInput.setVisible(onReuseInput != null && run.input() != null);

        boolean failed = run.exception() != null;
        String outcomeStyle;
        if (failed) {
            String firstLine = firstNonBlankLine(run.exception());
            message.setText(firstLine.isEmpty() ? "Run failed" : "Failed: " + firstLine);
            outcomeStyle = "run-outcome-failed";
        } else if (run.finishedAt() != null) {
            if (run.output() == null) {
                message.setText("Completed without an output");
                outcomeStyle = "run-outcome-empty";
            } else {
                message.setText("Run completed");
                outcomeStyle = "run-outcome-completed";
            }
        } else {
            message.setText(run.startedAt() == null ? "Run submitted" : "Run unfinished");
            outcomeStyle = "run-outcome-pending";
        }
        setOutcomeStyle(outcomeStyle);

        String title = labels.title(run.operationClass());
        String elapsed = formatDuration(run.startedAt(), run.finishedAt());
        if (!elapsed.isEmpty()) {
            outcomeDuration.setText(elapsed);
            outcomeDuration.setVisible(true);
        } else if (run.finishedAt() == null) {
            outcomeDuration.setText(run.startedAt() == null ? "Queued" : "Running");
            outcomeDuration.setVisible(true);
        } else {
            outcomeDuration.setText("");
            outcomeDuration.setVisible(false);
        }

        String callerLabel = run.callerId() == null ? "" : " · Called by " + run.callerId();
        summary.show(run, operationInfo);
        outcomeMeta.setText(title + callerLabel);
        outcomeMeta.setVisible(!summary.isVisible());

        content.setVisible(true);
        content.setManaged(true);

        id.setText(run.id().toString());
        caller.setText(run.callerId() == null ? "Unspecified" : run.callerId());

        operationClassName = run.operationClass();
        operation.setText(title);
        operation.setTooltip(new Tooltip(run.operationClass()));
        copyOperation.setDisable(false);
        copyOperation.setTooltip(new Tooltip("Copy " + run.operationClass()));

        started.setText(run.startedAt() == null ? "Not started" : run.startedAt().toString());
        finished.setText(run.finishedAt() == null ? "Unfinished" : run.finishedAt().toString());
        duration.setText(elapsed);

        TypeDTO inputType = operationInfo == null ? null : operationInfo.inputType();
        TypeDTO outputType = operationInfo == null ? null : operationInfo.outputType();

        input.show(run.input(), inputType);
        output.show(run.output(), outputType);
        outputSection.setVisible(run.output() != null);
        checkpoint.show(run.checkpoint());

        List<JsonNode> intermediates = run.intermediateOutputs() == null ? List.of() : run.intermediateOutputs();
        showIntermediate(intermediates, outputType);
        intermediateSection.setText("Intermediate outputs (" + intermediates.size() + ")");
        intermediateSection.setVisible(!intermediates.isEmpty());

        var failure = run.exception() == null ? "" : run.exception();
        if (!run.id().equals(displayedRun) || !failure.equals(exception.getText())) {
            exception.setText(failure);
            int lineCount = failure.isEmpty() ? 4 : (int) failure.lines().count();
            exception.setPrefRowCount(Math.clamp(lineCount, 4, 12));
            exceptionSection.setExpanded(failed);
            setVvalue(0);
        }
        exceptionSection.setVisible(failed);
        displayedRun = run.id();
    }

    private void showIntermediate(List<JsonNode> values, TypeDTO outputType) {
        while (intermediateViews.size() > values.size()) {
            intermediateViews.removeLast();
            intermediate.getChildren().removeLast();
        }

        for (int i = 0; i < values.size(); i++) {
            if (i == intermediateViews.size()) {
                var view = new ValueView();
                view.setOnReuseValue(onReuseValue);
                intermediateViews.add(view);
                intermediate.getChildren().add(section("Output " + (i + 1), view, false));
            }
            intermediateViews.get(i).show(values.get(i), outputType);
        }
    }

    public void clear() {
        id.setText("");
        caller.setText("");
        operationClassName = null;
        operation.setText("");
        operation.setTooltip(null);
        copyOperation.setDisable(true);
        copyOperation.setTooltip(null);
        started.setText("");
        finished.setText("");
        duration.setText("");

        input.show(null);
        output.show(null);
        checkpoint.show(null);

        intermediateViews.clear();
        intermediate.getChildren().clear();

        exception.clear();
        exceptionSection.setExpanded(false);
        summary.clear();

        showMessage("No Run selected.");
    }

    public void showMessage(String text) {
        displayed = null;
        displayedOperation = null;
        displayedRun = null;
        reuseInput.setVisible(false);
        summary.clear();
        content.setVisible(false);
        content.setManaged(false);

        message.setText(text);
        message.setVisible(true);
        message.setManaged(true);
        outcomeDuration.setText("");
        outcomeDuration.setVisible(false);
        outcomeMeta.setText("");
        outcomeMeta.setVisible(false);
        setOutcomeStyle("run-outcome-empty");
    }

    public void setOnReuseInput(Consumer<RunDTO> action) {
        onReuseInput = action;
        reuseInput.setVisible(action != null && displayed != null && displayed.input() != null);
    }

    public void setOnReuseValue(Consumer<JsonNode> action) {
        onReuseValue = action;
        output.setOnReuseValue(action);
        for (var view : intermediateViews) {
            view.setOnReuseValue(action);
        }
    }

    private void setOutcomeStyle(String activeStyle) {
        outcomeBanner.getStyleClass().removeAll(
            "run-outcome-completed",
            "run-outcome-failed",
            "run-outcome-pending",
            "run-outcome-empty"
        );
        if (activeStyle != null) {
            outcomeBanner.getStyleClass().add(activeStyle);
        }
    }

    private static String firstNonBlankLine(String text) {
        for (String line : text.split("\\R")) {
            String trimmed = line.strip();
            if (!trimmed.isEmpty()) {
                return trimmed;
            }
        }
        return "";
    }

    private static String formatDuration(Instant startedAt, Instant finishedAt) {
        if (startedAt == null || finishedAt == null) {
            return "";
        }
        double millis = Duration.between(startedAt, finishedAt).toNanos() / 1_000_000.0;
        if (millis >= 1000.0) {
            return String.format(Locale.ROOT, "%.2f s", millis / 1000.0);
        }
        return String.format(Locale.ROOT, "%.2f ms", millis);
    }
}
