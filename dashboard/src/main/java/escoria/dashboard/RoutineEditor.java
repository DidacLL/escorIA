package escoria.dashboard;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import javax.lang.model.SourceVersion;

import escoria.protocol.FamilyDTO;
import escoria.protocol.FieldDTO;
import escoria.protocol.OperationDTO;
import escoria.protocol.RoutineSource;
import escoria.protocol.TypeDTO;
import javafx.collections.FXCollections;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TitledPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import org.fxmisc.flowless.VirtualizedScrollPane;

public class RoutineEditor extends BorderPane {

    private record LoadedData(
        List<FamilyDTO> families,
        List<OperationDTO> operations,
        List<RoutineSource> routines
    ) {}

    record ToolkitEntry(
        String className,
        String displayName,
        String badge,
        String summary,
        String keyMethods,
        String snippet,
        List<String> imports
    ) {}

    private static final List<ToolkitEntry> TOOLKIT_ENTRIES = List.of(
        new ToolkitEntry(
            "escoria.toolkit.RetainedInformation",
            "RetainedInformation",
            "Stage 2",
            "Human-readable, thread-safe file persistence (.txt, .json, .properties) under information/ for sharing state across Runs. Throws UncheckedIOException (no try/catch required).",
            "findText, readText, writeText, updateText, readLines, writeLines, appendLine, readEntries, putEntry, findJson, readJson, writeJson, updateJson, readJsonList, appendJsonList, readJsonMap, exists, delete, list",
            """
            var store = new RetainedInformation();
            String previous = store.readText("notes", "latest", "");
            store.writeText("notes", "latest", String.valueOf(input));""",
            List.of("escoria.toolkit.RetainedInformation")
        ),
        new ToolkitEntry(
            "escoria.toolkit.DesktopForms",
            "DesktopForms.builder()",
            "Stage 2",
            "Shows an independent desktop dialog to collect validated multi-value input from the owner via DesktopForms.builder().",
            "DesktopForms.builder(), .text, .textArea, .secret, .integer, .optionalInteger, .decimal, .optionalDecimal, .flag, .choice, .multiChoice, .path, .optionalPath, .note, .validate, .prompt(title, timeout), values.get(field)",
            """
            var form = DesktopForms.builder();
            var topic = form.text("Topic").required().trimmed();
            var confirm = form.flag("Proceed", true);
            try {
                var values = form.prompt("Routine input", Duration.ofMinutes(2)).orElse(null);
                if (values != null) {
                    String chosenTopic = values.get(topic);
                    boolean proceed = values.get(confirm);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException(e);
            }""",
            List.of("escoria.toolkit.DesktopForms", "java.time.Duration")
        ),
        new ToolkitEntry(
            "escoria.toolkit.ComputationalStateStore",
            "ComputationalStateStore",
            "Stage 2",
            "Durable, cached binary storage (.bin) for Serializable computational artifacts and embedding-model vectors with metadata validation.",
            "Metadata.format, Metadata.vectors, save, load, find, read, findArtifact, update, exists, delete, list",
            """
            var stateStore = new ComputationalStateStore();
            var metadata = ComputationalStateStore.Metadata.format("text-v1");
            try {
                String cached = stateStore.find("cache", "latest", metadata, String.class).orElse(null);
                if (cached == null) {
                    cached = String.valueOf(input);
                    stateStore.save("cache", "latest", metadata, cached);
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }""",
            List.of("escoria.toolkit.ComputationalStateStore", "java.io.IOException", "java.io.UncheckedIOException")
        ),
        new ToolkitEntry(
            "escoria.toolkit.Documents",
            "Documents",
            "Toolkit",
            "Reads text from local plain-text, PDF, and DOCX files and splits long text into paragraph-aware chunks.",
            "Documents.read(path), Documents.readPdf(path), Documents.readDocx(path), Documents.chunk(text, maxChars)",
            """
            try {
                String text = Documents.read(Path.of("document.txt"));
                List<String> chunks = Documents.chunk(text, 1500);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }""",
            List.of("escoria.toolkit.Documents", "java.io.IOException", "java.io.UncheckedIOException", "java.nio.file.Path", "java.util.List")
        ),
        new ToolkitEntry(
            "escoria.toolkit.DesktopText",
            "DesktopText",
            "Toolkit",
            "Displays non-focusable translucent text overlays on the desktop (top/bottom/center or near pointer) and watches selection hover.",
            "DesktopText.showText(text, duration), showText(text, style, duration), showSuggestion(text, duration), watchSelectionHover, Position, Style.defaults()",
            """
            try (var overlay = DesktopText.showText("Working on it...", Duration.ofSeconds(3))) {
                // Overlay auto-dismisses after duration or when closed.
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException(e);
            }""",
            List.of("escoria.toolkit.DesktopText", "java.io.IOException", "java.io.UncheckedIOException", "java.time.Duration")
        ),
        new ToolkitEntry(
            "escoria.toolkit.DesktopAccess",
            "DesktopAccess",
            "Toolkit",
            "Captures desktop screen regions with device and origin coordinates and locates exact image matches.",
            "DesktopAccess.capture(screen, region), DesktopAccess.captureAroundPointer(width, height), capture.findExact(template), capture.image()",
            """
            try {
                var capture = DesktopAccess.captureAroundPointer(400, 300);
                var image = capture.image();
            } catch (AWTException e) {
                throw new RuntimeException(e);
            }""",
            List.of("escoria.toolkit.DesktopAccess", "java.awt.AWTException")
        ),
        new ToolkitEntry(
            "escoria.toolkit.DesktopSelection",
            "DesktopSelection",
            "Toolkit",
            "Reads currently selected text under the mouse pointer via desktop accessibility without altering selection or clipboard.",
            "DesktopSelection.system(), selection.underPointer()",
            """
            var selection = DesktopSelection.system();
            if (selection.isPresent()) {
                try {
                    String selectedText = selection.get().underPointer().orElse("");
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException(e);
                }
            }""",
            List.of("escoria.toolkit.DesktopSelection", "java.io.IOException", "java.io.UncheckedIOException")
        ),
        new ToolkitEntry(
            "escoria.toolkit.DesktopApplications",
            "DesktopApplications",
            "Toolkit",
            "Discovers launchable desktop applications, launches them, and hands off to matching responsive windows.",
            "DesktopApplications.system(), discover(), launch(app), handoff(app, matcher, timeout)",
            """
            var desktopApps = DesktopApplications.system();
            if (desktopApps.isPresent()) {
                try {
                    var apps = desktopApps.get().discover();
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException(e);
                }
            }""",
            List.of("escoria.toolkit.DesktopApplications", "java.io.IOException", "java.io.UncheckedIOException")
        ),
        new ToolkitEntry(
            "escoria.toolkit.ForegroundApplication",
            "ForegroundApplication",
            "Toolkit",
            "Identifies the process ID owning the current foreground desktop window when exposed by the platform.",
            "ForegroundApplication.system(), foreground.processId()",
            """
            var fg = ForegroundApplication.system();
            if (fg.isPresent() && fg.get().processId().isPresent()) {
                long pid = fg.get().processId().getAsLong();
            }""",
            List.of("escoria.toolkit.ForegroundApplication")
        ),
        new ToolkitEntry(
            "escoria.toolkit.MouseButtons",
            "MouseButtons",
            "Toolkit",
            "Samples physical mouse button state (LEFT, RIGHT, MIDDLE, X1, X2) on the current desktop.",
            "MouseButtons.system(), buttons.isDown(MouseButtons.Button.LEFT), MouseButtons.Button",
            """
            boolean leftDown = MouseButtons.system()
                .map(buttons -> buttons.isDown(MouseButtons.Button.LEFT))
                .orElse(false);""",
            List.of("escoria.toolkit.MouseButtons")
        ),
        new ToolkitEntry(
            "escoria.toolkit.AudioCapture",
            "AudioCapture",
            "Toolkit",
            "Captures microphone audio via Java Sound (16 kHz mono speech PCM by default) and records WAV files.",
            "AudioCapture.openMicrophone(), openMicrophone(device, format), devices(format), SPEECH_PCM, stream(), recordWave(file, duration)",
            """
            try (var mic = AudioCapture.openMicrophone()) {
                int bytes = mic.recordWave(Path.of("recording.wav"), Duration.ofSeconds(5));
            } catch (LineUnavailableException e) {
                throw new RuntimeException(e);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }""",
            List.of("escoria.toolkit.AudioCapture", "java.io.IOException", "java.io.UncheckedIOException", "java.nio.file.Path", "java.time.Duration", "javax.sound.sampled.LineUnavailableException")
        ),
        new ToolkitEntry(
            "escoria.toolkit.AudioPlayback",
            "AudioPlayback",
            "Toolkit",
            "Plays finite audio files or streams with play/pause/stop/seek, position, gain, and mute controls.",
            "AudioPlayback.open(file), devices(format), play(), pause(), stop(), seek(pos), isPlaying(), position(), duration(), gain(), setGain(db), setMuted(muted)",
            """
            try (var player = AudioPlayback.open(Path.of("recording.wav"))) {
                player.play();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            } catch (UnsupportedAudioFileException | LineUnavailableException e) {
                throw new RuntimeException(e);
            }""",
            List.of("escoria.toolkit.AudioPlayback", "java.io.IOException", "java.io.UncheckedIOException", "java.nio.file.Path", "javax.sound.sampled.LineUnavailableException", "javax.sound.sampled.UnsupportedAudioFileException")
        ),
        new ToolkitEntry(
            "escoria.toolkit.TextProcessing",
            "TextProcessing",
            "Toolkit",
            "Lightweight text normalization (diacritic stripping), tokenization, term frequencies, sentence splitting, Levenshtein distance, cosine similarity, and softmax.",
            "normalize, tokenize, termFrequencies, sentences, levenshtein, cosine, softmax",
            """
            String normalized = TextProcessing.normalize(String.valueOf(input));
            List<String> tokens = TextProcessing.tokenize(normalized);""",
            List.of("escoria.toolkit.TextProcessing", "java.util.List")
        ),
        new ToolkitEntry(
            "escoria.toolkit.NumericStatistics",
            "NumericStatistics",
            "Toolkit",
            "Exact population summary statistics (count, min, max, mean, stdDev, median, q1, q3, mad) with overflow-safe scaling.",
            "NumericStatistics.summarize(values), Summary (count, min, max, mean, stdDev, median, q1, q3, mad)",
            """
            var stats = NumericStatistics.summarize(List.of(1.0, 2.5, 4.0, 3.5));
            double mean = stats.mean();""",
            List.of("escoria.toolkit.NumericStatistics", "java.util.List")
        )
    );

    private static final RoutineSource EMPTY = new RoutineSource(
        "", "", "", null, "", "", false, List.of(), List.of(), ""
    );

    private static final String BODY_PLACEHOLDER = """
        // Write plain Java instructions for what this Routine should do.
        //
        //   • Read what was passed in with `input`
        //   • Type `@` to find and insert an Operation by its name
        //   • Click "Template" or "Insert call" above to start faster
        //   • Finish with `return` to send back the result""";

    private final List<RoutineSource> allRoutines = new ArrayList<>();
    private final javafx.collections.ObservableList<RoutineSource> routineItems = FXCollections.observableArrayList();
    private final FilteredList<RoutineSource> filteredRoutines = new FilteredList<>(routineItems, r -> true);
    private final TextField routineFilter = new TextField();
    private final ListView<RoutineSource> routines = new ListView<>(filteredRoutines);

    private final TextField className = new TextField();
    private final TextField title = new TextField();
    private final TextField description = new TextField();
    private final ComboBox<FamilyDTO> family = new ComboBox<>();
    private final ComboBox<String> inputType = new ComboBox<>();
    private final ComboBox<String> outputType = new ComboBox<>();
    private TitledPane advancedPane;
    private final CheckBox resumable = new CheckBox();

    private final ComboBox<OperationDTO> operationPicker = new ComboBox<>();
    private final TextArea imports = new TextArea();
    private final TextArea sharedOperations = new TextArea();

    private final Label syntaxStatus = new Label();
    private final Label sigHint = new Label();
    private final RoutineCodeArea body = new RoutineCodeArea(
        this::editorSuggestions,
        this::titleEntries,
        this::addEditorImport,
        syntaxStatus,
        resumable::isSelected,
        RoutineCodeArea.DEFAULT_TITLE_SHORTCUT
    );
    private final TextArea contract = new TextArea();
    private final TextArea diagnostics = new TextArea();
    private final TabPane bottomTabs = new TabPane();
    private final Tab diagnosticsTab;
    private final Tab contractTab;
    private final Tab toolkitTab;
    private final TextField toolkitFilter = new TextField();
    private final javafx.collections.ObservableList<ToolkitEntry> toolkitItems = FXCollections.observableArrayList(TOOLKIT_ENTRIES);
    private final FilteredList<ToolkitEntry> filteredToolkit = new FilteredList<>(toolkitItems, entry -> true);
    private final ListView<ToolkitEntry> toolkitList = new ListView<>(filteredToolkit);

    private final Label editState = new Label();
    private final Button delete = new Button("Delete");
    private final KeyBindings keyBindings;
    private RoutineSource baseline = EMPTY;
    private RoutineSource activeSource;
    private boolean changingSelection;
    private boolean customClassName;
    private boolean updatingClassName;
    private boolean requestInFlight;
    private boolean loaded;

    public RoutineEditor() {
        this(new KeyBindings());
    }

