package escoria.dashboard;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import escoria.callable.files.Collision;
import escoria.callable.files.DocumentFormat;
import escoria.callable.recognition.OcrLayout;
import escoria.callable.semantic.E5Role;
import escoria.callable.semantic.TextCriterionMode;
import escoria.callable.text.LineForm;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.net.URI;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

import static escoria.dashboard.InputFields.*;

/** Edits the wire value of arguments.input. Argument acquisition and validation belong to the core. */
final class InputEditor extends VBox {
    static final ObjectMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
                    DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
                    DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .disable(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES)
            .build();

    private final String type;
    private final String contextField;
    private final Field form;
    private final TextArea raw = new TextArea();
    private final Label message = new Label();
    private final ToggleButton formButton = new ToggleButton("Form");
    private final ToggleButton rawButton = new ToggleButton("Raw JSON");
    private final HBox modeBar = new HBox(6, formButton, rawButton);
    private boolean rawMode;
    private boolean advanced;
    private boolean untouchedForm;

    InputEditor(DashboardSession session, String operationId, String inputType, boolean advanced) {
        super(9);
        this.advanced = advanced;
        type = simpleType(inputType);
        contextField = contextField(type);
        form = form(session);
        raw.setStyle("-fx-font-family: monospace;");
        raw.setPrefRowCount(9);
        raw.setPromptText("JSON input value");
        raw.setAccessibleText("Raw JSON input");
        message.setWrapText(true);
        var mode = new ToggleGroup();
        formButton.setToggleGroup(mode);
        rawButton.setToggleGroup(mode);
        formButton.setOnAction(event -> showForm());
        rawButton.setOnAction(event -> showRaw());
        if (form == null) {
            raw.setText("{}");
            getChildren().addAll(new Label("Input"), raw, message);
            rawMode = true;
        } else {
            getChildren().addAll(modeBar, form.node(), raw, message);
            display(false);
        }
    }

    void showAdvancedOptions() {
        advanced = true;
        display(rawMode);
    }

    JsonNode value() {
        return rawMode ? readJson(raw.getText()) : form.value();
    }

    boolean prefill(String text) {
        if (!acceptsContext(type, text)) return false;
        JsonNode input = new TextNode(text);
        if (!contextField.isEmpty()) {
            JsonNode defaults;
            try {
                defaults = value();
            } catch (IllegalArgumentException ex) {
                message.setText(ex.getMessage());
                return false;
            }
            var object = defaults instanceof ObjectNode node ? node.deepCopy() : JSON.createObjectNode();
            object.set(contextField, input);
            input = object;
        }
        setInput(input);
        return true;
    }

    void setInput(JsonNode input) {
        if (form != null && input != null && form.accepts(input)) {
            form.load(input);
            display(false);
            message.setText("");
            return;
        }
        untouchedForm = false;
        raw.setText(input == null ? "" : input.toPrettyString());
        display(true);
        if (form != null) {
            message.setText("Showing the exact value in Raw JSON because it cannot be transferred to the form unchanged.");
        }
    }

    static boolean acceptsContext(String inputType, String text) {
        if (text == null || text.isEmpty()) return false;
        String type = simpleType(inputType);
        if (type.equals("String") || contextField(type).equals("text")) return true;
        if (type.equals("URI")) {
            try {
                return !absolutePath(text) && URI.create(text).isAbsolute();
            } catch (IllegalArgumentException ex) {
                return false;
            }
        }
        return (type.equals("Path") || !contextField(type).isEmpty()) && absolutePath(text);
    }

    private static String contextField(String type) {
        return switch (type) {
            case "TextInput", "LineFormatRequest", "ReformulationRequest", "EncodeTextRequest" -> "text";
            case "ReadTextInput", "WriteTextInput", "WriteBytesInput", "DocumentTextInput", "RenderPdfPageInput" -> "path";
            case "DiscoverFilesInput" -> "root";
            case "TransferFileInput" -> "source";
            case "ProgramRequest" -> "executable";
            case "OcrInput" -> "imagePath";
            case "TranscribeInput" -> "recording";
            default -> "";
        };
    }

    private static boolean absolutePath(String text) {
        try {
            return Path.of(text).isAbsolute();
        } catch (InvalidPathException ex) {
            return false;
        }
    }

    private static String simpleType(String name) {
        if ("[B".equals(name)) return "byte[]";
        if (name == null) return "";
        return name.substring(name.lastIndexOf('.') + 1);
    }

    private void showForm() {
        message.setText("");
        if (!rawMode || untouchedForm && raw.getText().isBlank()) {
            display(false);
            return;
        }
        try {
            var input = readJson(raw.getText());
            if (!form.accepts(input)) {
                throw new IllegalArgumentException("The form cannot preserve this value. Continue editing in Raw JSON.");
            }
            form.load(input);
            display(false);
        } catch (IllegalArgumentException ex) {
            message.setText(ex.getMessage());
            display(true);
        }
    }

