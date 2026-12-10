package escoria.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import escoria.callable.semantic.EvidenceVerdict;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/** Presentation of actual call arguments and outcomes from execution.inspect. */
final class OutcomeView {
    private OutcomeView() {}

    static Node render(String operationId, JsonNode call, JsonNode catalog) {
        if (call.has("resultProblem")) return notice(display(call.get("resultProblem")));
        if (call.hasNonNull("exception")) return exception(call.path("exception"));
        if (!call.has("result")) return notice(state(call.path("state").asText()));
        var result = call.path("result");
        var input = call.path("input");
        if (operationId.equals("files.read-bytes") && result.isTextual()) {
            return section("Bytes (Base64)", value(result));
        }
        if (result.isNull() || result.isMissingNode()) return notice(summary(operationId, call));
        if (result.isTextual() && EvidenceVerdict.class.getName().equals(
                CallableTarget.operation(operationId).metadata(catalog).path("outputType").asText())) {
            return notice("Evidence assessment · " + result.asText());
        }
        if (result.has("completion") && result.has("stdout")) {
            return group(notice(summary(operationId, call)),
                    notice("PID " + display(result.path("pid")) + " · Process alive at return: "
                            + display(result.path("processAliveAtReturn"))),
                    captured("Standard output", result.path("stdout")),
                    captured("Standard error", result.path("stderr")));
        }
        if (result.has("target") && (operationId.equals("computer.file.open") || operationId.equals("computer.uri.open"))) {
            return notice(summary(operationId, call));
        }
        if (result.has("ref") && result.has("startedPid")) {
            return group(notice(summary(operationId, call)),
                    notice("Kind: " + display(result.at("/ref/kind"))
                            + " · Started PID: " + display(result.path("startedPid"))));
        }
        if (result.has("utf16Length") || result.has("selectedIndex")) return notice(summary(operationId, call));
        if (result.has("incompleteSources") && result.has("entries")) return applications(result);
        if (result.has("limitReached") && result.has("entries")) return files(result);
        if (result.has("path") && result.has("kind") && result.has("lastModified")) {
            return table(List.of(result), field("Path", "path"), field("Kind", "kind"),
                    field("Bytes", "sizeBytes"), field("Last modified", "lastModified"),
                    field("Last accessed", "lastAccess"), field("Created", "creationTime"));
        }
        if (result.has("parts")) return documents(result.path("parts"));
        if (result.has("edits") && input.has("before")) return diff(input, result.path("edits"));
        if (result.has("dpi") && rasterReference(result.path("image"))) {
            return group(notice("Source: " + source(result.path("source"))
                    + " · " + display(result.path("dpi")) + " DPI"), image(result.path("image"), List.of()));
        }
        if (rasterReference(result)) return image(result, List.of());
        if (result.has("words") && result.has("imageWidth")) {
            return recognition(result, input.path("image"));
        }
        if (result.has("words") && result.has("text")) return transcript(result);
        if (result.has("items") || result.has("hits")) return ranking(input, rankedRows(result));
        if (result.has("selectedId")) return choice(result, input);
        if (result.has("satisfied") && result.has("match")) return judgement(result, input.path("evidence"));
        if (result.has("spans")) return spans(result.path("spans"), input.path("sources"));
        if (result.has("excerpts")) {
            return group(section("Summary", value(result.path("text"))),
                    section("Verbatim excerpts", spans(result.path("excerpts"), input.path("sources"))));
        }
        if (result.has("text") && input.has("purpose") && input.has("text")) {
            return split(section("Original text", value(input.path("text"))),
                    section("Reformulated text", value(result.path("text"))));
        }
        if (result.has("text") && result.size() == 1) {
            var text = result.path("text");
            if (text.isNull() || text.asText().isEmpty()) return notice(summary(operationId, call));
            return value(text);
        }
        if (result.has("observedAt") && result.has("processes")) {
            return group(notice("Observed at " + display(result.path("observedAt"))),
                    table(rows(result.path("processes")), field("PID", "pid"), field("Command", "command"),
                            field("Start time", "startTime"), field("CPU time", "totalCpuTime")));
        }
        if (result.has("observedAt") && result.has("volumes")) return system(result);
        if (result.has("measure") && result.has("value")) {
            return table(List.of(result), field("Score measure", "measure"), field("Value", "value"));
        }
        if (result.has("label") && result.size() == 1) {
            return notice(result.path("label").isNull() ? "No label" : display(result.path("label")));
        }
        if (result.has("labels") && result.path("labels").isArray()) return model(result.path("labels"));
        if (result.has("count") && (result.has("value") || result.has("sum"))) {
            return table(List.of(result), field("Count", "count"), result.has("sum")
                    ? field("Exact sum", "sum") : field("Estimate", "value"));
        }
        if (result.has("pairs") && result.has("unmatchedLeft")) return matches(result);
        if (result.has("matches") && result.has("totalWeight")) {
            return group(notice("Total weight: " + display(result.path("totalWeight"))),
                    matches(result.path("matches")));
        }
        if (result.has("placements") && result.has("visitedNodes")) return allocation(result, input);
        if (result.has("role") && result.path("values").isArray()) {
            return group(notice(display(result.path("role")) + " · " + result.path("values").size()
                    + " vector dimensions"), raw(result.path("values")));
        }
        if (result.path("terms").isArray()) return list("Terms", result.path("terms"));
        if (result.isTextual() && result.textValue().isEmpty()) return notice(summary(operationId, call));
        return value(result);
    }