    RoutineEditor(KeyBindings keyBindings) {
        this.keyBindings = keyBindings == null ? new KeyBindings() : keyBindings;
        getStylesheets().add(RoutineEditor.class.getResource("routine-editor.css").toExternalForm());
        getStyleClass().add("routine-editor");

        applyShortcuts();
        this.keyBindings.addListener(this::applyShortcuts);
        body.setHeaderValidation(this::headerValidationError);
        body.setKnownClassNames(this::knownOperationClassNames);
        body.setCaretHintUpdater(this::updateParameterHint);
        body.setOnSave(this::save);

        // --- Sidebar ---
        routineFilter.setPromptText("Search…");
        routineFilter.textProperty().addListener((o, prev, value) -> {
            String needle = value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
            filteredRoutines.setPredicate(src -> {
                if (needle.isEmpty()) return true;
                String t = src.title() == null ? "" : src.title().toLowerCase(Locale.ROOT);
                String c = src.className() == null ? "" : src.className().toLowerCase(Locale.ROOT);
                return t.contains(needle) || c.contains(needle);
            });
        });

        routines.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(RoutineSource source, boolean empty) {
                super.updateItem(source, empty);
                if (empty || source == null) {
                    setText(null);
                    setGraphic(null);
                    setTooltip(null);
                    return;
                }
                String displayTitle = source.title() != null && !source.title().isBlank()
                    ? source.title()
                    : ClassNames.display(source.className());
                var nameLabel = new Label(displayTitle);
                nameLabel.setStyle("-fx-font-weight: 600; -fx-font-size: 12.5px;");
                var classLabel = new Label(ClassNames.display(source.className()));
                classLabel.setStyle("-fx-text-fill: #656d76; -fx-font-size: 11px;");
                var cell = new VBox(1, nameLabel, classLabel);
                cell.setPadding(new Insets(2, 0, 2, 0));
                setText(null);
                setGraphic(cell);
                setTooltip(new Tooltip(source.className()));
            }
        });
        routines.getSelectionModel().selectedItemProperty().addListener(
            (observable, previous, source) -> {
                if (changingSelection || source == activeSource) return;
                restoreSelection();
                if (source != null) beforeLeaving(() -> presentSource(source));
            }
        );

        var create = new Button("+ New");
        create.setMinWidth(Region.USE_PREF_SIZE);
        create.setOnAction(event -> beforeLeaving(() -> presentSource(null)));

        var refresh = new Button("Refresh");
        refresh.setMinWidth(Region.USE_PREF_SIZE);
        refresh.setOnAction(event -> refresh());

        var sidebarTitle = new Label("Routines");
        sidebarTitle.getStyleClass().add("routine-heading");
        var listButtons = new HBox(6, create, refresh);
        var sidebar = new VBox(8, sidebarTitle, listButtons, routineFilter, routines);
        sidebar.getStyleClass().add("routine-sidebar");
        sidebar.setMinWidth(180);
        VBox.setVgrow(routines, Priority.ALWAYS);

        // --- Compact header card ---
        title.setPromptText("e.g. Summarize notes");
        className.setPromptText("Auto-generated from Title");
        description.setPromptText("Brief description of what this Routine does");
        configureTypeCombo(inputType);
        configureTypeCombo(outputType);

        family.setCellFactory(view -> familyCell());
        family.setButtonCell(familyCell());
        family.setPromptText("Select a Family…");
        family.setMaxWidth(Double.MAX_VALUE);
        family.setMinWidth(0);
        HBox.setHgrow(family, Priority.ALWAYS);
        family.valueProperty().addListener((o, previous, selected) -> {
            if (selected != null) {
                setTypeText(inputType, selected.inputType());
                setTypeText(outputType, selected.outputType());
            }
            updateContract();
            body.recheck();
        });
        inputType.disableProperty().bind(family.valueProperty().isNotNull());
        outputType.disableProperty().bind(family.valueProperty().isNotNull());

        var clearFamily = new Button("Clear");
        clearFamily.setMinWidth(Region.USE_PREF_SIZE);
        clearFamily.setOnAction(event -> family.setValue(null));

        var mainGrid = new GridPane();
        mainGrid.setHgap(10);
        mainGrid.setVgap(8);
        var m0 = new ColumnConstraints();
        m0.setPercentWidth(34);
        var m1 = new ColumnConstraints();
        m1.setPercentWidth(33);
        var m2 = new ColumnConstraints();
        m2.setPercentWidth(33);
        mainGrid.getColumnConstraints().addAll(m0, m1, m2);

        mainGrid.add(field("Title *", "Name for this Routine, e.g. Summarize notes. Used for display, @name insertion, and auto-generating the Java class name.", title), 0, 0, 3, 1);

        mainGrid.add(field("Family", "Optional group of interchangeable Operations. Picking one automatically fills Input and Output for you.", new HBox(4, family, clearFamily)), 0, 1);
        mainGrid.add(field("Input type *", "What this Routine receives when it runs, e.g. String.", inputType), 1, 1);
        mainGrid.add(field("Output type *", "What this Routine returns when it finishes, e.g. String.", outputType), 2, 1);

        // --- Collapsed Advanced / Optional section ---
        imports.setPrefRowCount(2);
        imports.setMinHeight(48);
        imports.getStyleClass().add("routine-mono-area");
        imports.setPromptText("One fully qualified class per line (auto-added when inserting Operations)");

        sharedOperations.setPrefRowCount(2);
        sharedOperations.setMinHeight(48);
        sharedOperations.getStyleClass().add("routine-mono-area");
        sharedOperations.setPromptText("e.g. OnnxTextEncode encoder");

        var advGrid = new GridPane();
        advGrid.setHgap(10);
        advGrid.setVgap(8);
        var a0 = new ColumnConstraints();
        a0.setPercentWidth(50);
        var a1 = new ColumnConstraints();
        a1.setPercentWidth(50);
        advGrid.getColumnConstraints().addAll(a0, a1);

        var resumableRow = new HBox(6,
            resumable,
            new Label("Resumable"),
            helpBadge("Let this Routine pick up where it left off after a restart using checkpoint(value).")
        );
        resumableRow.setAlignment(Pos.CENTER_LEFT);

        advGrid.add(field("Class name", "Automatically generated from Title. Only edit if you need a specific Java identifier.", className), 0, 0);
        advGrid.add(field("Description", "Short note explaining what this Routine does.", description), 1, 0);
        advGrid.add(resumableRow, 0, 1, 2, 1);
        advGrid.add(field("Imports", "Extra Java classes this Routine needs. Added automatically when you insert an Operation.", imports), 0, 2);
        advGrid.add(field("Shared Operations", "Only needed for heavy Operations (like loaded AI models) you want to keep ready in memory instead of loading each time.\nFormat: <Type> <name>", sharedOperations), 1, 2);

        advancedPane = new TitledPane("Advanced (optional)", advGrid);
        advancedPane.getStyleClass().add("routine-advanced-pane");
        advancedPane.setExpanded(false);

        var headerCard = new VBox(8, mainGrid, advancedPane);
        headerCard.getStyleClass().add("routine-card");

        // --- Editor toolbar ---
        operationPicker.setPromptText("Pick an Operation…");
        operationPicker.setMaxWidth(Double.MAX_VALUE);
        operationPicker.setPrefWidth(240);
        operationPicker.setCellFactory(view -> operationCell());
        operationPicker.setButtonCell(operationCell());
        HBox.setHgrow(operationPicker, Priority.ALWAYS);

        var insertCallBtn = new Button("Insert call");
        insertCallBtn.setMinWidth(Region.USE_PREF_SIZE);
        insertCallBtn.setTooltip(new Tooltip("Insert a runnable core.run(...) call for the selected Operation and add its imports."));
        insertCallBtn.setOnAction(event -> insertSelectedOperationCall());

        var docsLink = new Hyperlink("Docs");
        docsLink.setMinWidth(Region.USE_PREF_SIZE);
        docsLink.setTooltip(new Tooltip("Open Javadoc for the selected Operation (or all documentation)."));
        docsLink.setOnAction(event -> openDocumentation());

        var bodyHeading = new Label("Instructions");
        bodyHeading.getStyleClass().add("routine-heading");
        var bodyHelp = helpBadge(
            "Write plain Java instructions for what this Routine should do.\n\n"
            + "• Use `input` to read what was passed in\n"
            + "• Use `core.run(...)` to run another Operation\n"
            + "• Use `return` to send back the result\n\n"
            + "Shortcuts:\n"
            + "• Type `@` (or Ctrl+Insert) to find an Operation by name\n"
            + "• Press Ctrl+Space for code suggestions"
        );

        var toolbar = new HBox(8,
            bodyHeading,
            bodyHelp,
            buildTemplateMenu(),
            operationPicker,
            insertCallBtn,
            docsLink
        );
        toolbar.setAlignment(Pos.CENTER_LEFT);

        // --- Code area with subtle placeholder example ---
        var placeholder = new Label(BODY_PLACEHOLDER);
        placeholder.getStyleClass().add("routine-placeholder");
        placeholder.setMouseTransparent(true);
        body.setPlaceholder(placeholder);
        body.setMinHeight(0);

        var bodyScroll = new VirtualizedScrollPane<>(body);
        bodyScroll.setMinHeight(0);

        // --- One quiet footer line + actions ---
        sigHint.getStyleClass().add("routine-sig-hint");
        sigHint.setWrapText(true);
        sigHint.setMaxWidth(Double.MAX_VALUE);
        sigHint.managedProperty().bind(sigHint.textProperty().isNotEmpty());
        sigHint.visibleProperty().bind(sigHint.textProperty().isNotEmpty());

        var save = new Button("Save");
        save.setMinWidth(Region.USE_PREF_SIZE);
        save.setOnAction(event -> save());

        var compile = new Button("Compile");
        compile.getStyleClass().add("routine-primary-button");
        compile.setMinWidth(Region.USE_PREF_SIZE);
        compile.setOnAction(event -> compile());

        delete.setMinWidth(Region.USE_PREF_SIZE);
        delete.setDisable(true);
        delete.setOnAction(event -> deleteRoutine());

        editState.setStyle("-fx-text-fill: #9a6700; -fx-font-size: 12px;");
        var spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        var footerBar = new HBox(10, save, compile, editState, spacer, syntaxStatus, delete);
        footerBar.getStyleClass().add("routine-footer-bar");
        footerBar.setAlignment(Pos.CENTER_LEFT);

        var editorCard = new VBox(8, toolbar, bodyScroll, sigHint, footerBar);
        editorCard.getStyleClass().add("routine-card");
        editorCard.setMinHeight(0);
        VBox.setVgrow(bodyScroll, Priority.ALWAYS);

        // --- Bottom tabs ---
        diagnostics.setEditable(false);
        diagnostics.setWrapText(true);
        diagnostics.getStyleClass().add("routine-mono-area");
        diagnostics.setPromptText("Compilation results appear here.");

        contract.setEditable(false);
        contract.setWrapText(true);
        contract.getStyleClass().add("routine-mono-area");

        diagnosticsTab = new Tab("Diagnostics", diagnostics);
        contractTab = new Tab("Reference", contract);
        toolkitTab = buildToolkitTab();
        bottomTabs.getTabs().addAll(diagnosticsTab, contractTab, toolkitTab);
        bottomTabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        bottomTabs.setMinHeight(0);

        var editorSplit = new SplitPane(editorCard, bottomTabs);
        editorSplit.setOrientation(Orientation.VERTICAL);
        editorSplit.setDividerPositions(0.74);
        editorSplit.setMinWidth(0);

        var rightPane = new VBox(8, headerCard, editorSplit);
        rightPane.setMinWidth(0);
        VBox.setVgrow(editorSplit, Priority.ALWAYS);

        var split = new SplitPane(sidebar, rightPane);
        split.setDividerPositions(0.21);
        setPadding(new Insets(10));
        setCenter(split);

        // --- Listeners ---
        className.textProperty().addListener((o, a, b) -> {
            if (!updatingClassName && activeSource == null) {
                customClassName = !b.isBlank();
            }
            updateDirty();
            body.recheck();
        });
        title.textProperty().addListener((o, a, b) -> {
            if (activeSource == null && !customClassName) {
                updatingClassName = true;
                try {
                    className.setText(classNameFromTitle(b));
                } finally {
                    updatingClassName = false;
                }
            }
            updateDirty();
        });
        description.textProperty().addListener((o, a, b) -> updateDirty());
        family.valueProperty().addListener((o, a, b) -> updateDirty());
        inputType.getEditor().textProperty().addListener((o, a, b) -> { updateDirty(); updateContract(); updateParameterHint(); body.recheck(); });
        outputType.getEditor().textProperty().addListener((o, a, b) -> { updateDirty(); updateContract(); updateParameterHint(); body.recheck(); });
        inputType.valueProperty().addListener((o, a, b) -> { updateDirty(); updateContract(); updateParameterHint(); body.recheck(); });
        outputType.valueProperty().addListener((o, a, b) -> { updateDirty(); updateContract(); updateParameterHint(); body.recheck(); });
        description.textProperty().addListener((o, a, b) -> updateAdvancedTitle());
        resumable.selectedProperty().addListener((o, a, b) -> { updateDirty(); updateContract(); updateAdvancedTitle(); body.recheck(); });
        operationPicker.valueProperty().addListener((o, a, b) -> updateContract());
        imports.textProperty().addListener((o, a, b) -> { updateDirty(); updateAdvancedTitle(); });
        sharedOperations.textProperty().addListener((o, a, b) -> { updateDirty(); updateContract(); updateAdvancedTitle(); });
        body.textProperty().addListener((o, a, b) -> updateDirty());

        updateDirty();
        updateAdvancedTitle();
        updateContract();
        updateAdvancedTitle();
        updateParameterHint();
    }

    private static Label helpBadge(String tooltipText) {
        var badge = new Label("?");
        badge.getStyleClass().add("routine-help-badge");
        var tip = new Tooltip(tooltipText);
        tip.setShowDelay(Duration.millis(150));
        tip.setShowDuration(Duration.seconds(15));
        tip.setHideDelay(Duration.millis(100));
        tip.setWrapText(true);
        tip.setMaxWidth(320);
        badge.setTooltip(tip);
        return badge;
    }

    private static VBox field(String labelText, String tooltipText, Node control) {
        var lbl = new Label(labelText);
        lbl.getStyleClass().add("routine-label");
        var header = new HBox(5, lbl, helpBadge(tooltipText));
        header.setAlignment(Pos.CENTER_LEFT);
        var box = new VBox(3, header, control);
        box.setMinWidth(0);
        return box;
    }

    private Tab buildToolkitTab() {
        toolkitFilter.setPromptText("Filter Toolkit facilities (e.g. forms, json, audio, pdf)…");
        HBox.setHgrow(toolkitFilter, Priority.ALWAYS);

        var openAllDocs = new Button("Open Toolkit Javadoc");
        openAllDocs.setMinWidth(Region.USE_PREF_SIZE);
        openAllDocs.setOnAction(e -> openToolkitDocumentation(null));

        toolkitFilter.textProperty().addListener((o, prev, value) -> {
            String needle = value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
            filteredToolkit.setPredicate(entry -> {
                if (needle.isEmpty()) return true;
                return entry.displayName().toLowerCase(Locale.ROOT).contains(needle)
                    || entry.className().toLowerCase(Locale.ROOT).contains(needle)
                    || entry.badge().toLowerCase(Locale.ROOT).contains(needle)
                    || entry.summary().toLowerCase(Locale.ROOT).contains(needle)
                    || entry.keyMethods().toLowerCase(Locale.ROOT).contains(needle);
            });
            if (!filteredToolkit.isEmpty() && toolkitList.getSelectionModel().getSelectedItem() == null) {
                toolkitList.getSelectionModel().selectFirst();
            }
        });

        toolkitList.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(ToolkitEntry entry, boolean empty) {
                super.updateItem(entry, empty);
                if (empty || entry == null) {
                    setText(null);
                    setGraphic(null);
                    setTooltip(null);
                    return;
                }
                var nameLabel = new Label(entry.displayName());
                nameLabel.setStyle("-fx-font-weight: 600; -fx-font-size: 12px;");
                var badgeLabel = new Label(entry.badge());
                badgeLabel.setStyle(
                    "Stage 2".equals(entry.badge())
                        ? "-fx-font-size: 10.5px; -fx-text-fill: #0969da; -fx-font-weight: 600;"
                        : "-fx-font-size: 10.5px; -fx-text-fill: #656d76;"
                );
                var spacer = new Region();
                HBox.setHgrow(spacer, Priority.ALWAYS);
                var row = new HBox(6, nameLabel, spacer, badgeLabel);
                row.setAlignment(Pos.CENTER_LEFT);
                setText(null);
                setGraphic(row);
                setTooltip(new Tooltip(entry.className()));
            }
        });

        var titleLbl = new Label();
        titleLbl.getStyleClass().add("routine-heading");

        var summaryLbl = new Label();
        summaryLbl.setWrapText(true);
        summaryLbl.setStyle("-fx-font-size: 12px; -fx-text-fill: #24292f;");

        var methodsLbl = new Label();
        methodsLbl.setWrapText(true);
        methodsLbl.setStyle("-fx-font-family: \"Consolas\"; -fx-font-size: 11px; -fx-text-fill: #57606a;");

        var snippetPreview = new TextArea();
        snippetPreview.setEditable(false);
        snippetPreview.setPrefRowCount(5);
        snippetPreview.setMinHeight(72);
        snippetPreview.getStyleClass().add("routine-mono-area");
        VBox.setVgrow(snippetPreview, Priority.ALWAYS);

        var insertBtn = new Button("Insert snippet");
        insertBtn.setMinWidth(Region.USE_PREF_SIZE);
        insertBtn.setTooltip(new Tooltip("Insert this starter snippet at the caret and add all required imports."));
        insertBtn.setOnAction(e -> insertToolkitEntry(toolkitList.getSelectionModel().getSelectedItem()));

        var openDocsBtn = new Button("Open Javadoc");
        openDocsBtn.setMinWidth(Region.USE_PREF_SIZE);
        openDocsBtn.setOnAction(e -> {
            var selected = toolkitList.getSelectionModel().getSelectedItem();
            openToolkitDocumentation(selected == null ? null : selected.className());
        });

        var actions = new HBox(8, insertBtn, openDocsBtn);
        actions.setAlignment(Pos.CENTER_LEFT);

        var detail = new VBox(6, titleLbl, summaryLbl, methodsLbl, snippetPreview, actions);
        detail.setPadding(new Insets(6, 8, 6, 8));
        detail.setMinWidth(0);

        toolkitList.getSelectionModel().selectedItemProperty().addListener((o, prev, selected) -> {
            boolean has = selected != null;
            insertBtn.setDisable(!has);
            if (!has) {
                titleLbl.setText("Select a Toolkit facility");
                summaryLbl.setText("");
                methodsLbl.setText("");
                snippetPreview.clear();
                return;
            }
            titleLbl.setText(selected.displayName() + "  (" + selected.className() + ")");
            summaryLbl.setText(selected.summary());
            methodsLbl.setText("Key methods: " + selected.keyMethods());
            snippetPreview.setText(selected.snippet());
        });
        toolkitList.getSelectionModel().selectFirst();

        var split = new SplitPane(toolkitList, detail);
        split.setDividerPositions(0.30);
        split.setMinHeight(0);
        VBox.setVgrow(split, Priority.ALWAYS);

        var topBar = new HBox(8, toolkitFilter, openAllDocs);
        topBar.setAlignment(Pos.CENTER_LEFT);

        var root = new VBox(6, topBar, split);
        root.setPadding(new Insets(6));
        root.setMinHeight(0);
        return new Tab("Toolkit", root);
    }

    private void insertToolkitEntry(ToolkitEntry entry) {
        if (entry == null) return;
        for (String imp : entry.imports()) {
            addEditorImport(imp);
        }
        String snippet = entry.snippet().endsWith("\n") ? entry.snippet() : entry.snippet() + "\n";
        body.replaceSelection(snippet);
        body.requestFocus();
    }

    private void openToolkitDocumentation(String className) {
        try {
            if (className != null && !className.isBlank()) {
                Documentation.open(className);
            } else {
                Documentation.openToolkit();
            }
        } catch (IOException | UnsupportedOperationException failure) {
            diagnostics.setText("Could not open Javadoc: " + failure.getMessage());
            bottomTabs.getSelectionModel().select(diagnosticsTab);
        }
    }

    private MenuButton buildTemplateMenu() {
        var menu = new MenuButton("Template");
        menu.setMinWidth(Region.USE_PREF_SIZE);
        menu.setTooltip(new Tooltip("Insert a starter Java snippet into the body."));

        menu.getItems().addAll(
            templateItem("Pass-through (return input)", () -> "return input;\n"),
            templateItem("Run an Operation", () -> {
                var selected = operationPicker.getValue();
                if (selected == null) {
                    diagnostics.setText("Pick an Operation from the dropdown next to Template first, then try again.");
                    bottomTabs.getSelectionModel().select(diagnosticsTab);
                    operationPicker.requestFocus();
                    return "";
                }
                addSelectedOperationImport();
                String varName = uniqueVarName(ClassNames.display(selected.className()));
                return operationCallSnippet(selected, varName) + "\nreturn " + varName + ";\n";
            }),
            templateItem("Emit intermediate output", () ->
                "output.accept(input);\nreturn input;\n"),
            templateItem("Ask owner & notify", () ->
                "core.notifyOwner(\"Working...\");\nString answer = core.askOwner(\"Proceed?\");\nreturn answer;\n"),
            templateItem("Resumable checkpoint", () -> {
                resumable.setSelected(true);
                return "var step1 = input;\ncheckpoint(step1);\nreturn step1;\n";
            })
        );
        return menu;
    }

    private MenuItem templateItem(String label, java.util.function.Supplier<String> snippet) {
        var item = new MenuItem(label);
        item.setOnAction(e -> {
            body.replaceSelection(snippet.get());
            body.requestFocus();
        });
        return item;
    }

    String operationCallSnippet(OperationDTO op) {
        return operationCallSnippet(op, uniqueVarName(ClassNames.display(op.className())));
    }

    private String operationCallSnippet(OperationDTO op, String varName) {
        String opDisplay = ClassNames.display(op.className());
        String returnComment = "";
        if (op.outputType() != null && op.outputType().name() != null) {
            String outDisplay = ClassNames.display(op.outputType().name());
            if (op.outputType().fields() != null && !op.outputType().fields().isEmpty()) {
                returnComment = " // returns " + outDisplay + " (" + formatFields(op.outputType()) + ")";
            } else {
                returnComment = " // returns " + outDisplay;
            }
        }
        if (op.inputType() == null || op.inputType().name().equals("java.lang.Void")) {
            return "var " + varName + " = core.run(" + opDisplay + ".class, null).await();" + returnComment;
        }
        String routineInput = getTypeText(inputType);
        String inputExpr;
        if (!routineInput.isBlank() && sameType(op.inputType().name(), routineInput)) {
            inputExpr = "input";
        } else {
            inputExpr = constructorSkeleton(op.inputType(), true);
        }
        return "var " + varName + " = core.run(\n    " + opDisplay + ".class,\n    "
            + inputExpr.replace("\n", "\n    ") + "\n).await();" + returnComment;
    }

    String uniqueVarName(String opDisplay) {
        String simple = opDisplay.contains(".")
            ? opDisplay.substring(opDisplay.lastIndexOf('.') + 1)
            : opDisplay;
        String base = simple.isEmpty() ? "result"
            : Character.toLowerCase(simple.charAt(0)) + simple.substring(1) + "Result";
        String bodyText = body.getText();
        if (!Pattern.compile("\\b" + Pattern.quote(base) + "\\b").matcher(bodyText).find()) {
            return base;
        }
        for (int i = 2; i < 100; i++) {
            String candidate = base + i;
            if (!Pattern.compile("\\b" + Pattern.quote(candidate) + "\\b").matcher(bodyText).find()) {
                return candidate;
            }
        }
        return base + System.currentTimeMillis();
    }

    private static void configureTypeCombo(ComboBox<String> combo) {
        combo.setEditable(true);
        combo.setMaxWidth(Double.MAX_VALUE);
        combo.setMinWidth(0);
        combo.getEditor().setPromptText("e.g. String");
        combo.getItems().setAll("String", "Integer", "Double", "Boolean", "Void");
    }

    private static String getTypeText(ComboBox<String> combo) {
        String editorText = combo.getEditor().getText();
        if (editorText != null) return editorText.strip();
        String value = combo.getValue();
        return value == null ? "" : value.strip();
    }

    private static void setTypeText(ComboBox<String> combo, String text) {
        String clean = text == null ? "" : text;
        combo.setValue(clean);
        combo.getEditor().setText(clean);
    }

    private void populateTypeChoices() {
        var types = new LinkedHashSet<String>();
        types.addAll(List.of("String", "Integer", "Double", "Boolean", "Void"));
        for (var fam : family.getItems()) {
            if (fam.inputType() != null && !fam.inputType().isBlank()) types.add(fam.inputType());
            if (fam.outputType() != null && !fam.outputType().isBlank()) types.add(fam.outputType());
        }
        for (var op : operationPicker.getItems()) {
            if (op.inputType() != null && op.inputType().name() != null && !op.inputType().name().isBlank()) {
                types.add(op.inputType().name());
            }
            if (op.outputType() != null && op.outputType().name() != null && !op.outputType().name().isBlank()) {
                types.add(op.outputType().name());
            }
        }
        String currentIn = getTypeText(inputType);
        String currentOut = getTypeText(outputType);
        inputType.getItems().setAll(types);
        outputType.getItems().setAll(types);
        setTypeText(inputType, currentIn);
        setTypeText(outputType, currentOut);
    }

    private void updateAdvancedTitle() {
        if (advancedPane == null) return;
        var summary = new ArrayList<String>();
        if (resumable.isSelected()) summary.add("Resumable");
        int importCount = readLines(imports).size();
        if (importCount > 0) summary.add(importCount + (importCount == 1 ? " import" : " imports"));
        int sharedCount = readLines(sharedOperations).size();
        if (sharedCount > 0) summary.add(sharedCount + " shared");
        if (!description.getText().isBlank()) summary.add("description");
        advancedPane.setText(summary.isEmpty()
            ? "Advanced (optional)"
            : "Advanced — " + String.join(", ", summary));
    }

    private static String defaultLiteral(TypeDTO type) {
        if (type == null || type.name() == null) return "null";
        String name = type.name();
        if (type.enumValues() != null && !type.enumValues().isEmpty()) {
            return ClassNames.display(name) + "." + type.enumValues().getFirst();
        }
        if (name.startsWith("java.util.List<")) return "List.of()";
        if (name.endsWith("[]")) return "new " + name.substring(0, name.length() - 2) + "[0]";
        return switch (name) {
            case "java.lang.String" -> "\"\"";
            case "int", "java.lang.Integer", "long", "java.lang.Long" -> "0";
            case "double", "java.lang.Double", "float", "java.lang.Float" -> "0.0";
            case "boolean", "java.lang.Boolean" -> "false";
            default -> "null";
        };
    }

    private static String constructorSkeleton(TypeDTO type) {
        return constructorSkeleton(type, false);
    }

    private static String constructorSkeleton(TypeDTO type, boolean multiline) {
        String display = ClassNames.display(type.name());
        if (type.fields() == null || type.fields().isEmpty()) {
            return defaultLiteral(type);
        }
        var args = type.fields().stream()
            .map(f -> defaultLiteral(f.type()) + " /* "
                + ClassNames.display(f.type() == null ? "?" : f.type().name())
                + " " + f.name() + " */")
            .toList();
        if (!multiline || args.size() == 1) {
            return "new " + display + "(" + String.join(", ", args) + ")";
        }
        return "new " + display + "(\n    " + String.join(",\n    ", args) + "\n)";
    }

    private void insertSelectedOperationCall() {
        var selected = operationPicker.getValue();
        if (selected == null) {
            diagnostics.setText("Pick an Operation from the dropdown to insert its call.");
            bottomTabs.getSelectionModel().select(diagnosticsTab);
            operationPicker.requestFocus();
            return;
        }
        addSelectedOperationImport();
        body.replaceSelection(operationCallSnippet(selected) + "\n");
        body.requestFocus();
    }

    private void applyShortcuts() {
        body.setShortcuts(
            keyBindings.get(KeyBindings.INSERT_BY_TITLE),
            keyBindings.get(KeyBindings.SUGGESTIONS)
        );
        body.recheck();
    }

    static String classNameFromTitle(String title) {
        if (title == null || title.isBlank()) return "";
        var result = new StringBuilder();
        for (String part : title.strip().split("[^A-Za-z0-9]+")) {
            if (part.isEmpty()) continue;
            result.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) result.append(part.substring(1));
        }
        if (result.isEmpty()) return "";
        if (Character.isDigit(result.charAt(0))) {
            result.insert(0, "Routine");
        }
        return result.toString();
    }

    String headerValidationError() {
        String name = className.getText().strip();
        if (name.isBlank()) {
            return "Enter a Title.";
        }
        for (String part : name.split("\\.", -1)) {
            if (!SourceVersion.isIdentifier(part) || SourceVersion.isKeyword(part)) {
                return "Class name '" + name + "' is not a valid Java class name.";
            }
        }
        if (activeSource == null || !activeSource.className().equalsIgnoreCase(name)) {
            for (var existing : allRoutines) {
                if (existing.className() != null && existing.className().equalsIgnoreCase(name)) {
                    return "A Routine named '" + existing.className() + "' already exists — pick a different Title.";
                }
            }
        }
        if (family.getValue() == null
            && (getTypeText(inputType).isBlank() || getTypeText(outputType).isBlank())) {
            return "Select a Family, or enter both Input type and Output type.";
        }
        return "";
    }

    private Set<String> knownOperationClassNames() {
        var names = new java.util.HashSet<String>();
        for (var operation : operationPicker.getItems()) {
            names.add(ClassNames.display(operation.className()));
            names.add(operation.className().replace('$', '.'));
        }
        for (var routine : allRoutines) {
            if (routine.className() != null && !routine.className().isBlank()) {
                names.add(ClassNames.display(routine.className()));
                names.add(routine.className().replace('$', '.'));
            }
        }
        return names;
    }

    private void updateParameterHint() {
        String text = body.getText();
        int caret = Math.max(0, Math.min(body.getCaretPosition(), text.length()));
        String before = text.substring(0, caret);

        var newMatcher = Pattern.compile(
            "\\bnew\\s+([A-Za-z_][A-Za-z0-9_.]*)\\s*\\([^);]*$"
        ).matcher(before);
        if (newMatcher.find()) {
            String ctorType = newMatcher.group(1);
            for (TypeDTO type : knownTypes()) {
                if (sameType(type.name(), ctorType) && type.fields() != null && !type.fields().isEmpty()) {
                    sigHint.setText(ClassNames.display(type.name()) + "(" + formatFields(type) + ")");
                    return;
                }
            }
        }

        var runMatcher = Pattern.compile(
            "\\bcore\\s*\\.\\s*run\\s*\\(\\s*([A-Za-z_][A-Za-z0-9_.]*)(?:\\.class)?[^;]*$"
        ).matcher(before);
        if (runMatcher.find()) {
            String opName = runMatcher.group(1);
            for (var op : operationPicker.getItems()) {
                if (sameType(op.className(), opName)) {
                    String inDesc = op.inputType() == null ? "?" : ClassNames.display(op.inputType().name());
                    String outDesc = op.outputType() == null ? "?" : ClassNames.display(op.outputType().name());
                    sigHint.setText(ClassNames.display(op.className()) + ".class : " + inDesc + " -> " + outDesc);
                    return;
                }
            }
        }

        sigHint.setText("");
    }

    private static String formatFields(TypeDTO type) {
        return String.join(", ", type.fields().stream()
            .map(f -> ClassNames.display(f.type() == null ? "?" : f.type().name()) + " " + f.name())
            .toList());
    }

    public void ensureLoaded() {
        if (!loaded) {
            refresh();
        }
    }

    private ListCell<FamilyDTO> familyCell() {
        return new ListCell<>() {
            @Override
            protected void updateItem(FamilyDTO item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : ClassNames.display(item.className()));
                setTooltip(empty || item == null ? null : new Tooltip(item.className()));
            }
        };
    }

    private ListCell<OperationDTO> operationCell() {
        return new ListCell<>() {
            @Override
            protected void updateItem(OperationDTO item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setTooltip(null);
                    return;
                }
                String label = item.title() != null && !item.title().isBlank()
                    ? item.title() + " (" + ClassNames.display(item.className()) + ")"
                    : ClassNames.display(item.className());
                setText(label);
                setTooltip(new Tooltip(item.className()));
            }
        };
    }

    private void updateContract() {
        var lines = new StringBuilder();
        var selectedFamily = family.getValue();
        String input = selectedFamily == null ? getTypeText(inputType) : selectedFamily.inputType();
        String output = selectedFamily == null ? getTypeText(outputType) : selectedFamily.outputType();

        lines.append("execute signature:\n  ")
            .append(output.isBlank() ? "<Output>" : ClassNames.display(output)).append(" execute(")
            .append(input.isBlank() ? "<Input>" : ClassNames.display(input)).append(" input, Consumer<")
            .append(output.isBlank() ? "<Output>" : ClassNames.display(output)).append("> output)\n\n")
            .append("Helpers:\n")
            .append("  core.run(Op.class, input).await()\n")
            .append("  output.accept(value)\n")
            .append("  core.askOwner(message)\n")
            .append("  core.notifyOwner(message)\n");
        if (resumable.isSelected()) {
            lines.append("  checkpoint(values...)\n");
        }
        lines.append("\nToolkit helpers:\n")
            .append("  See the Toolkit tab (RetainedInformation, DesktopForms.builder(),\n")
            .append("  ComputationalStateStore, Documents, DesktopText, ...) or click Docs.\n");

        if (selectedFamily != null) {
            lines.append("\nFamily: ").append(ClassNames.display(selectedFamily.className()))
                .append(" (").append(selectedFamily.className()).append(")\n");
            appendKnownType(lines, "Input", selectedFamily.inputType());
            appendKnownType(lines, "Output", selectedFamily.outputType());
        }

        var operation = operationPicker.getValue();
        if (operation != null) {
            lines.append("\nSelected Operation: ").append(ClassNames.display(operation.className()))
                .append(" (").append(operation.className()).append(")\n")
                .append(operationCallSnippet(operation)).append("\n");
            appendType(lines, "Input", operation.inputType(), "  ");
            appendType(lines, "Output", operation.outputType(), "  ");
        }
        contract.setText(lines.toString());
    }

    private void appendKnownType(StringBuilder lines, String label, String name) {
        TypeDTO type = null;
        for (var operation : operationPicker.getItems()) {
            if (operation.inputType() != null && name.equals(operation.inputType().name())) {
                type = operation.inputType();
                break;
            }
            if (operation.outputType() != null && name.equals(operation.outputType().name())) {
                type = operation.outputType();
                break;
            }
        }
        if (type == null) {
            lines.append("  ").append(label).append(": ")
                .append(ClassNames.display(name)).append(" (").append(name).append(")\n");
        } else {
            appendType(lines, label, type, "  ");
        }
    }

    private static void appendType(StringBuilder lines, String label, TypeDTO type, String indent) {
        if (type == null) return;
        lines.append(indent).append(label).append(": ")
            .append(ClassNames.display(type.name())).append(" (")
            .append(type.name()).append(")\n");
        if (type.enumValues() != null) {
            lines.append(indent).append("  enum: ")
                .append(String.join(", ", type.enumValues())).append('\n');
        }
        if (type.elementType() != null) {
            appendType(lines, "element", type.elementType(), indent + "  ");
        }
        if (type.fields() != null) {
            for (FieldDTO field : type.fields()) {
                appendType(lines, field.name(), field.type(), indent + "  ");
            }
        }
    }

    void addSelectedOperationImport() {
        var operation = operationPicker.getValue();
        if (operation == null) return;
        var existing = new ArrayList<>(readImports());
        var normalized = new LinkedHashSet<String>();
        for (String line : existing) {
            String norm = normalizeImportEntry(line);
            if (!norm.isEmpty()) normalized.add(norm);
        }
        var toAdd = new LinkedHashSet<String>();
        String opImport = topLevelImportName(operation.className());
        if (opImport != null) toAdd.add(opImport);
        addImportableType(toAdd, operation.inputType(), new HashSet<>());
        addImportableType(toAdd, operation.outputType(), new HashSet<>());
        boolean changed = false;
        for (String candidate : toAdd) {
            String resolved = topLevelImportName(candidate);
            if (resolved != null && normalized.add(resolved)) {
                existing.add(resolved);
                changed = true;
            }
        }
        if (changed) {
            imports.setText(String.join("\n", existing));
        }
    }

    private static void addImportableType(Set<String> target, TypeDTO type, Set<String> seen) {
        if (type == null || type.name() == null || !seen.add(type.name())) return;
        String raw = stripArraySuffix(stripWildcardBound(type.name().strip()));
        int genericStart = raw.indexOf('<');
        if (genericStart >= 0) {
            String outer = raw.substring(0, genericStart).strip();
            String outerImport = topLevelImportName(outer);
            if (outerImport != null) {
                target.add(outerImport);
            }
        } else if (!raw.isEmpty()) {
            if (type.elementType() != null && !type.name().endsWith("[]")) {
                target.add("java.util.List");
            }
            String resolved = topLevelImportName(raw);
            if (resolved != null) {
                target.add(resolved);
            }
        }
        addImportableType(target, type.elementType(), seen);
        if (type.fields() != null) {
            for (FieldDTO field : type.fields()) {
                addImportableType(target, field.type(), seen);
            }
        }
    }

    private static String stripArraySuffix(String name) {
        while (name.endsWith("[]")) {
            name = name.substring(0, name.length() - 2);
        }
        return name;
    }

    private static String stripWildcardBound(String name) {
        if (name == null) return "";
        String s = name.strip();
        if (s.equals("?")) return "";
        if (s.startsWith("?")) {
            String rest = s.substring(1).stripLeading();
            if (rest.startsWith("extends ") || rest.startsWith("extends\t")) {
                return rest.substring("extends".length()).strip();
            }
            if (rest.startsWith("super ") || rest.startsWith("super\t")) {
                return rest.substring("super".length()).strip();
            }
            return "";
        }
        return s;
    }

    private static boolean isValidQualifiedIdentifier(String qname) {
        if (qname == null || qname.isBlank()) return false;
        for (String part : qname.split("\\.", -1)) {
            if (!SourceVersion.isIdentifier(part) || SourceVersion.isKeyword(part)) {
                return false;
            }
        }
        return true;
    }

    static String normalizeImportEntry(String entry) {
        if (entry == null) return "";
        String normalized = entry.strip();
        if (normalized.startsWith("import ")) {
            normalized = normalized.substring("import ".length()).strip();
        }
        if (normalized.endsWith(";")) {
            normalized = normalized.substring(0, normalized.length() - 1).strip();
        }
        return normalized.replace('$', '.');
    }

    static String topLevelImportName(String className) {
        if (className == null || className.isBlank()) return null;
        String canonical = normalizeImportEntry(className);
        if (canonical.startsWith("static ")) {
            String rest = canonical.substring("static ".length()).strip();
            String target = rest.endsWith(".*") ? rest.substring(0, rest.length() - 2) : rest;
            return target.contains(".") && isValidQualifiedIdentifier(target) ? "static " + rest : null;
        }
        canonical = stripWildcardBound(canonical);
        if (!canonical.contains(".") || canonical.contains("<") || canonical.endsWith("[]")) {
            return null;
        }
        if (canonical.endsWith(".*")) {
            String pkg = canonical.substring(0, canonical.length() - 2);
            return isValidQualifiedIdentifier(pkg) ? canonical : null;
        }
        if (!isValidQualifiedIdentifier(canonical)) {
            return null;
        }
        String display = ClassNames.display(canonical);
        int start = canonical.length() - display.length();
        int nested = display.indexOf('.');
        String resolved = nested < 0 ? canonical : canonical.substring(0, start) + display.substring(0, nested);
        if (resolved.startsWith("java.lang.") && resolved.indexOf('.', "java.lang.".length()) < 0) {
            return null;
        }
        return resolved;
    }

    private List<RoutineCodeArea.TitleEntry> titleEntries() {
        var entries = new LinkedHashMap<String, RoutineCodeArea.TitleEntry>();
        for (var operation : operationPicker.getItems()) {
            addTitleEntry(entries, operation.title(), operation.className());
        }
        for (var routine : allRoutines) {
            addTitleEntry(entries, routine.title(), routine.className());
        }
        return List.copyOf(entries.values());
    }

    private static void addTitleEntry(
        Map<String, RoutineCodeArea.TitleEntry> target,
        String title,
        String className
    ) {
        if (title == null || title.isBlank() || className == null || className.isBlank()) return;
        String canonical = className.replace('$', '.');
        String display = ClassNames.display(canonical);
        String importName = topLevelImportName(canonical);
        target.putIfAbsent(canonical, new RoutineCodeArea.TitleEntry(title.strip(), display, importName));
    }

    void addEditorImport(String name) {
        String resolved = topLevelImportName(name);
        if (resolved == null) return;
        var existing = new ArrayList<>(readImports());
        var normalized = new LinkedHashSet<String>();
        for (String line : existing) {
            String norm = normalizeImportEntry(line);
            if (!norm.isEmpty()) normalized.add(norm);
        }
        if (normalized.add(resolved)) {
            existing.add(resolved);
            imports.setText(String.join("\n", existing));
        }
    }

    private List<RoutineCodeArea.Suggestion> editorSuggestions() {
        var result = new ArrayList<RoutineCodeArea.Suggestion>();
        String before = body.getText().substring(0, body.getCaretPosition());
        int prefix = before.length();
        while (prefix > 0 && Character.isJavaIdentifierPart(before.charAt(prefix - 1))) prefix--;
        String context = before.substring(0, prefix);

        if (Pattern.compile("(?s)(?:^|.*[^A-Za-z0-9_.$])core\\s*\\.\\s*$").matcher(context).matches()) {
            for (String value : List.of(
                "run(",
                "askOwner(",
                "notifyOwner(",
                "getRun(",
                "getDatabase()",
                "getSystemResources()",
                "getOperations()",
                "getFamilies()"
            )) {
                result.add(new RoutineCodeArea.Suggestion(value, null));
            }
        } else if (Pattern.compile("(?s)(?:^|.*[^A-Za-z0-9_.$])output\\s*\\.\\s*$").matcher(context).matches()) {
            result.add(new RoutineCodeArea.Suggestion("accept(", null));
        } else if (Pattern.compile("(?s).*\\bcore\\s*\\.\\s*run\\s*\\(\\s*$").matcher(context).matches()) {
            for (var operation : operationPicker.getItems()) {
                String canonical = operation.className().replace('$', '.');
                result.add(new RoutineCodeArea.Suggestion(
                    ClassNames.display(canonical) + ".class",
                    topLevelImportName(canonical)
                ));
            }
            for (var item : family.getItems()) {
                String canonical = item.className().replace('$', '.');
                result.add(new RoutineCodeArea.Suggestion(
                    ClassNames.display(canonical) + ".class",
                    topLevelImportName(canonical)
                ));
            }
            for (String declaration : readLines(sharedOperations)) {
                var parts = declaration.strip().split("\\s+");
                if (parts.length == 2) {
                    result.add(new RoutineCodeArea.Suggestion(parts[1], null));
                }
            }
        } else if (Pattern.compile("(?s).*\\bnew\\s+$").matcher(context).matches()) {
            for (TypeDTO type : knownTypes()) {
                if (type.fields() == null || type.fields().isEmpty()) continue;
                result.add(new RoutineCodeArea.Suggestion(
                    constructorSkeleton(type).substring(4),
                    topLevelImportName(type.name())
                ));
            }
            result.add(new RoutineCodeArea.Suggestion("RetainedInformation()", "escoria.toolkit.RetainedInformation"));
            result.add(new RoutineCodeArea.Suggestion("ComputationalStateStore()", "escoria.toolkit.ComputationalStateStore"));
            result.add(new RoutineCodeArea.Suggestion("DesktopText.Style(", "escoria.toolkit.DesktopText"));
        } else if (context.endsWith(".")) {
            String expr = extractTrailingExpression(context);
            if (!expr.isEmpty()) {
                addToolkitStaticMembers(result, expr);
                addNestedTypes(result, expr);
                addEnumSuggestions(result, expr);

                String inferredType = inferExpressionType(expr, before, new HashSet<>());
                if (inferredType != null && !inferredType.isBlank()) {
                    addMembersForType(result, inferredType);
                }
            }
        } else {
            for (var operation : operationPicker.getItems()) addTypeSuggestion(result, operation.className());
            for (var item : family.getItems()) addTypeSuggestion(result, item.className());
            for (TypeDTO type : knownTypes()) {
                addTypeSuggestion(result, type.name());
                if (type.fields() != null && !type.fields().isEmpty()) {
                    result.add(new RoutineCodeArea.Suggestion(
                        constructorSkeleton(type),
                        topLevelImportName(type.name())
                    ));
                }
            }
            for (String value : List.of(
                "core",
                "core.run(",
                "core.askOwner(",
                "core.notifyOwner(",
                "input",
                "output",
                "output.accept("
            )) {
                result.add(new RoutineCodeArea.Suggestion(value, null));
            }
            if (resumable.isSelected()) {
                result.add(new RoutineCodeArea.Suggestion("checkpoint(", null));
            }
            for (String declaration : readLines(sharedOperations)) {
                var parts = declaration.strip().split("\\s+");
                if (parts.length == 2) {
                    result.add(new RoutineCodeArea.Suggestion(parts[1], null));
                }
            }
            addTopLevelToolkitSuggestions(result);
        }
        return result;
    }

    private static void addTopLevelToolkitSuggestions(List<RoutineCodeArea.Suggestion> result) {
        addToolkitSuggestion(result, "RetainedInformation", "escoria.toolkit.RetainedInformation");
        addToolkitSuggestion(result, "RetainedInformation.Format", "escoria.toolkit.RetainedInformation");
        addToolkitSuggestion(result, "DesktopForms", "escoria.toolkit.DesktopForms");
        addToolkitSuggestion(result, "DesktopForms.builder()", "escoria.toolkit.DesktopForms");
        addToolkitSuggestion(result, "DesktopForms.Values", "escoria.toolkit.DesktopForms");
        addToolkitSuggestion(result, "ComputationalStateStore", "escoria.toolkit.ComputationalStateStore");
        addToolkitSuggestion(result, "ComputationalStateStore.Metadata", "escoria.toolkit.ComputationalStateStore");
        addToolkitSuggestion(result, "Documents", "escoria.toolkit.Documents");
        addToolkitSuggestion(result, "Documents.read(", "escoria.toolkit.Documents");
        addToolkitSuggestion(result, "DesktopText", "escoria.toolkit.DesktopText");
        addToolkitSuggestion(result, "DesktopText.showText(", "escoria.toolkit.DesktopText");
        addToolkitSuggestion(result, "DesktopText.Position", "escoria.toolkit.DesktopText");
        addToolkitSuggestion(result, "DesktopAccess", "escoria.toolkit.DesktopAccess");
        addToolkitSuggestion(result, "DesktopSelection", "escoria.toolkit.DesktopSelection");
        addToolkitSuggestion(result, "DesktopSelection.system()", "escoria.toolkit.DesktopSelection");
        addToolkitSuggestion(result, "DesktopApplications", "escoria.toolkit.DesktopApplications");
        addToolkitSuggestion(result, "ForegroundApplication", "escoria.toolkit.ForegroundApplication");
        addToolkitSuggestion(result, "MouseButtons", "escoria.toolkit.MouseButtons");
        addToolkitSuggestion(result, "MouseButtons.Button", "escoria.toolkit.MouseButtons");
        addToolkitSuggestion(result, "AudioCapture", "escoria.toolkit.AudioCapture");
        addToolkitSuggestion(result, "AudioPlayback", "escoria.toolkit.AudioPlayback");
        addToolkitSuggestion(result, "TextProcessing", "escoria.toolkit.TextProcessing");
        addToolkitSuggestion(result, "TextProcessing.normalize(", "escoria.toolkit.TextProcessing");
        addToolkitSuggestion(result, "TextProcessing.tokenize(", "escoria.toolkit.TextProcessing");
        addToolkitSuggestion(result, "TextProcessing.sentences(", "escoria.toolkit.TextProcessing");
        addToolkitSuggestion(result, "TextProcessing.cosine(", "escoria.toolkit.TextProcessing");
        addToolkitSuggestion(result, "NumericStatistics", "escoria.toolkit.NumericStatistics");
        addToolkitSuggestion(result, "NumericStatistics.summarize(", "escoria.toolkit.NumericStatistics");
    }

    private static void addToolkitSuggestion(
        List<RoutineCodeArea.Suggestion> result,
        String text,
        String importName
    ) {
        result.add(new RoutineCodeArea.Suggestion(text, importName));
    }

    private static void addToolkitStaticMembers(List<RoutineCodeArea.Suggestion> result, String expr) {
        String q = expr.strip();
        switch (q) {
            case "RetainedInformation", "escoria.toolkit.RetainedInformation" ->
                addToolkitSuggestion(result, "Format", "escoria.toolkit.RetainedInformation");
            case "RetainedInformation.Format", "escoria.toolkit.RetainedInformation.Format" -> {
                for (String value : List.of("TEXT", "JSON", "PROPERTIES")) {
                    addToolkitSuggestion(result, value, "escoria.toolkit.RetainedInformation");
                }
            }
            case "DesktopForms", "escoria.toolkit.DesktopForms" -> {
                for (String value : List.of(
                    "builder()", "prompt(", "Builder", "Values", "Form", "Field",
                    "TextField", "NumberField", "OptionalNumberField", "FlagField",
                    "ChoiceField", "MultiChoiceField", "PathField", "OptionalPathField", "CustomField"
                )) {
                    addToolkitSuggestion(result, value, "escoria.toolkit.DesktopForms");
                }
            }
            case "ComputationalStateStore", "escoria.toolkit.ComputationalStateStore" -> {
                addToolkitSuggestion(result, "Metadata", "escoria.toolkit.ComputationalStateStore");
                addToolkitSuggestion(result, "Artifact", "escoria.toolkit.ComputationalStateStore");
            }
            case "ComputationalStateStore.Metadata", "escoria.toolkit.ComputationalStateStore.Metadata" -> {
                addToolkitSuggestion(result, "format(", "escoria.toolkit.ComputationalStateStore");
                addToolkitSuggestion(result, "vectors(", "escoria.toolkit.ComputationalStateStore");
            }
            case "Documents", "escoria.toolkit.Documents" -> {
                for (String value : List.of("read(", "readPdf(", "readDocx(", "chunk(")) {
                    addToolkitSuggestion(result, value, "escoria.toolkit.Documents");
                }
            }
            case "DesktopText", "escoria.toolkit.DesktopText" -> {
                for (String value : List.of("showText(", "showSuggestion(", "watchSelectionHover(", "Position", "Style", "Overlay")) {
                    addToolkitSuggestion(result, value, "escoria.toolkit.DesktopText");
                }
            }
            case "DesktopText.Position", "escoria.toolkit.DesktopText.Position" -> {
                for (String value : List.of("TOP_LEFT", "TOP_RIGHT", "BOTTOM_LEFT", "BOTTOM_RIGHT", "CENTER")) {
                    addToolkitSuggestion(result, value, "escoria.toolkit.DesktopText");
                }
            }
            case "DesktopText.Style", "escoria.toolkit.DesktopText.Style" ->
                addToolkitSuggestion(result, "defaults()", "escoria.toolkit.DesktopText");
            case "DesktopAccess", "escoria.toolkit.DesktopAccess" -> {
                for (String value : List.of("capture(", "captureAroundPointer(", "Capture")) {
                    addToolkitSuggestion(result, value, "escoria.toolkit.DesktopAccess");
                }
            }
            case "DesktopSelection", "escoria.toolkit.DesktopSelection" ->
                addToolkitSuggestion(result, "system()", "escoria.toolkit.DesktopSelection");
            case "DesktopApplications", "escoria.toolkit.DesktopApplications" -> {
                for (String value : List.of("system()", "Application", "Window", "HandoffStatus", "Handoff")) {
                    addToolkitSuggestion(result, value, "escoria.toolkit.DesktopApplications");
                }
            }
            case "DesktopApplications.HandoffStatus", "escoria.toolkit.DesktopApplications.HandoffStatus" -> {
                for (String value : List.of("FOCUSED", "FOCUS_NOT_VERIFIED", "WINDOW_NOT_READY", "AMBIGUOUS")) {
                    addToolkitSuggestion(result, value, "escoria.toolkit.DesktopApplications");
                }
            }
            case "ForegroundApplication", "escoria.toolkit.ForegroundApplication" ->
                addToolkitSuggestion(result, "system()", "escoria.toolkit.ForegroundApplication");
            case "MouseButtons", "escoria.toolkit.MouseButtons" -> {
                addToolkitSuggestion(result, "system()", "escoria.toolkit.MouseButtons");
                addToolkitSuggestion(result, "Button", "escoria.toolkit.MouseButtons");
            }
            case "MouseButtons.Button", "escoria.toolkit.MouseButtons.Button" -> {
                for (String value : List.of("LEFT", "RIGHT", "MIDDLE", "X1", "X2")) {
                    addToolkitSuggestion(result, value, "escoria.toolkit.MouseButtons");
                }
            }
            case "AudioCapture", "escoria.toolkit.AudioCapture" -> {
                for (String value : List.of("openMicrophone()", "openMicrophone(", "devices(", "SPEECH_PCM")) {
                    addToolkitSuggestion(result, value, "escoria.toolkit.AudioCapture");
                }
            }
            case "AudioPlayback", "escoria.toolkit.AudioPlayback" -> {
                for (String value : List.of("open(", "devices(", "Gain")) {
                    addToolkitSuggestion(result, value, "escoria.toolkit.AudioPlayback");
                }
            }
            case "TextProcessing", "escoria.toolkit.TextProcessing" -> {
                for (String value : List.of("normalize(", "tokenize(", "termFrequencies(", "sentences(", "levenshtein(", "cosine(", "softmax(")) {
                    addToolkitSuggestion(result, value, "escoria.toolkit.TextProcessing");
                }
            }
            case "NumericStatistics", "escoria.toolkit.NumericStatistics" -> {
                addToolkitSuggestion(result, "summarize(", "escoria.toolkit.NumericStatistics");
                addToolkitSuggestion(result, "Summary", "escoria.toolkit.NumericStatistics");
            }
            default -> {}
        }
    }

    private void addMembersForType(List<RoutineCodeArea.Suggestion> result, String typeName) {
        if (typeName == null || typeName.isBlank()) return;
        String canonical = typeName.strip().replace('$', '.');
        switch (canonical) {
            case "escoria.core.Run", "Run" -> {
                for (String value : List.of(
                    "await()", "getId()", "getOutput()", "getIntermediateOutputs()",
                    "getInput()", "getCallerId()", "getStartedAt()", "getFinishedAt()", "getException()"
                )) {
                    result.add(new RoutineCodeArea.Suggestion(value, null));
                }
                return;
            }
            case "escoria.toolkit.RetainedInformation", "RetainedInformation" -> {
                for (String value : List.of(
                    "findText(", "readText(", "writeText(", "updateText(",
                    "readLines(", "writeLines(", "appendLine(", "updateLines(",
                    "readEntries(", "getEntry(", "writeEntries(", "putEntry(", "updateEntries(",
                    "findJson(", "readJson(", "writeJson(", "updateJson(",
                    "readJsonList(", "writeJsonList(", "appendJsonList(", "updateJsonList(",
                    "readJsonMap(", "writeJsonMap(", "updateJsonMap(",
                    "exists(", "delete(", "list(", "pathOf("
                )) {
                    result.add(new RoutineCodeArea.Suggestion(value, null));
                }
                return;
            }
            case "escoria.toolkit.ComputationalStateStore", "ComputationalStateStore" -> {
                for (String value : List.of(
                    "save(", "exists(", "load(", "read(", "find(", "findArtifact(", "update(", "delete(", "list("
                )) {
                    result.add(new RoutineCodeArea.Suggestion(value, null));
                }
                return;
            }
            case "escoria.toolkit.ComputationalStateStore.Metadata", "ComputationalStateStore.Metadata", "Metadata" -> {
                for (String value : List.of("format()", "modelId()", "dimensions()")) {
                    result.add(new RoutineCodeArea.Suggestion(value, null));
                }
                return;
            }
            case "escoria.toolkit.ComputationalStateStore.Artifact", "ComputationalStateStore.Artifact", "Artifact" -> {
                for (String value : List.of("metadata()", "payload()")) {
                    result.add(new RoutineCodeArea.Suggestion(value, null));
                }
                return;
            }
            case "escoria.toolkit.DesktopForms.Builder", "DesktopForms.Builder", "Builder" -> {
                for (String value : List.of(
                    "text(", "textArea(", "secret(", "integer(", "optionalInteger(",
                    "decimal(", "optionalDecimal(", "flag(", "choice(", "multiChoice(",
                    "path(", "optionalPath(", "note(", "component(", "custom(",
                    "validate(", "build()", "build(", "prompt("
                )) {
                    result.add(new RoutineCodeArea.Suggestion(value, null));
                }
                return;
            }
            case "escoria.toolkit.DesktopForms.Values", "DesktopForms.Values", "Values" -> {
                for (String value : List.of("get(", "contains(", "size()")) {
                    result.add(new RoutineCodeArea.Suggestion(value, null));
                }
                return;
            }
            case "escoria.toolkit.DesktopForms.Form", "DesktopForms.Form", "Form" -> {
                for (String value : List.of("content()", "answer()")) {
                    result.add(new RoutineCodeArea.Suggestion(value, null));
                }
                return;
            }
            case "escoria.toolkit.DesktopForms.TextField", "DesktopForms.TextField", "TextField" -> {
                for (String value : List.of("required()", "trimmed()", "hint(", "validate(")) {
                    result.add(new RoutineCodeArea.Suggestion(value, null));
                }
                return;
            }
            case "escoria.toolkit.DesktopForms.NumberField", "DesktopForms.NumberField", "NumberField",
                 "escoria.toolkit.DesktopForms.OptionalNumberField", "DesktopForms.OptionalNumberField", "OptionalNumberField" -> {
                for (String value : List.of("min(", "max(", "range(", "hint(", "validate(")) {
                    result.add(new RoutineCodeArea.Suggestion(value, null));
                }
                return;
            }
            case "escoria.toolkit.DesktopForms.FlagField", "DesktopForms.FlagField", "FlagField",
                 "escoria.toolkit.DesktopForms.CustomField", "DesktopForms.CustomField", "CustomField" -> {
                for (String value : List.of("hint(", "validate(")) {
                    result.add(new RoutineCodeArea.Suggestion(value, null));
                }
                return;
            }
            case "escoria.toolkit.DesktopForms.ChoiceField", "DesktopForms.ChoiceField", "ChoiceField" -> {
                for (String value : List.of("display(", "hint(", "validate(")) {
                    result.add(new RoutineCodeArea.Suggestion(value, null));
                }
                return;
            }
            case "escoria.toolkit.DesktopForms.MultiChoiceField", "DesktopForms.MultiChoiceField", "MultiChoiceField" -> {
                for (String value : List.of("required()", "minSelected(", "display(", "hint(", "validate(")) {
                    result.add(new RoutineCodeArea.Suggestion(value, null));
                }
                return;
            }
            case "escoria.toolkit.DesktopForms.PathField", "DesktopForms.PathField", "PathField",
                 "escoria.toolkit.DesktopForms.OptionalPathField", "DesktopForms.OptionalPathField", "OptionalPathField" -> {
                for (String value : List.of("filesOnly()", "directoriesOnly()", "existing()", "hint(", "validate(")) {
                    result.add(new RoutineCodeArea.Suggestion(value, null));
                }
                return;
            }
            case "escoria.toolkit.DesktopSelection", "DesktopSelection" -> {
                result.add(new RoutineCodeArea.Suggestion("underPointer()", null));
                return;
            }
            case "escoria.toolkit.DesktopApplications", "DesktopApplications" -> {
                for (String value : List.of("discover()", "launch(", "handoff(")) {
                    result.add(new RoutineCodeArea.Suggestion(value, null));
                }
                return;
            }
            case "escoria.toolkit.DesktopApplications.Application", "DesktopApplications.Application" -> {
                result.add(new RoutineCodeArea.Suggestion("id()", null));
                result.add(new RoutineCodeArea.Suggestion("title()", null));
                return;
            }
            case "escoria.toolkit.DesktopApplications.Window", "DesktopApplications.Window" -> {
                result.add(new RoutineCodeArea.Suggestion("title()", null));
                result.add(new RoutineCodeArea.Suggestion("processId()", null));
                return;
            }
            case "escoria.toolkit.DesktopApplications.Handoff", "DesktopApplications.Handoff" -> {
                result.add(new RoutineCodeArea.Suggestion("status()", null));
                result.add(new RoutineCodeArea.Suggestion("launchRequested()", null));
                return;
            }
            case "escoria.toolkit.ForegroundApplication", "ForegroundApplication" -> {
                result.add(new RoutineCodeArea.Suggestion("processId()", null));
                return;
            }
            case "escoria.toolkit.MouseButtons", "MouseButtons" -> {
                result.add(new RoutineCodeArea.Suggestion("isDown(", null));
                return;
            }
            case "escoria.toolkit.AudioCapture", "AudioCapture" -> {
                for (String value : List.of("stream()", "recordWave(", "close()")) {
                    result.add(new RoutineCodeArea.Suggestion(value, null));
                }
                return;
            }
            case "escoria.toolkit.AudioPlayback", "AudioPlayback" -> {
                for (String value : List.of(
                    "play()", "pause()", "stop()", "seek(", "isPlaying()",
                    "position()", "duration()", "supportsGain()", "gain()",
                    "setGain(", "supportsMute()", "isMuted()", "setMuted(", "close()"
                )) {
                    result.add(new RoutineCodeArea.Suggestion(value, null));
                }
                return;
            }
            case "escoria.toolkit.AudioPlayback.Gain", "AudioPlayback.Gain" -> {
                for (String value : List.of("minimum()", "maximum()", "current()")) {
                    result.add(new RoutineCodeArea.Suggestion(value, null));
                }
                return;
            }
            case "escoria.toolkit.DesktopText.Overlay", "DesktopText.Overlay", "Overlay" -> {
                result.add(new RoutineCodeArea.Suggestion("close()", null));
                return;
            }
            case "escoria.toolkit.DesktopText.Style", "DesktopText.Style" -> {
                for (String value : List.of("position()", "color()", "fontSize()")) {
                    result.add(new RoutineCodeArea.Suggestion(value, null));
                }
                return;
            }
            case "escoria.toolkit.DesktopAccess.Capture", "DesktopAccess.Capture", "Capture" -> {
                for (String value : List.of("findExact(", "screen()", "x()", "y()", "image()")) {
                    result.add(new RoutineCodeArea.Suggestion(value, null));
                }
                return;
            }
            case "escoria.toolkit.NumericStatistics.Summary", "NumericStatistics.Summary", "Summary" -> {
                for (String value : List.of("count()", "min()", "max()", "mean()", "stdDev()", "median()", "q1()", "q3()", "mad()")) {
                    result.add(new RoutineCodeArea.Suggestion(value, null));
                }
                return;
            }
            case "java.util.Optional", "Optional",
                 "escoria.toolkit.DesktopForms.OptionalValues",
                 "escoria.toolkit.DesktopSelection.Optional",
                 "escoria.toolkit.DesktopApplications.Optional",
                 "escoria.toolkit.ForegroundApplication.Optional",
                 "escoria.toolkit.MouseButtons.Optional" -> {
                for (String value : List.of("isPresent()", "isEmpty()", "orElseThrow()", "orElse(", "get()", "ifPresent(", "map(")) {
                    result.add(new RoutineCodeArea.Suggestion(value, null));
                }
                return;
            }
            default -> {}
        }
        addFields(result, canonical);
    }

    private static String extractTrailingExpression(String context) {
        int i = context.length() - 1;
        if (i < 0 || context.charAt(i) != '.') return "";
        i--;
        int start = i + 1;
        while (i >= 0) {
            while (i >= 0 && Character.isWhitespace(context.charAt(i))) i--;
            if (i < 0) break;
            char ch = context.charAt(i);
            if (ch == ')') {
                int open = findMatchingOpenParen(context, i);
                if (open < 0) break;
                i = open - 1;
                while (i >= 0 && Character.isWhitespace(context.charAt(i))) i--;
                while (i >= 0 && Character.isJavaIdentifierPart(context.charAt(i))) i--;
                start = i + 1;
            } else if (Character.isJavaIdentifierPart(ch)) {
                while (i >= 0 && Character.isJavaIdentifierPart(context.charAt(i))) i--;
                start = i + 1;
            } else {
                break;
            }
            int beforeSeg = i;
            while (beforeSeg >= 0 && Character.isWhitespace(context.charAt(beforeSeg))) beforeSeg--;
            if (beforeSeg >= 0 && context.charAt(beforeSeg) == '.') {
                i = beforeSeg - 1;
            } else {
                break;
            }
        }
        String expr = context.substring(start, context.length() - 1).strip();
        if (start > 0 && Pattern.compile("(?s).*\\bnew\\s+$").matcher(context.substring(0, start)).matches()) {
            expr = "new " + expr;
        }
        return expr;
    }

    private static int findMatchingOpenParen(String text, int closeIndex) {
        int depth = 0;
        boolean inString = false;
        boolean inChar = false;
        for (int i = closeIndex; i >= 0; i--) {
            char c = text.charAt(i);
            if (c == '"' && !inChar && !isEscapedBackwards(text, i)) {
                inString = !inString;
                continue;
            }
            if (c == '\'' && !inString && !isEscapedBackwards(text, i)) {
                inChar = !inChar;
                continue;
            }
            if (inString || inChar) continue;
            if (c == ')') depth++;
            else if (c == '(' && --depth == 0) return i;
        }
        return -1;
    }

    private static boolean isEscapedBackwards(String text, int index) {
        int backslashes = 0;
        for (int i = index - 1; i >= 0 && text.charAt(i) == '\\'; i--) {
            backslashes++;
        }
        return (backslashes & 1) == 1;
    }

    private String inferExpressionType(String rawExpr, String scopeSource, Set<String> visitedVars) {
        if (rawExpr == null) return null;
        String expr = rawExpr.strip();
        if (expr.isEmpty()) return null;

        if (expr.startsWith("new ")) {
            String rest = expr.substring(4).strip();
            int paren = rest.indexOf('(');
            String type = paren < 0 ? rest : rest.substring(0, paren).strip();
            int generic = type.indexOf('<');
            if (generic >= 0) type = type.substring(0, generic).strip();
            return qualifyToolkitIfSimple(type);
        }

        if (expr.endsWith(")")) {
            int openParen = findMatchingOpenParen(expr, expr.length() - 1);
            if (openParen < 0) return null;
            String head = expr.substring(0, openParen).strip();
            String args = expr.substring(openParen + 1, expr.length() - 1).strip();

            int dot = lastTopLevelDot(head);
            if (dot < 0) return null;
            String receiver = head.substring(0, dot).strip();
            String method = head.substring(dot + 1).strip();

            if ("core".equals(receiver) && "run".equals(method)) {
                return "escoria.core.Run";
            }
            if ("await".equals(method)) {
                OperationDTO op = resolveRunOperation(receiver, scopeSource, visitedVars);
                if (op != null && op.outputType() != null) {
                    return op.outputType().name();
                }
                return null;
            }
            if ("DesktopForms".equals(receiver) || "escoria.toolkit.DesktopForms".equals(receiver)) {
                if ("builder".equals(method)) return "escoria.toolkit.DesktopForms.Builder";
                if ("prompt".equals(method)) return "java.util.Optional";
            }
            if ("DesktopText".equals(receiver) || "escoria.toolkit.DesktopText".equals(receiver)) {
                if ("showText".equals(method) || "showSuggestion".equals(method)) {
                    return "escoria.toolkit.DesktopText.Overlay";
                }
            }
            if ("DesktopAccess".equals(receiver) || "escoria.toolkit.DesktopAccess".equals(receiver)) {
                if ("capture".equals(method) || "captureAroundPointer".equals(method)) {
                    return "escoria.toolkit.DesktopAccess.Capture";
                }
            }
            if ("DesktopSelection".equals(receiver) || "escoria.toolkit.DesktopSelection".equals(receiver)) {
                if ("system".equals(method)) return "escoria.toolkit.DesktopSelection.Optional";
            }
            if ("DesktopApplications".equals(receiver) || "escoria.toolkit.DesktopApplications".equals(receiver)) {
                if ("system".equals(method)) return "escoria.toolkit.DesktopApplications.Optional";
            }
            if ("ForegroundApplication".equals(receiver) || "escoria.toolkit.ForegroundApplication".equals(receiver)) {
                if ("system".equals(method)) return "escoria.toolkit.ForegroundApplication.Optional";
            }
            if ("MouseButtons".equals(receiver) || "escoria.toolkit.MouseButtons".equals(receiver)) {
                if ("system".equals(method)) return "escoria.toolkit.MouseButtons.Optional";
            }
            if ("AudioCapture".equals(receiver) || "escoria.toolkit.AudioCapture".equals(receiver)) {
                if ("openMicrophone".equals(method)) return "escoria.toolkit.AudioCapture";
            }
            if ("AudioPlayback".equals(receiver) || "escoria.toolkit.AudioPlayback".equals(receiver)) {
                if ("open".equals(method)) return "escoria.toolkit.AudioPlayback";
            }
            if ("NumericStatistics".equals(receiver) || "escoria.toolkit.NumericStatistics".equals(receiver)) {
                if ("summarize".equals(method)) return "escoria.toolkit.NumericStatistics.Summary";
            }
            if ("ComputationalStateStore.Metadata".equals(receiver)
                || "escoria.toolkit.ComputationalStateStore.Metadata".equals(receiver)) {
                if ("format".equals(method) || "vectors".equals(method)) {
                    return "escoria.toolkit.ComputationalStateStore.Metadata";
                }
            }

            String receiverType = inferExpressionType(receiver, scopeSource, visitedVars);
            if ("escoria.toolkit.DesktopForms.Builder".equals(receiverType)) {
                return switch (method) {
                    case "note", "component", "validate" -> "escoria.toolkit.DesktopForms.Builder";
                    case "text", "textArea", "secret" -> "escoria.toolkit.DesktopForms.TextField";
                    case "integer", "decimal" -> "escoria.toolkit.DesktopForms.NumberField";
                    case "optionalInteger", "optionalDecimal" -> "escoria.toolkit.DesktopForms.OptionalNumberField";
                    case "flag" -> "escoria.toolkit.DesktopForms.FlagField";
                    case "choice" -> "escoria.toolkit.DesktopForms.ChoiceField";
                    case "multiChoice" -> "escoria.toolkit.DesktopForms.MultiChoiceField";
                    case "path" -> "escoria.toolkit.DesktopForms.PathField";
                    case "optionalPath" -> "escoria.toolkit.DesktopForms.OptionalPathField";
                    case "custom" -> "escoria.toolkit.DesktopForms.CustomField";
                    case "build" -> args.isEmpty() ? "escoria.toolkit.DesktopForms.Form" : null;
                    case "prompt" -> countTopLevelArgs(args) <= 2
                        ? "escoria.toolkit.DesktopForms.OptionalValues"
                        : "java.util.Optional";
                    default -> null;
                };
            }
            if (receiverType != null && receiverType.startsWith("escoria.toolkit.DesktopForms.")
                && receiverType.endsWith("Field")) {
                return receiverType;
            }
            if ("orElseThrow".equals(method) || "orElse".equals(method) || "get".equals(method)) {
                if ("escoria.toolkit.DesktopForms.OptionalValues".equals(receiverType)) {
                    return "escoria.toolkit.DesktopForms.Values";
                }
                if (receiverType != null && receiverType.endsWith(".Optional")) {
                    return receiverType.substring(0, receiverType.length() - ".Optional".length());
                }
            }
            if (receiverType != null && args.isEmpty()) {
                for (TypeDTO type : knownTypes()) {
                    if (sameType(type.name(), receiverType) && type.fields() != null) {
                        for (FieldDTO field : type.fields()) {
                            if (field.name().equals(method) && field.type() != null) {
                                return field.type().name();
                            }
                        }
                    }
                }
            }
            return null;
        }

        if (expr.matches("[A-Za-z_][A-Za-z0-9_]*")) {
            return inferIdentifierType(expr, scopeSource, visitedVars);
        }
        return null;
    }

    private String inferIdentifierType(String identifier, String scopeSource, Set<String> visitedVars) {
        if ("input".equals(identifier)) {
            return getTypeText(inputType);
        }
        if (!visitedVars.add(identifier)) return null;

        // Check most recent `var <identifier> = <rhs>;`
        String varRegex = "\\bvar\\s+" + Pattern.quote(identifier) + "\\s*=\\s*";
        var varMatcher = Pattern.compile(varRegex).matcher(scopeSource);
        int lastEqEnd = -1;
        while (varMatcher.find()) {
            lastEqEnd = varMatcher.end();
        }
        if (lastEqEnd >= 0) {
            int stmtEnd = findStatementEnd(scopeSource, lastEqEnd);
            String rhs = scopeSource.substring(lastEqEnd, stmtEnd).strip();
            String inferred = inferExpressionType(rhs, scopeSource.substring(0, lastEqEnd), visitedVars);
            if (inferred != null) return inferred;
        }

        // Check most recent explicit `<Type> <identifier>` declaration
        var declMatcher = Pattern.compile(
            "(?<![\\w.$])([A-Za-z_][A-Za-z0-9_.]*)(?:\\s*<[^;{}]*>)?\\s+" + Pattern.quote(identifier) + "(?=\\s*[=;,):])"
        ).matcher(scopeSource);
        String declaredType = null;
        while (declMatcher.find()) {
            String candidate = declMatcher.group(1);
            if (!Set.of("return", "throw", "new", "else", "case", "var", "yield").contains(candidate)
                && !SourceVersion.isKeyword(candidate)) {
                declaredType = candidate;
            }
        }
        return declaredType == null ? null : qualifyToolkitIfSimple(declaredType);
    }

    private OperationDTO resolveRunOperation(String runExpr, String scopeSource, Set<String> visitedVars) {
        String expr = runExpr.strip();
        if (expr.matches("[A-Za-z_][A-Za-z0-9_]*") && visitedVars.add("run:" + expr)) {
            var varMatcher = Pattern.compile("\\bvar\\s+" + Pattern.quote(expr) + "\\s*=\\s*").matcher(scopeSource);
            int lastEqEnd = -1;
            while (varMatcher.find()) lastEqEnd = varMatcher.end();
            if (lastEqEnd >= 0) {
                int stmtEnd = findStatementEnd(scopeSource, lastEqEnd);
                expr = scopeSource.substring(lastEqEnd, stmtEnd).strip();
            }
        }
        if (!expr.endsWith(")")) return null;
        int openParen = findMatchingOpenParen(expr, expr.length() - 1);
        if (openParen < 0) return null;
        String head = expr.substring(0, openParen).strip();
        int dot = lastTopLevelDot(head);
        if (dot < 0) return null;
        if (!"core".equals(head.substring(0, dot).strip()) || !"run".equals(head.substring(dot + 1).strip())) {
            return null;
        }
        String args = expr.substring(openParen + 1, expr.length() - 1);
        String firstArg = firstTopLevelArg(args).strip();
        if (firstArg.endsWith(".class")) {
            String opClass = firstArg.substring(0, firstArg.length() - ".class".length()).strip();
            for (var op : operationPicker.getItems()) {
                if (sameType(op.className(), opClass)) return op;
            }
        } else if (firstArg.matches("[A-Za-z_][A-Za-z0-9_]*")) {
            for (String declaration : readLines(sharedOperations)) {
                var parts = declaration.strip().split("\\s+");
                if (parts.length == 2 && parts[1].equals(firstArg)) {
                    for (var op : operationPicker.getItems()) {
                        if (sameType(op.className(), parts[0])) return op;
                    }
                }
            }
        }
        return null;
    }

    private static int findStatementEnd(String text, int from) {
        int paren = 0;
        boolean inString = false;
        boolean inChar = false;
        for (int i = from; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '"' && !inChar && !isEscapedBackwards(text, i)) inString = !inString;
            else if (c == '\'' && !inString && !isEscapedBackwards(text, i)) inChar = !inChar;
            else if (inString || inChar) continue;
            else if (c == '(') paren++;
            else if (c == ')') paren = Math.max(0, paren - 1);
            else if (c == ';' && paren == 0) return i;
        }
        return text.length();
    }

    private static int lastTopLevelDot(String text) {
        int paren = 0;
        for (int i = text.length() - 1; i >= 0; i--) {
            char c = text.charAt(i);
            if (c == ')') paren++;
            else if (c == '(') paren--;
            else if (c == '.' && paren == 0) return i;
        }
        return -1;
    }

    private static String firstTopLevelArg(String args) {
        int paren = 0;
        boolean inString = false;
        boolean inChar = false;
        for (int i = 0; i < args.length(); i++) {
            char c = args.charAt(i);
            if (c == '"' && !inChar && !isEscapedBackwards(args, i)) inString = !inString;
            else if (c == '\'' && !inString && !isEscapedBackwards(args, i)) inChar = !inChar;
            else if (inString || inChar) continue;
            else if (c == '(') paren++;
            else if (c == ')') paren = Math.max(0, paren - 1);
            else if (c == ',' && paren == 0) return args.substring(0, i);
        }
        return args;
    }

    private static int countTopLevelArgs(String args) {
        if (args.isBlank()) return 0;
        int count = 1;
        int paren = 0;
        boolean inString = false;
        boolean inChar = false;
        for (int i = 0; i < args.length(); i++) {
            char c = args.charAt(i);
            if (c == '"' && !inChar && !isEscapedBackwards(args, i)) inString = !inString;
            else if (c == '\'' && !inString && !isEscapedBackwards(args, i)) inChar = !inChar;
            else if (inString || inChar) continue;
            else if (c == '(') paren++;
            else if (c == ')') paren = Math.max(0, paren - 1);
            else if (c == ',' && paren == 0) count++;
        }
        return count;
    }

    private static String qualifyToolkitIfSimple(String type) {
        if (type == null || type.isBlank()) return type;
        return switch (type) {
            case "RetainedInformation" -> "escoria.toolkit.RetainedInformation";
            case "ComputationalStateStore" -> "escoria.toolkit.ComputationalStateStore";
            case "ComputationalStateStore.Metadata" -> "escoria.toolkit.ComputationalStateStore.Metadata";
            case "ComputationalStateStore.Artifact" -> "escoria.toolkit.ComputationalStateStore.Artifact";
            case "DesktopForms.Builder" -> "escoria.toolkit.DesktopForms.Builder";
            case "DesktopForms.Values", "Values" -> "escoria.toolkit.DesktopForms.Values";
            case "DesktopForms.Form" -> "escoria.toolkit.DesktopForms.Form";
            case "DesktopForms.TextField" -> "escoria.toolkit.DesktopForms.TextField";
            case "DesktopForms.NumberField" -> "escoria.toolkit.DesktopForms.NumberField";
            case "DesktopForms.OptionalNumberField" -> "escoria.toolkit.DesktopForms.OptionalNumberField";
            case "DesktopForms.FlagField" -> "escoria.toolkit.DesktopForms.FlagField";
            case "DesktopForms.ChoiceField" -> "escoria.toolkit.DesktopForms.ChoiceField";
            case "DesktopForms.MultiChoiceField" -> "escoria.toolkit.DesktopForms.MultiChoiceField";
            case "DesktopForms.PathField" -> "escoria.toolkit.DesktopForms.PathField";
            case "DesktopForms.OptionalPathField" -> "escoria.toolkit.DesktopForms.OptionalPathField";
            case "DesktopForms.CustomField" -> "escoria.toolkit.DesktopForms.CustomField";
            case "DesktopSelection" -> "escoria.toolkit.DesktopSelection";
            case "DesktopApplications" -> "escoria.toolkit.DesktopApplications";
            case "DesktopApplications.Application" -> "escoria.toolkit.DesktopApplications.Application";
            case "DesktopApplications.Window" -> "escoria.toolkit.DesktopApplications.Window";
            case "DesktopApplications.Handoff" -> "escoria.toolkit.DesktopApplications.Handoff";
            case "ForegroundApplication" -> "escoria.toolkit.ForegroundApplication";
            case "MouseButtons" -> "escoria.toolkit.MouseButtons";
            case "AudioCapture" -> "escoria.toolkit.AudioCapture";
            case "AudioPlayback" -> "escoria.toolkit.AudioPlayback";
            case "AudioPlayback.Gain" -> "escoria.toolkit.AudioPlayback.Gain";
            case "DesktopText.Overlay" -> "escoria.toolkit.DesktopText.Overlay";
            case "DesktopText.Style" -> "escoria.toolkit.DesktopText.Style";
            case "DesktopAccess.Capture" -> "escoria.toolkit.DesktopAccess.Capture";
            case "NumericStatistics.Summary" -> "escoria.toolkit.NumericStatistics.Summary";
            default -> type;
        };
    }

    private List<TypeDTO> knownTypes() {
        var types = new LinkedHashMap<String, TypeDTO>();
        for (var operation : operationPicker.getItems()) {
            collectTypes(types, operation.inputType());
            collectTypes(types, operation.outputType());
        }
        return List.copyOf(types.values());
    }

    private static void collectTypes(Map<String, TypeDTO> types, TypeDTO type) {
        if (type == null || type.name() == null || types.containsKey(type.name())) return;
        types.put(type.name(), type);
        if (type.fields() != null) {
            for (var field : type.fields()) collectTypes(types, field.type());
        }
        collectTypes(types, type.elementType());
    }

    private static boolean sameType(String actual, String entered) {
        if (actual == null || entered == null) return false;
        String canonical = actual.replace('$', '.');
        String name = entered.strip().replace('$', '.');
        return canonical.equals(name) || ClassNames.display(canonical).equals(name)
            || canonical.endsWith("." + name);
    }

    private void addFields(List<RoutineCodeArea.Suggestion> result, String name) {
        for (TypeDTO type : knownTypes()) {
            if (sameType(type.name(), name) && type.fields() != null) {
                for (var field : type.fields()) {
                    result.add(new RoutineCodeArea.Suggestion(field.name() + "()", null));
                }
            }
        }
    }

    private void addNestedTypes(List<RoutineCodeArea.Suggestion> result, String receiver) {
        for (TypeDTO type : knownTypes()) {
            if (type.name() == null) continue;
            String display = ClassNames.display(type.name());
            int lastDot = display.lastIndexOf('.');
            if (lastDot > 0) {
                String parent = display.substring(0, lastDot);
                if (parent.equals(receiver) || parent.endsWith("." + receiver)) {
                    result.add(new RoutineCodeArea.Suggestion(display.substring(lastDot + 1), null));
                }
            }
        }
    }

    private void addEnumSuggestions(List<RoutineCodeArea.Suggestion> result, String receiver) {
        for (TypeDTO type : knownTypes()) {
            if (sameType(type.name(), receiver) && type.enumValues() != null) {
                for (String value : type.enumValues()) {
                    result.add(new RoutineCodeArea.Suggestion(value, null));
                }
            }
        }
    }

    private static void addTypeSuggestion(List<RoutineCodeArea.Suggestion> result, String name) {
        if (name == null) return;
        String canonical = stripWildcardBound(name.strip().replace('$', '.'));
        if (!canonical.contains(".") || canonical.contains("<") || canonical.endsWith("[]")) return;
        if (!isValidQualifiedIdentifier(canonical)) return;
        String display = ClassNames.display(canonical);
        result.add(new RoutineCodeArea.Suggestion(display, topLevelImportName(canonical)));
    }

    private void openDocumentation() {
        var selected = operationPicker.getValue();
        try {
            if (selected != null) {
                Documentation.open(selected.className());
            } else {
                Documentation.open();
            }
        } catch (IOException | UnsupportedOperationException failure) {
            diagnostics.setText("Could not open Javadoc: " + failure.getMessage());
            bottomTabs.getSelectionModel().select(diagnosticsTab);
        }
    }

    private List<String> readImports() {
        return readLines(imports);
    }

    private List<String> readLines(TextArea area) {
        var lines = new ArrayList<String>();
        for (String line : area.getText().lines().toList()) {
            String trimmed = line.strip();
            if (!trimmed.isEmpty()) lines.add(trimmed);
        }
        return lines;
    }

    private RoutineSource readForm() {
        var selected = family.getValue();
        return new RoutineSource(
            className.getText().strip(),
            title.getText().strip(),
            description.getText().strip(),
            selected == null ? null : selected.className(),
            getTypeText(inputType),
            getTypeText(outputType),
            resumable.isSelected(),
            readLines(imports),
            readLines(sharedOperations),
            body.getText()
        );
    }

    private void showSource(RoutineSource source) {
        setTextIfChanged(className, source.className());
        setTextIfChanged(title, source.title() == null ? "" : source.title());
        setTextIfChanged(description, source.description() == null ? "" : source.description());

        var selected = family.getItems().stream()
            .filter(item -> item.className().equals(source.family()))
            .findFirst()
            .orElse(null);

        if (!Objects.equals(family.getValue(), selected)) {
            family.setValue(selected);
        }
        setTypeTextIfChanged(inputType, selected == null ? source.inputType() : selected.inputType());
        setTypeTextIfChanged(outputType, selected == null ? source.outputType() : selected.outputType());
        if (resumable.isSelected() != source.resumable()) {
            resumable.setSelected(source.resumable());
        }
        setTextIfChanged(imports, source.imports() == null ? "" : String.join("\n", source.imports()));
        setTextIfChanged(sharedOperations, source.sharedOperations() == null ? "" : String.join("\n", source.sharedOperations()));
        String targetBody = source.body() == null ? "" : source.body();
        if (!body.getText().equals(targetBody)) {
            body.replaceText(targetBody);
        }
        updateContract();
        updateParameterHint();
    }

    private static void setTextIfChanged(javafx.scene.control.TextInputControl control, String text) {
        String target = text == null ? "" : text;
        if (!target.equals(control.getText())) {
            control.setText(target);
        }
    }

    private static void setTypeTextIfChanged(ComboBox<String> combo, String text) {
        String clean = text == null ? "" : text;
        if (!Objects.equals(combo.getValue(), clean)) {
            combo.setValue(clean);
        }
        if (!clean.equals(combo.getEditor().getText())) {
            combo.getEditor().setText(clean);
        }
    }

    public boolean mayClose(Runnable closeAfterResolution) {
        if (!isDirty()) return true;
        if (requestInFlight) {
            diagnostics.setText("Finish the current Routine request before closing.");
            return false;
        }
        beforeLeaving(closeAfterResolution);
        return false;
    }

    private void restoreSelection() {
        changingSelection = true;
        try {
            if (activeSource == null) {
                routines.getSelectionModel().clearSelection();
            } else {
                routines.getSelectionModel().select(activeSource);
            }
        } finally {
            changingSelection = false;
        }
    }

    private void presentSource(RoutineSource source) {
        activeSource = source;
        delete.setDisable(source == null);
        customClassName = source != null;
        restoreSelection();
        showSource(source == null ? EMPTY : source);
        baseline = readForm();
        updateDirty();
        diagnostics.clear();
    }

    private boolean isDirty() {
        return !readForm().equals(baseline);
    }

    private void updateDirty() {
        editState.setText(isDirty() ? "● Unsaved" : "");
    }

    private void beforeLeaving(Runnable proceed) {
        if (!isDirty()) {
            proceed.run();
            return;
        }
        var saveChoice = new ButtonType("Save");
        var discardChoice = new ButtonType("Discard");
        var cancelChoice = new ButtonType("Cancel", ButtonBar.ButtonData.CANCEL_CLOSE);
        var dialog = new Alert(Alert.AlertType.CONFIRMATION);
        if (getScene() != null && getScene().getWindow() != null) {
            dialog.initOwner(getScene().getWindow());
        }
        dialog.setTitle("Unsaved Routine changes");
        dialog.setHeaderText("This Routine has unsaved changes.");
        dialog.setContentText("Save the changes before leaving the editor?");
        dialog.getButtonTypes().setAll(saveChoice, discardChoice, cancelChoice);

        var decision = dialog.showAndWait().orElse(cancelChoice);
        if (decision == saveChoice) {
            save(proceed);
        } else if (decision == discardChoice) {
            proceed.run();
        }
    }

    private void refresh() {
        beforeLeaving(() -> request(client -> new LoadedData(
            client.getFamilies(),
            client.getOperations(),
            client.getRoutines()
        ), data -> {
            loaded = true;
            String selectedName = activeSource == null ? null : activeSource.className();
            changingSelection = true;
            try {
                family.getItems().setAll(data.families());
                operationPicker.getItems().setAll(data.operations());
                populateTypeChoices();
                updateContract();
                allRoutines.clear();
                allRoutines.addAll(data.routines());
                routines.getSelectionModel().clearSelection();
                routineItems.setAll(data.routines());
            } finally {
                changingSelection = false;
            }
            RoutineSource selected = data.routines().stream()
                .filter(item -> item.className().equals(selectedName))
                .findFirst()
                .orElse(null);
            presentSource(selected);
        }));
    }

    private void save() {
        save(null);
    }

    private void save(Runnable afterSave) {
        var source = readForm();
        if (source.className().isBlank()) {
            diagnostics.setText("Cannot save: enter a Title first.");
            bottomTabs.getSelectionModel().select(diagnosticsTab);
            title.requestFocus();
            return;
        }
        request(client -> {
            client.saveRoutine(source);
            return source;
        }, saved -> {
            showSaved(saved);
            diagnostics.setText("Saved.");
            if (afterSave != null) afterSave.run();
        });
    }

    private void compile() {
        var source = readForm();
        String validation = headerValidationError();
        if (!validation.isEmpty()) {
            diagnostics.setText("Cannot compile: " + validation);
            bottomTabs.getSelectionModel().select(diagnosticsTab);
            if (source.className().isBlank()) title.requestFocus();
            else if (source.inputType().isBlank()) inputType.requestFocus();
            else if (source.outputType().isBlank()) outputType.requestFocus();
            return;
        }

        request(client -> client.compileRoutine(source), result -> {
            showSaved(source);
            String messages = String.join("\n\n", result.diagnostics());
            String status = result.successful()
                ? "Compiled! Restart Core to run this Routine in Playground."
                : "Compilation failed (draft saved).";
            var matcher = Pattern.compile("(?m)^Body line (\\d+), column (\\d+):").matcher(messages);
            boolean hasBodyLine = matcher.find();
            String summary = !result.successful() ? friendlyCompilerSummary(messages) : "";
            String note = !result.successful() && !messages.isEmpty() && !hasBodyLine && summary.isEmpty()
                ? "\n\nCheck the Title/Class name, Input/Output types, and Imports (under Advanced) for the issue shown below."
                : "";
            diagnostics.setText(status + summary + note + (messages.isEmpty() ? "" : "\n\n--- Compiler output ---\n" + messages));
            bottomTabs.getSelectionModel().select(diagnosticsTab);
            if (!result.successful() && hasBodyLine) {
                int line = Integer.parseInt(matcher.group(1));
                int column = Integer.parseInt(matcher.group(2));
                int offset = 0;
                String[] lines = body.getText().split("\\n", -1);
                for (int i = 0; i < Math.min(line - 1, lines.length); i++) {
                    offset += lines[i].length() + 1;
                }
                if (line > 0 && line <= lines.length) {
                    body.moveTo(Math.min(offset + Math.max(0, column - 1), offset + lines[line - 1].length()));
                    body.requestFollowCaret();
                    body.requestFocus();
                }
            }
        });
    }

    private void deleteRoutine() {
        var source = activeSource;
        if (source == null || requestInFlight) return;

        String name = source.title().isBlank() ? source.className() : source.title();
        var deleteChoice = new ButtonType("Delete");
        var dialog = new Alert(Alert.AlertType.CONFIRMATION);
        if (getScene() != null && getScene().getWindow() != null) {
            dialog.initOwner(getScene().getWindow());
        }
        dialog.setTitle("Delete Routine");
        dialog.setHeaderText("Delete " + name + "?");
        String changes = isDirty() ? " Unsaved changes to this Routine will also be lost." : "";
        dialog.setContentText(
            "The saved source and compiled files will be removed." + changes
                + "\n\nRun history will remain. A loaded copy can still run until Core restarts. "
                + "After restart, Routines that call it may fail."
        );
        dialog.getButtonTypes().setAll(deleteChoice, ButtonType.CANCEL);
        if (dialog.showAndWait().orElse(ButtonType.CANCEL) != deleteChoice) return;

        request(client -> {
            client.deleteRoutine(source.className());
            return source.className();
        }, deletedName -> {
            changingSelection = true;
            try {
                allRoutines.removeIf(item -> item.className().equals(deletedName));
                routineItems.setAll(allRoutines);
            } finally {
                changingSelection = false;
            }
            presentSource(null);
            diagnostics.setText("Deleted " + name + ". Restart Core if it is still listed in Playground.");
            bottomTabs.getSelectionModel().select(diagnosticsTab);
        });
    }

    private void showSaved(RoutineSource source) {
        changingSelection = true;
        try {
            allRoutines.removeIf(item -> item.className().equals(source.className()));
            allRoutines.add(source);
            allRoutines.sort(Comparator.comparing(RoutineSource::className));
            routines.getSelectionModel().clearSelection();
            routineItems.setAll(allRoutines);
        } finally {
            changingSelection = false;
        }
        presentSource(source);
    }

    static String friendlyCompilerSummary(String messages) {
        if (messages == null || messages.isBlank()) return "";
        var hints = new ArrayList<String>();
        if (messages.contains("cannot find symbol")) {
            hints.add("• A name wasn't recognized — check spelling, or add the missing import under Advanced.");
        }
        if (messages.contains("incompatible types")) {
            hints.add("• A value has the wrong type — check the Operation's expected input or this Routine's return type.");
        }
        if (messages.contains("missing return statement")) {
            hints.add("• Add a `return <value>;` statement at the end of your instructions.");
        }
        if (messages.contains("is already defined")) {
            hints.add("• A variable with that name already exists — rename one of them.");
        }
        if (messages.contains("';' expected")) {
            hints.add("• A statement is missing a semicolon (`;`) at the end.");
        }
        if (hints.isEmpty()) return "";
        return "\n\nQuick hint:\n" + String.join("\n", hints);
    }

    private <T> void request(CoreRequest.Request<T> action, Consumer<T> onSuccess) {
        var task = CoreRequest.create(action);
        requestInFlight = true;
        setDisable(true);
        task.setOnSucceeded(event -> {
            requestInFlight = false;
            setDisable(false);
            onSuccess.accept(task.getValue());
        });
        task.setOnFailed(event -> {
            requestInFlight = false;
            setDisable(false);
            diagnostics.setText("Request failed: " + task.getException().getMessage());
            bottomTabs.getSelectionModel().select(diagnosticsTab);
        });
        var thread = new Thread(task, "Routine editor request");
        thread.setDaemon(true);
        thread.start();
    }

    // --- Package-private testability seams ---

    void populateForTest(
        List<FamilyDTO> families,
        List<OperationDTO> operations,
        List<RoutineSource> routinesList
    ) {
        loaded = true;
        changingSelection = true;
        try {
            family.getItems().setAll(families == null ? List.of() : families);
            operationPicker.getItems().setAll(operations == null ? List.of() : operations);
            populateTypeChoices();
            allRoutines.clear();
            if (routinesList != null) {
                allRoutines.addAll(routinesList);
            }
            routines.getSelectionModel().clearSelection();
            routineItems.setAll(allRoutines);
        } finally {
            changingSelection = false;
        }
        presentSource(null);
    }

    List<RoutineCodeArea.Suggestion> suggestionsForTest() {
        return editorSuggestions();
    }

    List<ToolkitEntry> toolkitEntriesForTest() {
        return List.copyOf(TOOLKIT_ENTRIES);
    }

    void insertToolkitSnippetForTest(String classNameOrDisplay) {
        ToolkitEntry match = TOOLKIT_ENTRIES.stream()
            .filter(entry -> entry.className().equals(classNameOrDisplay)
                || entry.displayName().equals(classNameOrDisplay))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Unknown toolkit entry: " + classNameOrDisplay));
        insertToolkitEntry(match);
    }

    void showSavedForTest(RoutineSource source) {
        showSaved(source);
    }

    RoutineCodeArea bodyArea() {
        return body;
    }

    String importsText() {
        return imports.getText();
    }

    TabPane bottomTabs() {
        return bottomTabs;
    }

    TextField classNameField() {
        return className;
    }

    TextField titleField() {
        return title;
    }

    ComboBox<String> inputTypeCombo() {
        return inputType;
    }

    ComboBox<String> outputTypeCombo() {
        return outputType;
    }

    ComboBox<OperationDTO> operationPicker() {
        return operationPicker;
    }

    TextArea sharedOperationsArea() {
        return sharedOperations;
    }

    TextArea diagnosticsArea() {
        return diagnostics;
    }

    TextArea contractArea() {
        return contract;
    }

    CheckBox resumableCheckBox() {
        return resumable;
    }
}