    private void showRaw() {
        message.setText("");
        if (!rawMode) {
            try {
                raw.setText(form.value().toPrettyString());
                untouchedForm = false;
            } catch (IllegalArgumentException ex) {
                raw.clear();
                untouchedForm = true;
                message.setText("The form is incomplete. Enter a JSON value, or return to your form draft.");
            }
        }
        display(true);
    }

    private void display(boolean useRaw) {
        rawMode = useRaw;
        raw.setVisible(useRaw);
        raw.setManaged(useRaw);
        rawButton.setSelected(useRaw);
        formButton.setSelected(!useRaw);
        if (form != null) {
            modeBar.setVisible(advanced || useRaw);
            modeBar.setManaged(modeBar.isVisible());
            form.node().setVisible(!useRaw);
            form.node().setManaged(!useRaw);
        }
    }

    static JsonNode readJson(String text) {
        try {
            var input = JSON.readTree(text);
            if (input == null || input.isMissingNode() || input.isNull()) {
                throw new IllegalArgumentException("Enter a non-null JSON input value.");
            }
            return input;
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException(ex.getOriginalMessage(), ex);
        }
    }

    private Field form(DashboardSession session) {
        return switch (type) {
            case "NoInput" -> record();
            case "Path" -> path("Path", Picker.FILE_OR_FOLDER);
            case "URI" -> text("URI");
            case "String" -> multiline("Text");
            case "Boolean", "boolean" -> bool("Value");
            case "Integer", "int" -> integer("Value", 0);
            case "Long", "long" -> wholeNumber("Value", 0);
            case "Double", "double", "Float", "float" -> number("Value");
            case "BigDecimal" -> decimal("Value");
            case "byte[]" -> bytes("Bytes");
            case "ReadTextInput" -> record(of("path", path("File", Picker.OPEN)), of("charset", charset()));
            case "WriteTextInput" -> record(of("path", path("File", Picker.SAVE)), of("text", multiline("Text")),
                    of("charset", charset()), of("collision", collision()));
            case "WriteBytesInput" -> record(of("path", path("File", Picker.SAVE)), of("bytes", bytes("Bytes")),
                    of("collision", collision()));
            case "TransferFileInput" -> record(of("source", path("Source file", Picker.OPEN)),
                    of("destination", path("Destination file", Picker.SAVE)), of("collision", collision()));
            case "DiscoverFilesInput" -> record(of("root", path("Root directory", Picker.FOLDER)),
                    of("maxDepth", integer("Maximum depth", 1)), of("maxEntries", integer("Maximum entries", 100)));
            case "DocumentTextInput" -> document();
            case "RenderPdfPageInput" -> record(of("path", path("PDF file", Picker.OPEN)),
                    of("pageNumber", integer("Page number", 1)), of("dpi", integer("Dots per inch", 150)));
            case "TextVersions" -> record(of("before", strings("Before lines", "Line")),
                    of("after", strings("After lines", "Line")));
            case "ApplicationRef" -> application(session);
            case "ProgramRequest" -> record(of("executable", path("Executable", Picker.OPEN)),
                    of("arguments", strings("Arguments", "Argument")),
                    of("workingDirectory", optional("Working directory", path("Directory", Picker.FOLDER))),
                    of("stdin", optional("Standard input", multiline("Text"))), of("charset", charset()),
                    of("timeoutMillis", wholeNumber("Timeout (milliseconds)", 60_000)));
            case "ScreenRegion" -> record(of("screenIndex", integer("Screen index", 0)),
                    of("x", integer("X", 0)), of("y", integer("Y", 0)),
                    of("width", integer("Width", 1)), of("height", integer("Height", 1)));
            case "SystemRequest" -> record(of("volumes", ordered("Volumes", path("Directory", Picker.FOLDER), column("Path", ""))),
                    of("includeScreens", bool("Include screens")));
            case "OwnerQuestion" -> record(of("prompt", multiline("Prompt")));
            case "OwnerChoiceRequest" -> record(of("prompt", multiline("Prompt")),
                    of("alternatives", strings("Alternatives", "Alternative")));
            case "TextPair" -> record(of("left", multiline("Left text")), of("right", multiline("Right text")));
            case "TextInput" -> record(of("text", multiline("Text")));
            case "EncodeTextRequest" -> record(of("text", multiline("Text")), of("role", enumeration("Role", E5Role.class)));
            case "SelectionRequest" -> record(of("query", multiline("Query")), of("candidates", candidates("Candidates")));
            case "RetrievalRequest" -> record(of("query", multiline("Query")), of("collection", candidates("Collection")),
                    of("limit", integer("Maximum results", 10)));
            case "CriterionChoiceRequest" -> record(of("criterion", multiline("Criterion")),
                    of("candidates", candidates("Candidates")));
            case "JudgeRequest" -> record(of("evidence", multiline("Evidence")),
                    of("criterion", group("Criterion", record(of("mode", enumeration("Mode", TextCriterionMode.class)),
                            of("expression", multiline("Expression")), of("ignoreCase", bool("Ignore case"))))));
            case "EvidenceClaim" -> record(of("evidence", multiline("Evidence")), of("claim", multiline("Claim")));
            case "EvidenceRequest" -> record(of("sources", sources()), of("criterion", multiline("Criterion")),
                    of("maxMatches", integer("Maximum matches", 10)));
            case "PatternExtractionRequest" -> record(of("sources", sources()), of("regex", multiline("Regular expression")),
                    of("captureGroup", integer("Capture group", 0)), of("maxMatches", integer("Maximum matches", 10)));
            case "SummaryRequest" -> record(of("sources", sources()), of("focus", multiline("Focus")),
                    of("languageTag", text("Language tag", "en")), of("maxChars", integer("Maximum characters", 500)));
            case "LineFormatRequest" -> record(of("text", multiline("Text")), of("form", enumeration("Line format", LineForm.class)));
            case "ReformulationRequest" -> record(of("text", multiline("Text")), of("purpose", multiline("Purpose")),
                    of("languageTag", text("Language tag", "en")), of("maxChars", integer("Maximum characters", 500)));
            case "ClassifyExamplesRequest" -> record(of("text", multiline("Text")), of("examples", examples()));
            case "FitNbRequest" -> record(of("examples", examples()));
            case "ClassifyNbRequest" -> record(of("text", multiline("Text")), of("model", json("Naive Bayes model", "{}")));
            case "Observations" -> record(of("values", decimals("Observations")));
            case "MeanState" -> meanState();
            case "UpdateMeanRequest" -> record(of("previous", group("Previous state", meanState())),
                    of("added", decimals("Additional observations")));
            case "MatchKeysRequest" -> record(of("left", keys("Left items")), of("right", keys("Right items")));
            case "WeightedMatchRequest" -> record(of("leftIds", strings("Left IDs", "ID")),
                    of("rightIds", strings("Right IDs", "ID")),
                    of("evidence", ordered("Evidence",
                            record(of("leftId", text("Left ID")), of("rightId", text("Right ID")),
                                    of("weight", integer("Weight", 1))),
                            column("Left ID", "leftId"), column("Right ID", "rightId"), column("Weight", "weight"))));
            case "AllocationRequest" -> allocation();
            case "OcrInput" -> record(of("imagePath", path("Image file", Picker.OPEN)),
                    of("languageTags", strings("Language tags", "Tag")), of("layout", enumeration("Layout", OcrLayout.class)));
            case "TranscribeInput" -> record(of("recording", path("WAV recording", Picker.OPEN)),
                    of("languageTag", text("Language tag")));
            default -> null;
        };
    }