    static String summary(String operationId, JsonNode call) {
        if (call.has("resultProblem")) return display(call.get("resultProblem"));
        if (call.hasNonNull("exception")) {
            var problem = call.path("exception");
            return "Failed: " + problem.path("message").asText(problem.path("type").asText("Call failed"));
        }
        if (!call.has("result")) return state(call.path("state").asText());
        var result = call.path("result");
        if (result.hasNonNull("target") && operationId.equals("computer.file.open")) {
            return "Open requested for " + display(result.path("target"));
        }
        if (result.hasNonNull("target") && operationId.equals("computer.uri.open")) {
            return "Open requested for " + display(result.path("target"));
        }
        if (result.has("ref") && result.has("startedPid")) {
            var ref = result.path("ref");
            return "Launch requested for " + display(ref.path("identity"));
        }
        if (result.has("completion") && result.has("exitCode")) {
            return switch (result.path("completion").asText()) {
                case "TIMED_OUT" -> result.hasNonNull("exitCode")
                        ? "Program timed out · Observed exit code " + display(result.path("exitCode")) : "Program timed out";
                case "EXITED" -> result.hasNonNull("exitCode")
                        ? "Program exited with code " + display(result.path("exitCode")) : "Program exited";
                default -> display(result.path("completion"));
            };
        }
        if (result.has("selectedId")) {
            if (result.path("selectedId").isNull()) return "No selection";
            return "Selected " + display(result.path("selectedId"));
        }
        if (result.has("selectedIndex")) {
            var selected = result.path("selectedIndex");
            if (selected.isNull()) return "No selection";
            var alternatives = call.path("input").path("alternatives");
            int index = selected.asInt(-1);
            return index >= 0 && index < alternatives.size() ? "Selected " + (index + 1) + " · "
                    + display(alternatives.get(index)) : "Selected index " + display(selected);
        }
        if (result.has("utf16Length") && operationId.equals("computer.clipboard.write")) {
            return "Wrote clipboard text · " + display(result.path("utf16Length")) + " UTF-16 code units";
        }
        if (result.has("label") && result.size() == 1) {
            return result.path("label").isNull() ? "No label" : display(result.path("label"));
        }
        if (result.has("placements") && result.has("status")) return allocationStatus(result);
        if (result.hasNonNull("path") && operationId.equals("files.properties")) {
            return display(result.path("kind")) + " · " + display(result.path("path"));
        }
        if (result.isNull()) return isSelection(operationId) ? "No selection" : "No value returned";
        if (result.isTextual() && !operationId.equals("files.read-bytes")) {
            var text = result.textValue();
            return switch (operationId) {
                case "files.copy" -> "Copied to " + text;
                case "files.move" -> "Moved to " + text;
                case "files.write-text", "files.write-bytes" -> "Wrote " + text;
                default -> shortText(text, "Empty text");
            };
        }
        if (result.has("text")) {
            var empty = operationId.equals("computer.clipboard.read") ? "Clipboard has empty text" : "Empty text";
            if (result.path("text").isNull()) {
                return operationId.equals("computer.clipboard.read") ? "Clipboard has no text" : "No text available";
            }
            return shortText(result.path("text").asText(), empty);
        }
        if (result.isValueNode() && !result.isTextual()) return display(result);
        return "Returned";
    }

