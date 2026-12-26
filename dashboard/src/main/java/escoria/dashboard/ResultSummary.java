package escoria.dashboard;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;

import escoria.protocol.OperationDTO;
import escoria.protocol.RunDTO;
import escoria.protocol.TypeDTO;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import tools.jackson.databind.JsonNode;

/**
 * Human-readable summary of a Run's outcome, failure, intermediate state, and method context.
 *
 * <p>Summarizes any Operation or Routine output purely from its discovered {@link TypeDTO} and
 * {@link JsonNode} structure without hardcoding Operation names or field names.
 */
public class ResultSummary extends VBox {

    public enum Tone { SUCCESS, WARNING, DANGER, NEUTRAL }

    public record Summary(
        Tone tone,
        String badge,
        String headline,
        String details,
        String methodContext,
        String scoreNote
    ) {}

    private record ValueSummary(
        Tone tone,
        String badge,
        String headline,
        String details,
        String scoreNote
    ) {}

    private static final int HEADLINE_FIELD_LIMIT = 3;
    private static final int DETAIL_FIELD_LIMIT = 12;
    private static final int ARRAY_PREVIEW_LIMIT = 3;

    private final Label badge = new Label();
    private final Label headline = new Label();
    private final Label details = new Label();
    private final Label methodContext = new Label();
    private final Label scoreNote = new Label();

    public ResultSummary() {
        var css = ResultSummary.class.getResource("direct-use.css");
        if (css != null) {
            getStylesheets().add(css.toExternalForm());
        }
        getStyleClass().add("result-summary-card");
        setSpacing(6);

        badge.getStyleClass().addAll("result-summary-badge", "badge-neutral");
        badge.setMinWidth(Region.USE_PREF_SIZE);

        headline.getStyleClass().add("result-summary-headline");
        headline.setWrapText(true);
        HBox.setHgrow(headline, Priority.ALWAYS);

        var header = new HBox(8, badge, headline);
        header.setAlignment(Pos.CENTER_LEFT);

        details.getStyleClass().add("result-summary-body");
        details.setWrapText(true);

        methodContext.getStyleClass().add("result-summary-method");
        methodContext.setWrapText(true);

        scoreNote.getStyleClass().add("result-summary-note");
        scoreNote.setWrapText(true);

        for (var optional : List.of(details, methodContext, scoreNote)) {
            optional.managedProperty().bind(optional.visibleProperty());
            optional.setVisible(false);
        }

        getChildren().addAll(header, details, methodContext, scoreNote);
        clear();
    }

    public void show(RunDTO run, OperationDTO operation) {
        if (run == null) {
            clear();
            return;
        }
        var summary = summarize(run, operation);
        badge.setText(summary.badge());
        badge.getStyleClass().removeAll("badge-success", "badge-warning", "badge-danger", "badge-neutral");
        badge.getStyleClass().add(badgeClass(summary.tone()));

        headline.setText(summary.headline());
        setOptionalText(details, summary.details());
        setOptionalText(methodContext, summary.methodContext());
        setOptionalText(scoreNote, summary.scoreNote());

        setVisible(true);
        setManaged(true);
    }

    public void clear() {
        badge.setText("");
        headline.setText("");
        setOptionalText(details, "");
        setOptionalText(methodContext, "");
        setOptionalText(scoreNote, "");
        setVisible(false);
        setManaged(false);
    }

    public static Summary summarize(RunDTO run, OperationDTO operation) {
        return summarize(run, operation, null);
    }

