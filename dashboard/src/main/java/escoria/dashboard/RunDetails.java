package escoria.dashboard;

import escoria.protocol.RunDTO;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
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

    private final Label message = new Label();
    private final RunLabels labels;
    private final Button reuseInput = new Button("Use recorded input");
    private RunDTO displayed;
    private Consumer<RunDTO> onReuseInput;

    private final ValueView input = new ValueView();
    private final ValueView output = new ValueView();
    private final ValueView checkpoint = new ValueView();

    private final VBox intermediate = new VBox(6);

    private final List<ValueView> intermediateViews =
        new ArrayList<>();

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

        exceptionSection = section("Failure details", exception, false);
        exceptionSection.managedProperty().bind(exceptionSection.visibleProperty());
        outputSection = section("Output", output, true);
        outputSection.managedProperty().bind(outputSection.visibleProperty());
        intermediateSection = section("Intermediate outputs", intermediate, true);
        intermediateSection.managedProperty().bind(intermediateSection.visibleProperty());
        message.setWrapText(true);
        message.setStyle("-fx-font-weight: bold;");
        reuseInput.managedProperty().bind(reuseInput.visibleProperty());
        reuseInput.setOnAction(event -> onReuseInput.accept(displayed));

        content = new VBox(
            8,
            exceptionSection,
            outputSection,
            intermediateSection,
            reuseInput,
            section("Run details", metadata, false),
            section("Input", input, false),
            section("Checkpoint", checkpoint, false)
        );

        var layout = new VBox(8, message, content);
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
        pane.setExpanded(expanded);
        return pane;
    }

    public void show(RunDTO run) {
        if (run == null) {
            clear();
            return;
        }
        displayed = run;
        reuseInput.setVisible(onReuseInput != null && run.input() != null);

        boolean failed = run.exception() != null;
        if (failed) {
            message.setText("Run failed");
        } else if (run.finishedAt() != null) {
            message.setText(run.output() == null ? "Completed without an output" : "Run completed");
        } else {
            message.setText(run.startedAt() == null ? "Run submitted" : "Run unfinished");
        }

        content.setVisible(true);
        content.setManaged(true);

        id.setText(run.id().toString());

        caller.setText(run.callerId() == null
            ? "Unspecified"
            : run.callerId());

        operationClassName = run.operationClass();
        operation.setText(labels.title(run.operationClass()));
        operation.setTooltip(new Tooltip(run.operationClass()));
        copyOperation.setDisable(false);
        copyOperation.setTooltip(new Tooltip("Copy " + run.operationClass()));

        started.setText(run.startedAt() == null
            ? "Not started"
            : run.startedAt().toString());

        finished.setText(run.finishedAt() == null
            ? "Unfinished"
            : run.finishedAt().toString());

        duration.setText(
            run.startedAt() == null || run.finishedAt() == null
                ? ""
                : Duration.between(
                    run.startedAt(),
                    run.finishedAt()
                ).toNanos() / 1_000_000.0 + " ms"
        );

        var operationInfo = labels.operation(operationClassName);
        input.show(run.input(), operationInfo == null ? null : operationInfo.inputType());
        output.show(run.output(), operationInfo == null ? null : operationInfo.outputType());
        outputSection.setVisible(run.output() != null);
        checkpoint.show(run.checkpoint());

        showIntermediate(run.intermediateOutputs());
        intermediateSection.setVisible(!run.intermediateOutputs().isEmpty());

        var failure = run.exception() == null
            ? ""
            : run.exception();

        if (!run.id().equals(displayedRun) || !failure.equals(exception.getText())) {
            exception.setText(failure);
            exceptionSection.setExpanded(failed);
            setVvalue(0);
        }
        exceptionSection.setVisible(failed);
        displayedRun = run.id();
    }

    private void showIntermediate(List<JsonNode> values) {
        while (intermediateViews.size() > values.size()) {
            intermediateViews.removeLast();
            intermediate.getChildren().removeLast();
        }

        for (int i = 0; i < values.size(); i++) {
            if (i == intermediateViews.size()) {
                var view = new ValueView();

                intermediateViews.add(view);

                intermediate.getChildren().add(
                    section(
                        "Output " + (i + 1),
                        view,
                        false
                    )
                );
            }

            intermediateViews.get(i).show(values.get(i));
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

        showMessage("No Run selected.");
    }

    public void showMessage(String text) {
        displayed = null;
        displayedRun = null;
        content.setVisible(false);
        content.setManaged(false);

        message.setText(text);
        message.setVisible(true);
        message.setManaged(true);
    }

    public void setOnReuseInput(Consumer<RunDTO> action) {
        onReuseInput = action;
        reuseInput.setVisible(action != null && displayed != null && displayed.input() != null);
    }
}