    private static boolean isSelection(String operationId) {
        return operationId.equals("owner.choose") || operationId.startsWith("choose.");
    }

    private static String shortText(String text, String empty) {
        if (text.isEmpty()) return empty;
        int lineEnd = text.indexOf('\n');
        int end = lineEnd < 0 ? text.length() : lineEnd;
        end = Math.min(end, text.offsetByCodePoints(0, Math.min(140, text.codePointCount(0, text.length()))));
        return text.substring(0, end).stripTrailing() + (end < text.length() ? "…" : "");
    }

    static String state(String state) {
        return switch (state) {
            case "running" -> "Running";
            case "waitingForAnswer" -> "Waiting for an answer";
            case "returned" -> "Returned";
            case "failed" -> "Failed";
            case "noRecordedEnd" -> "No recorded end";
            default -> "Awaiting observation";
        };
    }

    static String elapsed(JsonNode call) {
        return call.path("elapsedNanos").isIntegralNumber()
                ? new BigDecimal(call.path("elapsedNanos").bigIntegerValue()).movePointLeft(6)
                    .stripTrailingZeros().toPlainString() + " ms"
                : "—";
    }

    static JsonNode rootCall(JsonNode inspection) {
        for (var call : inspection.path("calls")) {
            if (call.path("parentCallId").isNull()) return call;
        }
        return com.fasterxml.jackson.databind.node.MissingNode.getInstance();
    }

    static List<JsonNode> rows(JsonNode array) {
        var result = new ArrayList<JsonNode>();
        if (array.isArray()) array.forEach(result::add);
        return result;
    }

    static List<JsonNode> rankedRows(JsonNode result) {
        return rows(result.has("items") ? result.path("items") : result.path("hits"));
    }

    static String candidateText(JsonNode input, String id) {
        for (var key : List.of("candidates", "collection")) {
            for (var candidate : input.path(key)) {
                if (candidate.path("id").asText().equals(id)) return candidate.path("text").asText("");
            }
        }
        return "";
    }

    static Node argument(JsonNode call) {
        if (call.has("inputProblem")) return notice(display(call.get("inputProblem")));
        var value = call.path("input");
        if (rasterReference(value)) return image(value, List.of());
        if (rasterReference(value.path("image"))) {
            return group(notice(display(value.path("layout")) + " · " + display(value.path("languageTags"))),
                    image(value.path("image"), List.of()));
        }
        return value(value);
    }

    static Node value(JsonNode value) {
        if (value.isMissingNode()) return notice("No value recorded");
        if (value.isTextual() && safeText(value.textValue())) {
            return group(text(normalize(value.textValue())), copyButton("Copy text", value.textValue()));
        }
        return raw(value);
    }

    static Node raw(JsonNode value) {
        if (value.isMissingNode()) return notice("No value recorded");
        var json = value.toPrettyString();
        return group(text(json), copyButton("Copy JSON", json));
    }

    static TextArea text(String value) {
        var area = new TextArea(value);
        area.setEditable(false);
        area.setWrapText(true);
        area.setPrefRowCount((int) Math.max(2, Math.min(10, value.lines().limit(10).count())));
        return area;
    }

    static Button copyButton(String label, String value) {
        var button = new Button(label);
        button.setOnAction(event -> {
            var content = new ClipboardContent();
            content.putString(value);
            Clipboard.getSystemClipboard().setContent(content);
        });
        return button;
    }

    static Label notice(String text) {
        var label = new Label(text);
        label.setWrapText(true);
        return label;
    }

    static VBox group(Node... nodes) {
        var box = new VBox(8, nodes);
        box.setFillWidth(true);
        return box;
    }

    static VBox section(String title, Node content) {
        var label = new Label(title);
        label.setStyle("-fx-font-weight: bold;");
        return group(label, content);
    }

    private static SplitPane split(Node left, Node right) {
        var pane = new SplitPane(left, right);
        pane.setDividerPositions(0.5);
        return pane;
    }

    static record Column(String label, Function<JsonNode, String> display) {}