    public static Summary summarize(RunDTO run, OperationDTO operation, String fallbackTitle) {
        if (run == null) {
            return new Summary(Tone.NEUTRAL, "", "", "", "", "");
        }
        String method = formatMethodContext(run, operation, fallbackTitle);
        TypeDTO outputType = operation == null ? null : operation.outputType();
        List<JsonNode> intermediates = run.intermediateOutputs() == null ? List.of() : run.intermediateOutputs();

        if (run.exception() != null) {
            String firstLine = firstNonBlankLine(run.exception());
            String failureHeadline = firstLine.isEmpty() ? "Failed" : "Failed: " + preview(firstLine, 220);
            String extra = intermediates.isEmpty() ? ""
                : "Published " + intermediates.size() + " intermediate output(s) before failure.";
            return new Summary(Tone.DANGER, "Failed", failureHeadline, extra, method, "");
        }

        if (run.finishedAt() == null) {
            boolean queued = run.startedAt() == null;
            String stateBadge = queued ? "Queued" : "Running";
            String stateHeadline = queued ? "Queued — waiting to start" : "Unfinished — execution in progress";
            String extra = intermediates.isEmpty() ? ""
                : "Intermediate outputs (" + intermediates.size() + "): latest — "
                    + summarizeValue(intermediates.getLast(), outputType).headline();
            return new Summary(
                queued ? Tone.NEUTRAL : Tone.WARNING,
                stateBadge,
                stateHeadline,
                extra,
                method,
                ""
            );
        }

        if (run.output() == null || run.output().isNull()) {
            String extra = intermediates.isEmpty()
                ? "This Operation completed without producing a return value."
                : "Intermediate outputs (" + intermediates.size() + "): latest — "
                    + summarizeValue(intermediates.getLast(), outputType).headline();
            return new Summary(Tone.NEUTRAL, "No output", "Completed without an output", extra, method, "");
        }

        var valueSummary = summarizeValue(run.output(), outputType);
        String combinedDetails = valueSummary.details();
        if (!intermediates.isEmpty()) {
            String interNote = "Intermediate outputs: " + intermediates.size() + ".";
            combinedDetails = combinedDetails == null || combinedDetails.isBlank()
                ? interNote
                : combinedDetails + "\n" + interNote;
        }
        return new Summary(
            valueSummary.tone(),
            valueSummary.badge(),
            valueSummary.headline(),
            combinedDetails == null ? "" : combinedDetails,
            method,
            valueSummary.scoreNote() == null ? "" : valueSummary.scoreNote()
        );
    }

    private static ValueSummary summarizeValue(JsonNode output, TypeDTO outputType) {
        if (output == null || output.isNull()) {
            return new ValueSummary(Tone.NEUTRAL, "No output", "Completed without an output", "", "");
        }
        if (output.isObject()) {
            return summarizeObject(output, outputType);
        }
        if (output.isArray()) {
            return summarizeArray(output);
        }
        if (output.isString()) {
            String raw = output.asString("");
            return new ValueSummary(
                Tone.SUCCESS,
                scalarBadge(outputType),
                raw.isBlank() ? "Empty text" : preview(raw, 160),
                raw.length() > 160 ? raw.length() + " characters total." : "",
                ""
            );
        }
        return new ValueSummary(
            Tone.SUCCESS,
            scalarBadge(outputType),
            formatScalar(output),
            "",
            ""
        );
    }

    private static ValueSummary summarizeObject(JsonNode output, TypeDTO outputType) {
        String badgeText = objectBadge(outputType);
        if (output.isEmpty()) {
            return new ValueSummary(Tone.SUCCESS, badgeText, "Empty object", "", "");
        }
        var entries = new ArrayList<String>();
        for (var field : output.properties()) {
            entries.add(field.getKey() + ": " + formatFieldSummary(field.getValue()));
        }
        int headlineCount = Math.min(HEADLINE_FIELD_LIMIT, entries.size());
        String headlineText = String.join(" · ", entries.subList(0, headlineCount));
        if (entries.size() > headlineCount) {
            headlineText += " · +" + (entries.size() - headlineCount) + " more";
        }
        String detailsText = "";
        if (entries.size() > HEADLINE_FIELD_LIMIT) {
            int limit = Math.min(DETAIL_FIELD_LIMIT, entries.size());
            var detailLines = new ArrayList<>(entries.subList(0, limit));
            if (entries.size() > limit) {
                detailLines.add("… and " + (entries.size() - limit) + " more field(s).");
            }
            detailsText = String.join("\n", detailLines);
        }
        return new ValueSummary(Tone.SUCCESS, badgeText, headlineText, detailsText, "");
    }

