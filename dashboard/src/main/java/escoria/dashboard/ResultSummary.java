package escoria.dashboard;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;

import escoria.protocol.OperationDTO;
import escoria.protocol.RunDTO;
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
 * <p>Summarizes known shipped Operation and Family output contracts without modifying shared DTOs
 * or hiding the exact underlying JSON in {@link ValueView}.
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
                    + summarizeValue(intermediates.getLast()).headline();
            return new Summary(
                queued ? Tone.NEUTRAL : Tone.WARNING,
                stateBadge,
                stateHeadline,
                extra,
                method,
                ""
            );
        }

        if (run.output() == null) {
            String extra = intermediates.isEmpty()
                ? "This Operation completed without producing a return value."
                : "Intermediate outputs (" + intermediates.size() + "): latest — "
                    + summarizeValue(intermediates.getLast()).headline();
            return new Summary(Tone.NEUTRAL, "No output", "Completed without an output", extra, method, "");
        }

        var valueSummary = summarizeValue(run.output());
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

    private static ValueSummary summarizeValue(JsonNode output) {
        if (output == null || output.isNull()) {
            return new ValueSummary(Tone.NEUTRAL, "No output", "Completed without an output", "", "");
        }
        if (output.isObject()) {
            if (output.has("matches") && output.get("matches").isArray() && output.has("totalWeight")) {
                return summarizePairAssignment(output);
            }
            if (output.has("matches") && output.get("matches").isArray()) {
                return summarizeRank(output);
            }
            if (output.has("score") && output.size() == 1 && output.get("score").isNumber()) {
                return new ValueSummary(
                    Tone.SUCCESS,
                    "Similarity",
                    "Similarity score: " + formatScoreNode(output.get("score")),
                    "",
                    "Scores in [0.0, 1.0] are method-specific similarity values, not universal probabilities."
                );
            }
            if (output.has("found") && output.has("value") && output.has("start") && output.has("end")) {
                return summarizeExtract(output);
            }
            if (output.has("verdict") && output.has("explanation") && output.has("score")) {
                return summarizeEvidenceEvaluate(output);
            }
            if (output.has("verdict") && output.has("explanation") && !output.has("score")) {
                return summarizeStructuredPredicate(output);
            }
            if (output.has("abstained") && output.has("label") && output.has("score")) {
                return summarizeClassify(output);
            }
            if (output.has("status") && (output.has("optionId") || output.has("ambiguousIds"))) {
                return summarizeOptionResolve(output);
            }
            if (output.has("text") && output.has("boxes") && output.get("boxes").isArray()) {
                return summarizeOcr(output);
            }
            if (output.has("pages") && output.get("pages").isArray()) {
                return summarizeDocumentPages(output);
            }
            if (output.has("transcript") && output.has("words") && output.get("words").isArray()) {
                return summarizeSpeech(output);
            }
            if (output.has("groups") && output.get("groups").isArray()) {
                return summarizeCluster(output);
            }
            if (output.has("unchanged") && output.has("inserted") && output.has("deleted") && output.has("edits")) {
                return summarizeLineDiff(output);
            }
            if (output.has("count") && output.has("mean") && output.has("median")
                    && output.has("stdDev") && output.has("q1") && output.has("q3")) {
                return summarizeDescriptiveStats(output);
            }
            if (output.has("zScore") && output.has("modifiedZScore") && output.has("outsideIqr")) {
                return summarizeBaselineDeviation(output);
            }
            if (output.has("slope") && output.has("intercept") && output.has("rSquared")) {
                return summarizeLinearTrend(output);
            }
            if (output.has("name") && output.has("itemCount") && (output.has("kind") || output.has("dimensions"))) {
                return summarizePreparedState(output);
            }
            if (output.has("name") && output.has("exampleCount") && output.has("labels")) {
                return summarizeFittedModel(output);
            }
            if (output.has("name") && output.has("count") && output.has("iqr") && output.has("mad")) {
                return summarizeBaselineSummary(output);
            }
            if (output.has("scores") && output.get("scores").isArray()) {
                return summarizeScoreMatrix(output);
            }
            if (output.has("vectors") && output.has("dimensions") && output.has("modelId")) {
                return summarizeTextEncode(output);
            }
            var keys = new ArrayList<String>();
            for (var field : output.properties()) {
                keys.add(field.getKey());
            }
            String keyPreview = keys.isEmpty() ? "empty object" : String.join(", ", keys.subList(0, Math.min(6, keys.size())))
                + (keys.size() > 6 ? ", …" : "");
            return new ValueSummary(
                Tone.SUCCESS,
                "Completed",
                "Object with " + output.size() + " field(s)",
                "Fields: " + keyPreview,
                ""
            );
        }
        if (output.isArray()) {
            return new ValueSummary(
                Tone.SUCCESS,
                "Completed",
                "List with " + output.size() + " item(s)",
                "",
                ""
            );
        }
        if (output.isString()) {
            String raw = output.asString("");
            return new ValueSummary(
                Tone.SUCCESS,
                "Completed",
                raw.isBlank() ? "Empty text" : preview(raw, 160),
                raw.length() > 160 ? raw.length() + " characters total." : "",
                ""
            );
        }
        return new ValueSummary(
            Tone.SUCCESS,
            "Completed",
            "Value: " + output.toString(),
            "",
            ""
        );
    }

    private static ValueSummary summarizeRank(JsonNode output) {
        JsonNode matches = output.get("matches");
        int count = matches.size();
        if (count == 0) {
            return new ValueSummary(
                Tone.WARNING,
                "0 matches",
                "No matches returned",
                "Matches list is empty.",
                "Scores are method-specific relevance values (not probabilities)."
            );
        }
        var lines = new ArrayList<String>();
        int limit = Math.min(3, count);
        for (int i = 0; i < limit; i++) {
            JsonNode match = matches.get(i);
            String score = formatScoreNode(match.get("score"));
            int index = match.path("index").asInt(i);
            String text = preview(match.path("text").asString(""), 90);
            lines.add("#" + (i + 1) + " (score " + score + ", idx " + index + ") — " + text);
        }
        if (count > limit) {
            lines.add("… and " + (count - limit) + " more match(es).");
        }
        return new ValueSummary(
            Tone.SUCCESS,
            count + " match" + (count == 1 ? "" : "es"),
            count + " ranked match" + (count == 1 ? "" : "es") + " — " + lines.getFirst(),
            String.join("\n", lines),
            "Scores are method-specific relevance values (not universal probabilities)."
        );
    }

    private static ValueSummary summarizePairAssignment(JsonNode output) {
        JsonNode matches = output.get("matches");
        int matched = matches.size();
        String total = formatScoreNode(output.get("totalWeight"));
        int unmatchedLeft = output.path("unmatchedLeft").size();
        int unmatchedRight = output.path("unmatchedRight").size();
        var lines = new ArrayList<String>();
        int limit = Math.min(3, matched);
        for (int i = 0; i < limit; i++) {
            JsonNode m = matches.get(i);
            lines.add(m.path("left").asString("") + " ↔ " + m.path("right").asString("")
                + " (weight " + formatScoreNode(m.get("weight")) + ")");
        }
        if (matched > limit) {
            lines.add("… and " + (matched - limit) + " more pair(s).");
        }
        if (unmatchedLeft > 0 || unmatchedRight > 0) {
            lines.add("Unmatched: " + unmatchedLeft + " left, " + unmatchedRight + " right.");
        }
        return new ValueSummary(
            matched == 0 ? Tone.WARNING : Tone.SUCCESS,
            matched + " pair" + (matched == 1 ? "" : "s"),
            matched + " matched pair(s) · total weight " + total,
            String.join("\n", lines),
            "Total weight is the sum of selected method-specific edge weights."
        );
    }

    private static ValueSummary summarizeExtract(JsonNode output) {
        boolean found = output.path("found").asBoolean(false);
        String value = output.path("value").asString("");
        int start = output.path("start").asInt(-1);
        int end = output.path("end").asInt(-1);
        String score = formatScoreNode(output.get("score"));
        if (!found) {
            return new ValueSummary(
                Tone.WARNING,
                "Not found",
                "Not found",
                "No matching span was extracted (score " + score + ").",
                "Score is method-specific (not a universal probability)."
            );
        }
        return new ValueSummary(
            Tone.SUCCESS,
            "Extracted",
            "Extracted: \"" + preview(value, 120) + "\"",
            "Span [" + start + ".." + end + ") · score " + score,
            "Score is method-specific (not a universal probability)."
        );
    }

    private static ValueSummary summarizeEvidenceEvaluate(JsonNode output) {
        String verdict = output.path("verdict").asString("UNRESOLVED");
        JsonNode scoreNode = output.get("score");
        boolean hasScore = scoreNode != null && !scoreNode.isNull();
        String scoreText = hasScore ? "score " + formatScoreNode(scoreNode) : "score absent (null)";
        String explanation = output.path("explanation").asString("");
        return new ValueSummary(
            verdictTone(verdict),
            verdict,
            verdict + " (" + scoreText + ")",
            explanation.isBlank() ? "No explanation provided." : explanation,
            "When present, score reflects the selected method's output and is not a shared probability scale."
        );
    }

    private static ValueSummary summarizeStructuredPredicate(JsonNode output) {
        String verdict = output.path("verdict").asString("UNRESOLVED");
        String explanation = output.path("explanation").asString("");
        return new ValueSummary(
            verdictTone(verdict),
            verdict,
            verdict,
            explanation.isBlank() ? "No explanation provided." : explanation,
            "Deterministic predicate evaluation produces a verdict and explanation (no numeric score)."
        );
    }

    private static ValueSummary summarizeClassify(JsonNode output) {
        boolean abstained = output.path("abstained").asBoolean(false);
        String label = output.path("label").asString("");
        String score = formatScoreNode(output.get("score"));
        if (abstained) {
            return new ValueSummary(
                Tone.WARNING,
                "Abstained",
                "Abstained — no unambiguous label chosen",
                "Score: " + score,
                "Scores in [0.0, 1.0] are method-specific values, not universal probabilities."
            );
        }
        return new ValueSummary(
            Tone.SUCCESS,
            "Classified",
            "Label: " + label + " (score " + score + ")",
            "",
            "Scores in [0.0, 1.0] are method-specific values, not universal probabilities."
        );
    }

    private static ValueSummary summarizeOptionResolve(JsonNode output) {
        String status = output.path("status").asString("UNRESOLVED");
        return switch (status) {
            case "SELECTED" -> {
                JsonNode optionId = output.get("optionId");
                String id = optionId == null || optionId.isNull() ? "" : optionId.asString("");
                yield new ValueSummary(Tone.SUCCESS, "Selected", "Selected option: " + id, "", "");
            }
            case "AMBIGUOUS" -> {
                JsonNode ids = output.path("ambiguousIds");
                int count = ids.isArray() ? ids.size() : 0;
                yield new ValueSummary(
                    Tone.WARNING,
                    "Ambiguous",
                    "Ambiguous (" + count + " competing options)",
                    count == 0 ? "" : "Competing IDs: " + joinStrings(ids, 8),
                    ""
                );
            }
            default -> new ValueSummary(
                Tone.WARNING,
                "Unresolved",
                "Unresolved — no option matched",
                "",
                ""
            );
        };
    }

    private static ValueSummary summarizeOcr(JsonNode output) {
        int boxCount = output.get("boxes").size();
        String language = output.path("language").asString("");
        String text = output.path("text").asString("");
        String langPart = language.isBlank() ? "" : " (" + language + ")";
        return new ValueSummary(
            text.isBlank() && boxCount == 0 ? Tone.WARNING : Tone.SUCCESS,
            "OCR",
            "OCR recognized " + boxCount + " word box(es)" + langPart,
            text.isBlank() ? "No text recognized." : preview(text, 240),
            "Word box confidence values are native Tesseract 0–100 scores."
        );
    }

    private static ValueSummary summarizeDocumentPages(JsonNode output) {
        JsonNode pages = output.get("pages");
        int totalPages = pages.size();
        int nativePages = 0;
        int ocrPages = 0;
        int totalBoxes = 0;
        String firstSnippet = "";
        for (JsonNode page : pages) {
            boolean isNative = page.path("hasNativeText").asBoolean(false);
            if (isNative) {
                nativePages++;
            } else {
                ocrPages++;
            }
            JsonNode boxes = page.get("boxes");
            if (boxes != null && boxes.isArray()) {
                totalBoxes += boxes.size();
            }
            if (firstSnippet.isEmpty()) {
                String pageText = page.path("text").asString("").strip();
                if (!pageText.isEmpty()) {
                    firstSnippet = "Page " + page.path("page").asInt(1) + ": " + preview(pageText, 220);
                }
            }
        }
        String boxPart = totalBoxes > 0 ? ", " + totalBoxes + " word box(es)" : "";
        return new ValueSummary(
            totalPages == 0 ? Tone.WARNING : Tone.SUCCESS,
            totalPages + " page" + (totalPages == 1 ? "" : "s"),
            totalPages + " page(s) (" + nativePages + " native, " + ocrPages + " scanned/blank" + boxPart + ")",
            firstSnippet.isEmpty() ? "No text extracted from pages." : firstSnippet,
            totalBoxes > 0 ? "OCR word box confidence values are native Tesseract 0–100 scores." : ""
        );
    }

    private static ValueSummary summarizeSpeech(JsonNode output) {
        String transcript = output.path("transcript").asString("");
        int wordCount = output.get("words").size();
        return new ValueSummary(
            transcript.isBlank() && wordCount == 0 ? Tone.WARNING : Tone.SUCCESS,
            wordCount + " word" + (wordCount == 1 ? "" : "s"),
            "Transcript (" + wordCount + " word(s))",
            transcript.isBlank() ? "No speech detected." : preview(transcript, 240),
            "Word confidence values are native Vosk recognizer scores."
        );
    }

    private static ValueSummary summarizeCluster(JsonNode output) {
        JsonNode groups = output.get("groups");
        int groupCount = groups.size();
        int totalItems = 0;
        var lines = new ArrayList<String>();
        for (int i = 0; i < groupCount; i++) {
            JsonNode group = groups.get(i);
            JsonNode indices = group.path("itemIndices");
            int size = indices.isArray() ? indices.size() : 0;
            totalItems += size;
            if (i < 3) {
                lines.add("Group " + group.path("groupId").asInt(i) + ": " + size + " item(s)");
            }
        }
        if (groupCount > 3) {
            lines.add("… and " + (groupCount - 3) + " more group(s).");
        }
        return new ValueSummary(
            groupCount == 0 ? Tone.WARNING : Tone.SUCCESS,
            groupCount + " group" + (groupCount == 1 ? "" : "s"),
            groupCount + " cluster group(s) covering " + totalItems + " item(s)",
            String.join("\n", lines),
            ""
        );
    }

    private static ValueSummary summarizeLineDiff(JsonNode output) {
        int unchanged = output.path("unchanged").asInt(0);
        int inserted = output.path("inserted").asInt(0);
        int deleted = output.path("deleted").asInt(0);
        int edits = output.path("edits").size();
        return new ValueSummary(
            Tone.SUCCESS,
            "Diff",
            unchanged + " unchanged, +" + inserted + " inserted, -" + deleted + " deleted",
            edits + " line edit record(s).",
            ""
        );
    }

    private static ValueSummary summarizeDescriptiveStats(JsonNode output) {
        long count = output.path("count").asLong(0);
        String mean = formatScoreNode(output.get("mean"));
        String median = formatScoreNode(output.get("median"));
        String min = formatScoreNode(output.get("min"));
        String max = formatScoreNode(output.get("max"));
        String stdDev = formatScoreNode(output.get("stdDev"));
        String q1 = formatScoreNode(output.get("q1"));
        String q3 = formatScoreNode(output.get("q3"));
        String mad = formatScoreNode(output.get("mad"));
        return new ValueSummary(
            Tone.SUCCESS,
            "n=" + count,
            "n=" + count + " · mean " + mean + " · median " + median,
            "min " + min + ", max " + max + ", stdDev " + stdDev + ", Q1 " + q1 + ", Q3 " + q3 + ", MAD " + mad,
            ""
        );
    }

    private static ValueSummary summarizeBaselineDeviation(JsonNode output) {
        boolean outside = output.path("outsideIqr").asBoolean(false);
        String z = formatScoreNode(output.get("zScore"));
        String modZ = formatScoreNode(output.get("modifiedZScore"));
        String bMean = formatScoreNode(output.get("baselineMean"));
        String bMed = formatScoreNode(output.get("baselineMedian"));
        return new ValueSummary(
            outside ? Tone.WARNING : Tone.SUCCESS,
            outside ? "Outside IQR" : "Within IQR",
            "z-score " + z + " · modified z " + modZ + (outside ? " · outside IQR" : " · within IQR"),
            "Baseline mean " + bMean + ", median " + bMed,
            ""
        );
    }

    private static ValueSummary summarizeLinearTrend(JsonNode output) {
        String slope = formatScoreNode(output.get("slope"));
        String intercept = formatScoreNode(output.get("intercept"));
        String rSquared = formatScoreNode(output.get("rSquared"));
        return new ValueSummary(
            Tone.SUCCESS,
            "Linear trend",
            "slope " + slope + " · intercept " + intercept + " · R² " + rSquared,
            "",
            ""
        );
    }

    private static ValueSummary summarizePreparedState(JsonNode output) {
        String name = output.path("name").asString("");
        int count = output.path("itemCount").asInt(0);
        String detail;
        if (output.has("kind")) {
            detail = "Artifact kind: " + output.path("kind").asString("");
        } else {
            int dims = output.path("dimensions").asInt(0);
            String modelId = output.path("modelId").asString("");
            detail = "Dimensions: " + dims + (modelId.isBlank() ? "" : " · model " + preview(modelId, 16));
        }
        return new ValueSummary(
            Tone.SUCCESS,
            "Prepared",
            "Prepared '" + name + "' (" + count + " item(s))",
            detail,
            ""
        );
    }

    private static ValueSummary summarizeFittedModel(JsonNode output) {
        String name = output.path("name").asString("");
        int count = output.path("exampleCount").asInt(0);
        JsonNode labels = output.path("labels");
        int labelCount = labels.isArray() ? labels.size() : 0;
        return new ValueSummary(
            Tone.SUCCESS,
            "Fitted",
            "Fitted model '" + name + "' (" + count + " example(s), " + labelCount + " label(s))",
            labelCount == 0 ? "" : "Labels: " + joinStrings(labels, 10),
            ""
        );
    }

    private static ValueSummary summarizeBaselineSummary(JsonNode output) {
        String name = output.path("name").asString("");
        long count = output.path("count").asLong(0);
        String mean = formatScoreNode(output.get("mean"));
        String median = formatScoreNode(output.get("median"));
        String stdDev = formatScoreNode(output.get("stdDev"));
        String iqr = formatScoreNode(output.get("iqr"));
        String mad = formatScoreNode(output.get("mad"));
        return new ValueSummary(
            Tone.SUCCESS,
            "Baseline saved",
            "Saved baseline '" + name + "' (n=" + count + ", mean " + mean + ", median " + median + ")",
            "stdDev " + stdDev + ", IQR " + iqr + ", MAD " + mad,
            ""
        );
    }

    private static ValueSummary summarizeScoreMatrix(JsonNode output) {
        JsonNode scores = output.get("scores");
        int rows = scores.size();
        int cols = rows > 0 && scores.get(0).isArray() ? scores.get(0).size() : 0;
        return new ValueSummary(
            Tone.SUCCESS,
            "Matrix",
            "Score matrix " + rows + " × " + cols,
            "",
            "Matrix scores in [0.0, 1.0] are method-specific similarity values, not universal probabilities."
        );
    }

    private static ValueSummary summarizeTextEncode(JsonNode output) {
        int count = output.get("vectors").size();
        int dims = output.path("dimensions").asInt(0);
        String modelId = output.path("modelId").asString("");
        return new ValueSummary(
            Tone.SUCCESS,
            "Encoded",
            "Encoded " + count + " vector(s) × " + dims + " dimensions",
            modelId.isBlank() ? "" : "Encoder model: " + preview(modelId, 20),
            ""
        );
    }

    private static Tone verdictTone(String verdict) {
        return switch (verdict) {
            case "SUPPORTED" -> Tone.SUCCESS;
            case "CONTRADICTED" -> Tone.DANGER;
            case "NEUTRAL" -> Tone.NEUTRAL;
            default -> Tone.WARNING;
        };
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

    private static String formatScoreNode(JsonNode node) {
        if (node == null || node.isNull()) {
            return "null";
        }
        if (node.isIntegralNumber()) {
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

    private static String joinStrings(JsonNode array, int limit) {
        var joiner = new StringJoiner(", ");
        int count = Math.min(limit, array.size());
        for (int i = 0; i < count; i++) {
            joiner.add(array.get(i).asString(""));
        }
        if (array.size() > limit) {
            joiner.add("… +" + (array.size() - limit));
        }
        return joiner.toString();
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