    static Column field(String label, String field) {
        return new Column(label, row -> display(field.startsWith("/") ? row.at(field) : row.path(field)));
    }

    static TableView<JsonNode> table(List<JsonNode> rows, Column... columns) {
        var table = new TableView<>(FXCollections.observableArrayList(rows));
        table.setPlaceholder(new Label("No rows"));
        table.setPrefHeight(Math.max(100, Math.min(285, 34 + rows.size() * 27.0)));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        for (var field : columns) {
            var column = new TableColumn<JsonNode, String>(field.label());
            column.setCellValueFactory(row -> new ReadOnlyStringWrapper(field.display().apply(row.getValue())));
            table.getColumns().add(column);
        }
        return table;
    }

    static String display(JsonNode value) {
        if (value.isMissingNode() || value.isNull()) return "—";
        return value.isTextual() ? value.textValue() : value.toString();
    }

    static boolean safeText(String value) {
        for (int i = 0; i < value.length(); i++) {
            var character = value.charAt(i);
            if (character == '\r' && i + 1 < value.length() && value.charAt(i + 1) == '\n') continue;
            if (Character.isISOControl(character) && character != '\n' && character != '\t') return false;
        }
        return true;
    }

    static String normalize(String text) {
        return text.replace("\r\n", "\n");
    }

    static int displayedOffset(String original, int offset) {
        int removed = 0;
        for (int i = 0; i < offset; i++) {
            if (original.charAt(i) == '\r' && i + 1 < original.length() && original.charAt(i + 1) == '\n') removed++;
        }
        return offset - removed;
    }

    private static Node exception(JsonNode failure) {
        var message = failure.path("message").asText("");
        return group(notice(display(failure.path("type")) + (message.isEmpty() ? "" : "\n" + message)),
                section("Stack trace", value(failure.path("stackTrace"))));
    }

    private static Node captured(String heading, JsonNode stream) {
        return section(heading, group(notice((stream.path("complete").asBoolean()
                ? "End of stream observed" : "End of stream not observed")
                + (stream.path("decodingReplacement").asBoolean() ? " · Decoding replaced invalid bytes" : "")),
                value(stream.path("text"))));
    }

    private static String source(JsonNode source) {
        return display(source.path("path")) + (source.hasNonNull("pageNumber")
                ? " · Page " + display(source.path("pageNumber")) : "");
    }

    private static Node files(JsonNode result) {
        var table = table(rows(result.path("entries")), field("Path", "path"), field("Kind", "kind"),
                field("Bytes", "sizeBytes"), field("Last modified", "lastModified"),
                field("Last accessed", "lastAccess"), field("Created", "creationTime"));
        var filter = new TextField();
        filter.setPromptText("Filter paths");
        var filtered = new FilteredList<>(table.getItems());
        var sorted = new SortedList<>(filtered);
        sorted.comparatorProperty().bind(table.comparatorProperty());
        table.setItems(sorted);
        filter.textProperty().addListener((observable, old, query) ->
                filtered.setPredicate(row -> row.path("path").asText("").toLowerCase(Locale.ROOT)
                        .contains(query.toLowerCase(Locale.ROOT))));
        var view = group(filter, table);
        if (result.path("limitReached").asBoolean()) view.getChildren().addFirst(notice("Entry limit reached"));
        if (!result.path("problems").isEmpty()) {
            view.getChildren().add(section("File problems", table(rows(result.path("problems")),
                    field("Path", "path"), field("Problem", "message"))));
        }
        return view;
    }

    private static Node applications(JsonNode result) {
        var view = group(table(rows(result.path("entries")), field("Name", "displayName"),
                field("Kind", "/ref/kind"), field("Identity", "/ref/identity")));
        if (!result.path("incompleteSources").isEmpty()) {
            view.getChildren().add(list("Incomplete sources", result.path("incompleteSources")));
        }
        return view;
    }

    private static Node documents(JsonNode parts) {
        var table = table(rows(parts), new Column("Source", row -> source(row.path("source"))),
                new Column("Content", row -> shortText(row.path("text").asText(), "Blank page or part")));
        var detail = group(notice("Select a document part."));
        table.getSelectionModel().selectedItemProperty().addListener((observable, old, part) -> {
            if (part != null) detail.getChildren().setAll(section(source(part.path("source")),
                    part.path("text").asText().isEmpty() ? notice("Blank page or part") : value(part.path("text"))));
        });
        table.getSelectionModel().selectFirst();
        return group(table, detail);
    }