    private static ValueSummary summarizeArray(JsonNode array) {
        int count = array.size();
        String countText = count + " item(s)";
        if (count == 0) {
            return new ValueSummary(Tone.SUCCESS, "Completed", countText, "", "");
        }
        var previews = new ArrayList<String>();
        int limit = Math.min(ARRAY_PREVIEW_LIMIT, count);
        for (int i = 0; i < limit; i++) {
            previews.add(formatFieldSummary(array.get(i)));
        }
        String previewLine = String.join(", ", previews) + (count > limit ? ", …" : "");
        return new ValueSummary(
            Tone.SUCCESS,
            "Completed",
            countText + " — " + preview(previewLine, 160),
            "",
            ""
        );
    }

    private static String objectBadge(TypeDTO outputType) {
        if (outputType != null && outputType.name() != null && !outputType.name().isBlank()) {
            String display = ClassNames.display(outputType.name());
            if (!display.isBlank() && !"void".equalsIgnoreCase(display)) {
                return display;
            }
        }
        return "Output";
    }

    private static String scalarBadge(TypeDTO outputType) {
        if (outputType != null && outputType.name() != null && !outputType.name().isBlank()) {
            String name = outputType.name();
            if (outputType.enumValues() != null && !outputType.enumValues().isEmpty()) {
                return ClassNames.display(name);
            }
        }
        return "Completed";
    }

    private static String formatFieldSummary(JsonNode node) {
        if (node == null || node.isNull()) {
            return "null";
        }
        if (node.isArray()) {
            return node.size() + " item(s)";
        }
        if (node.isObject()) {
            return "{" + node.size() + " field(s)}";
        }
        if (node.isString()) {
            String raw = node.asString("");
            return raw.isBlank() ? "\"\"" : preview(raw, 80);
        }
        return formatScalar(node);
    }

    private static String formatMethodContext(RunDTO run, OperationDTO operation, String fallbackTitle) {
        String title = operation != null && operation.title() != null && !operation.title().isBlank()
            ? operation.title()
            : (fallbackTitle != null && !fallbackTitle.isBlank()
                ? fallbackTitle
                : ClassNames.display(run.operationClass()));
        var sb = new StringBuilder("Method: ").append(title);
        if (operation != null && operation.families() != null && !operation.families().isEmpty()) {
            var joiner = new StringJoiner(", ");
            for (String family : operation.families()) {
                joiner.add(ClassNames.display(family));
            }
            sb.append(" [").append(joiner).append("]");
        }
        if (operation != null && operation.description() != null && !operation.description().isBlank()) {
            sb.append(" — ").append(operation.description());
        }
        return sb.toString();
    }

    private static String formatScalar(JsonNode node) {
        if (node == null || node.isNull()) {
            return "null";
        }
        if (node.isIntegralNumber() || node.isBoolean()) {
            return node.toString();
        }
        if (node.isNumber()) {
            double val = node.asDouble();
            if (!Double.isFinite(val)) {
                return node.toString();
            }
            if (val == 0.0) {
                return "0";
            }
            double abs = Math.abs(val);
            if (abs >= 1e-4 && abs < 1e6) {
                String formatted = String.format(Locale.ROOT, "%.4f", val);
                int dot = formatted.indexOf('.');
                if (dot >= 0) {
                    int end = formatted.length();
                    while (end > dot + 2 && formatted.charAt(end - 1) == '0') {
                        end--;
                    }
                    formatted = formatted.substring(0, end);
                }
                return formatted;
            }
            return String.format(Locale.ROOT, "%.4g", val);
        }
        return node.toString();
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

    private static String preview(String raw, int limit) {
        String singleLine = raw.replace('\r', ' ').replace('\n', ' ').strip();
        if (singleLine.length() <= limit) {
            return singleLine;
        }
        return singleLine.substring(0, limit) + "…";
    }

    private static void setOptionalText(Label target, String value) {
        boolean visible = value != null && !value.isBlank();
        target.setText(visible ? value : "");
        target.setVisible(visible);
    }

    private static String badgeClass(Tone tone) {
        return switch (tone) {
            case SUCCESS -> "badge-success";
            case WARNING -> "badge-warning";
            case DANGER -> "badge-danger";
            case NEUTRAL -> "badge-neutral";
        };
    }
}