    private static Field document() {
        var format = enumeration("Format", DocumentFormat.class);
        var encoding = nullable(charset(), () -> "PLAIN_TEXT".equals(format.value().asText()),
                format.control().valueProperty());
        var document = record(of("path", path("Document", Picker.OPEN)), of("format", format), of("charset", encoding));
        return accepting(document, value -> document.accepts(value) && (value.path("charset").isNull()
                != "PLAIN_TEXT".equals(value.path("format").asText())));
    }

    private static Field allocation() {
        var items = ordered("Items", record(of("id", text("ID")), of("demand", wholeNumber("Demand", 1)),
                of("eligibleDestinations", strings("Eligible destinations", "Destination ID"))),
                column("ID", "id"), column("Demand", "demand"), column("Eligible destinations", "eligibleDestinations"));
        var destinations = ordered("Destinations",
                record(of("id", text("ID")), of("capacity", wholeNumber("Capacity", 1))),
                column("ID", "id"), column("Capacity", "capacity"));
        return record(of("items", items), of("destinations", destinations),
                of("maxNodes", wholeNumber("Maximum nodes", 10_000)),
                of("maxMillis", wholeNumber("Time limit (milliseconds)", 1_000)));
    }

    private static Field meanState() {
        return record(of("count", wholeNumber("Count", 0)), of("sum", decimal("Sum")));
    }

    private static Field sources() {
        return ordered("Sources", record(of("sourceId", text("Source ID")), of("text", multiline("Text"))),
                column("Source ID", "sourceId"), column("Text", "text"));
    }

    private static Field candidates(String label) {
        return ordered(label, record(of("id", text("ID")), of("text", multiline("Text")),
                of("aliases", strings("Aliases", "Alias"))),
                column("ID", "id"), column("Text", "text"), column("Aliases", "aliases"));
    }

    private static Field examples() {
        return ordered("Examples", record(of("label", text("Label")), of("text", multiline("Text"))),
                column("Label", "label"), column("Text", "text"));
    }

    private static Field keys(String label) {
        return ordered(label, record(of("id", text("ID")), of("key", text("Key"))),
                column("ID", "id"), column("Key", "key"));
    }

    private static Field application(DashboardSession session) {
        var kind = text("Kind");
        var identity = text("Identity");
        var reference = record(of("kind", kind), of("identity", identity));
        return applicationPicker(session, reference);
    }

    private static Field charset() {
        return text("Character set", "UTF-8");
    }

    private static Field collision() {
        return enumeration("If the destination exists", Collision.class);
    }
}