    private static Node system(JsonNode result) {
        return group(table(List.of(result), field("Observed at", "observedAt"), field("Operating system", "osName"),
                    field("Version", "osVersion"), field("Architecture", "architecture"),
                    field("Processors", "availableProcessors"), field("Total memory (bytes)", "totalMemoryBytes"),
                    field("Free memory (bytes)", "freeMemoryBytes")),
                section("Volumes", table(rows(result.path("volumes")), field("Path", "path"),
                        field("Total (bytes)", "totalBytes"), field("Usable (bytes)", "usableBytes"),
                        field("Problem", "problem"))),
                section("Screens", result.hasNonNull("screenProblem") ? notice(display(result.path("screenProblem")))
                        : table(rows(result.path("screens")), field("Index", "index"), field("X", "originX"),
                                field("Y", "originY"), field("Width", "width"), field("Height", "height"),
                                field("Scale X", "scaleX"), field("Scale Y", "scaleY"))));
    }

    private static Node ranking(JsonNode input, List<JsonNode> rows) {
        var ranks = new LinkedHashMap<String, Integer>();
        for (int i = 0; i < rows.size(); i++) ranks.put(rows.get(i).path("id").asText(), i + 1);
        return table(rows, new Column("Rank", row -> String.valueOf(ranks.get(row.path("id").asText()))),
                field("Candidate ID", "id"), new Column("Candidate text", row -> candidateText(input, row.path("id").asText())),
                field("Score measure", "/score/measure"), field("Value", "/score/value"));
    }

    private static Node choice(JsonNode result, JsonNode input) {
        var id = result.path("selectedId");
        if (id.isNull()) return notice("No selection");
        var selected = candidateText(input, id.asText());
        return selected.isEmpty() ? notice("Selected " + display(id))
                : group(notice("Selected " + display(id)), text(selected));
    }

    private static Node judgement(JsonNode result, JsonNode evidence) {
        var range = result.path("match");
        return group(notice(result.path("satisfied").asBoolean() ? "Condition satisfied" : "Condition not satisfied"),
                range.isObject() ? spanSource(evidence, range.path("startInclusive").asInt(-1),
                        range.path("endExclusive").asInt(-1)) : value(evidence));
    }

    private static Node spans(JsonNode rows, JsonNode sources) {
        var table = table(rows(rows), field("Source ID", "sourceId"), field("Start (UTF-16)", "start"),
                field("End (exclusive)", "end"), field("Matched text", "text"));
        var detail = group();
        table.getSelectionModel().selectedItemProperty().addListener((observable, old, span) -> {
            detail.getChildren().clear();
            if (span == null) return;
            var id = span.path("sourceId").asText();
            for (var original : sources) {
                if (original.path("sourceId").asText().equals(id)) {
                    detail.getChildren().add(section("Recorded source " + id, spanSource(original.path("text"),
                            span.path("start").asInt(-1), span.path("end").asInt(-1))));
                    return;
                }
            }
            detail.getChildren().add(section("Matched text", value(span.path("text"))));
        });
        table.getSelectionModel().selectFirst();
        return group(table, detail);
    }

    private static Node spanSource(JsonNode node, int start, int end) {
        String source = node.asText();
        var range = notice("UTF-16 range [" + start + ", " + end + ")");
        if (!node.isTextual() || !safeText(source) || start < 0 || end < start || end > source.length()) {
            return group(range, raw(node));
        }
        var editor = text(normalize(source));
        editor.selectRange(displayedOffset(source, start), displayedOffset(source, end));
        editor.setStyle("-fx-highlight-fill: #42658b; -fx-highlight-text-fill: white;");
        return group(range, editor, copyButton("Copy selected source text", source.substring(start, end)));
    }

    private static Node diff(JsonNode input, JsonNode edits) {
        var table = table(rows(edits), new Column("Before lines", row -> range(row.path("before"))),
                new Column("After lines", row -> range(row.path("after"))));
        var beforeLines = joinLines(input.path("before"));
        var afterLines = joinLines(input.path("after"));
        var before = text(beforeLines);
        var after = text(afterLines);
        boolean highlight = before.getText().equals(beforeLines) && after.getText().equals(afterLines);
        var detail = highlight ? split(section("Before", before), section("After", after))
                : split(section("Before", raw(input.path("before"))), section("After", raw(input.path("after"))));
        if (highlight) {
            table.getSelectionModel().selectedItemProperty().addListener((observable, old, edit) -> {
                if (edit == null) return;
                selectLines(before, input.path("before"), edit.path("before"));
                selectLines(after, input.path("after"), edit.path("after"));
            });
            table.getSelectionModel().selectFirst();
        }
        return group(notice("Zero-based, half-open line ranges"), table, detail);
    }

    private static String range(JsonNode row) {
        return "[" + display(row.path("startInclusive")) + ", " + display(row.path("endExclusive")) + ")";
    }

    private static String joinLines(JsonNode input) {
        return String.join("\n", rows(input).stream().map(JsonNode::asText).toList());
    }

    private static void selectLines(TextArea area, JsonNode lines, JsonNode range) {
        int start = range.path("startInclusive").asInt();
        int end = range.path("endExclusive").asInt();
        int startOffset = offsetAtLine(lines, start);
        int endOffset = offsetAtLine(lines, end);
        area.selectRange(Math.min(startOffset, area.getLength()), Math.min(endOffset, area.getLength()));
    }

    private static int offsetAtLine(JsonNode lines, int line) {
        int offset = 0;
        for (int i = 0; i < Math.min(line, lines.size()); i++) offset += lines.get(i).asText().length() + 1;
        return offset;
    }

    private static Node list(String title, JsonNode values) {
        var list = new ListView<String>(FXCollections.observableArrayList(rows(values).stream().map(OutcomeView::display).toList()));
        list.setPlaceholder(new Label("No entries"));
        list.setPrefHeight(Math.max(75, Math.min(190, values.size() * 24.0 + 8)));
        return section(title, list);
    }

    private static Node matches(JsonNode result) {
        return group(section("Pairs", table(rows(result.path("pairs")), field("Left ID", "leftId"), field("Right ID", "rightId"))),
                split(list("Unmatched left", result.path("unmatchedLeft")), list("Unmatched right", result.path("unmatchedRight"))));
    }

    private static Node model(JsonNode labels) {
        var table = table(rows(labels), field("Label", "label"), field("Documents", "documentCount"),
                new Column("Distinct terms", row -> String.valueOf(row.path("termCounts").size())));
        var detail = group();
        table.getSelectionModel().selectedItemProperty().addListener((observable, old, label) -> {
            if (label == null) return;
            var counts = label.path("termCounts").properties().stream()
                    .sorted(java.util.Map.Entry.comparingByKey())
                    .map(entry -> JsonNodeFactory.instance.objectNode().put("term", entry.getKey())
                            .<JsonNode>set("count", entry.getValue())).toList();
            detail.getChildren().setAll(section("Term counts", table(counts, field("Term", "term"), field("Count", "count"))));
        });
        table.getSelectionModel().selectFirst();
        return group(table, detail);
    }

    private static String allocationStatus(JsonNode result) {
        return switch (result.path("status").asText()) {
            case "FEASIBLE" -> "Feasible";
            case "INFEASIBLE" -> "Infeasible";
            case "NODE_LIMIT" -> "Unresolved · Node limit";
            case "TIME_LIMIT" -> "Unresolved · Time limit";
            default -> display(result.path("status"));
        };
    }

    private static Node allocation(JsonNode result, JsonNode input) {
        var view = group(notice(allocationStatus(result) + " · Visited nodes: " + display(result.path("visitedNodes"))));
        if (!"FEASIBLE".equals(result.path("status").asText())) return view;
        var placements = rows(result.path("placements"));
        var demands = new LinkedHashMap<String, BigInteger>();
        input.path("items").forEach(row -> demands.put(row.path("id").asText(), row.path("demand").bigIntegerValue()));
        var allocated = new LinkedHashMap<String, BigInteger>();
        for (var placement : placements) {
            var demand = demands.get(placement.path("itemId").asText());
            if (demand != null) allocated.merge(placement.path("destinationId").asText(), demand, BigInteger::add);
        }
        view.getChildren().addAll(table(placements, field("Item", "itemId"), field("Destination", "destinationId"),
                        new Column("Demand", row -> String.valueOf(demands.get(row.path("itemId").asText())))),
                section("Destination totals", table(rows(input.path("destinations")), field("Destination", "id"),
                        field("Capacity", "capacity"), new Column("Allocated demand", row ->
                                allocated.getOrDefault(row.path("id").asText(), BigInteger.ZERO).toString()))));
        return view;
    }

    private static Node transcript(JsonNode result) {
        return group(section("Transcript", result.path("text").asText().isEmpty()
                        ? notice("No transcribed text") : value(result.path("text"))),
                table(rows(result.path("words")), field("Word", "text"), field("Start (seconds)", "startSeconds"),
                        field("End (seconds)", "endSeconds"), field("Confidence", "confidence")));
    }

    private static Node recognition(JsonNode result, JsonNode recordedImage) {
        var words = rows(result.path("words"));
        var view = group(section("Recognized text", result.path("text").asText().isEmpty()
                        ? notice("No recognized text") : value(result.path("text"))),
                table(words, field("Word", "text"), field("Left (px)", "left"), field("Top (px)", "top"),
                        field("Width (px)", "width"), field("Height (px)", "height"), field("Confidence", "confidence")));
        if (rasterReference(recordedImage)) view.getChildren().add(section("Recorded input image", image(recordedImage, words)));
        else view.getChildren().add(notice("No input raster recorded"));
        return view;
    }

    private static boolean rasterReference(JsonNode data) {
        return data.hasNonNull("imagePath") && data.path("width").canConvertToInt() && data.path("height").canConvertToInt()
                && data.path("width").asInt() > 0 && data.path("height").asInt() > 0;
    }

    private static Node image(JsonNode data, List<JsonNode> words) {
        String path = data.path("imagePath").asText();
        Image image;
        try {
            image = new Image(Path.of(path).toUri().toString(), true);
        } catch (IllegalArgumentException ex) {
            return notice("Cannot display recorded image: " + path);
        }
        var view = new ImageView(image);
        int width = data.path("width").asInt();
        int height = data.path("height").asInt();
        var overlay = new Canvas();
        overlay.setMouseTransparent(true);
        overlay.setManaged(false);
        var wrapper = new StackPane(view, overlay);
        wrapper.setAlignment(Pos.TOP_LEFT);
        var slider = new Slider(0.1, 4.0, Math.min(1, 540.0 / width));
        var dimensions = notice(width + " × " + height + " px");
        Runnable draw = () -> {
            var bounds = view.getBoundsInParent();
            overlay.setWidth(bounds.getWidth());
            overlay.setHeight(bounds.getHeight());
            overlay.relocate(bounds.getMinX(), bounds.getMinY());
            var graphics = overlay.getGraphicsContext2D();
            graphics.clearRect(0, 0, overlay.getWidth(), overlay.getHeight());
            graphics.setStroke(Color.DARKORANGE);
            graphics.setLineWidth(1.5);
            double scaleX = bounds.getWidth() / width;
            double scaleY = bounds.getHeight() / height;
            for (var word : words) {
                graphics.strokeRect(word.path("left").asInt() * scaleX, word.path("top").asInt() * scaleY,
                        word.path("width").asInt() * scaleX, word.path("height").asInt() * scaleY);
            }
        };
        view.boundsInParentProperty().addListener((observable, old, bounds) -> draw.run());
        image.errorProperty().addListener((observable, old, unavailable) -> {
            if (unavailable) dimensions.setText("Cannot open recorded image: " + path);
        });
        if (image.isError()) dimensions.setText("Cannot open recorded image: " + path);
        view.fitWidthProperty().bind(slider.valueProperty().multiply(width));
        view.fitHeightProperty().bind(slider.valueProperty().multiply(height));
        view.setPreserveRatio(true);
        var scroll = new ScrollPane(wrapper);
        scroll.setPannable(true);
        scroll.setPrefViewportHeight(Math.min(height * slider.getValue(), 385));
        var controls = new HBox(8, dimensions, new Label("Zoom"), slider, copyButton("Copy image path", path));
        controls.setAlignment(Pos.CENTER_LEFT);
        controls.setPadding(new Insets(3, 0, 3, 0));
        return group(controls, scroll);
    }
}
