package escoria.dashboard;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.geometry.Bounds;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.stage.Popup;
import org.fxmisc.richtext.CodeArea;
import org.fxmisc.richtext.LineNumberFactory;
import org.fxmisc.richtext.model.StyleSpansBuilder;

/** Java body editor; compilation and type checking remain in the Core. */
final class RoutineCodeArea extends CodeArea {
    record Suggestion(String text, String importName) {
        @Override public String toString() { return text; }
    }
    record TitleEntry(String title, String displayClass, String importName) {
        @Override public String toString() { return title + "  →  " + displayClass; }
    }
    static final KeyCombination DEFAULT_TITLE_SHORTCUT =
        new KeyCodeCombination(KeyCode.INSERT, KeyCombination.CONTROL_DOWN);
    static final KeyCombination DEFAULT_SUGGESTIONS_SHORTCUT =
        new KeyCodeCombination(KeyCode.SPACE, KeyCombination.CONTROL_DOWN);
    private record Problem(int start, int end, String message) {}
    private static final Pattern TOKENS = Pattern.compile(
        "(?<COMMENT>//[^\\n]*|/\\*[\\s\\S]*?(?:\\*/|$))|" +
        "(?<STRING>\"\"\"[\\s\\S]*?(?:\"\"\"|$)|\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*')|" +
        "(?<KEYWORD>\\b(?:abstract|assert|boolean|break|byte|case|catch|char|class|const|continue|default|do|double|else|enum|extends|final|finally|float|for|if|implements|import|instanceof|int|interface|long|native|new|package|private|protected|public|record|return|sealed|short|static|strictfp|super|switch|synchronized|this|throw|throws|transient|try|var|void|volatile|while|yield|true|false|null)\\b)");
    private static final ScheduledExecutorService LINT = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "Routine syntax check"); t.setDaemon(true); return t;
    });
    private final Supplier<List<Suggestion>> suggestions;
    private final Supplier<List<TitleEntry>> titleEntries;
    private final Consumer<String> addImport;
    private final Label lintStatus;
    private final BooleanSupplier resumable;
    private volatile KeyCombination titleShortcut;
    private volatile KeyCombination suggestionsShortcut = DEFAULT_SUGGESTIONS_SHORTCUT;
    private Runnable caretHintUpdater = () -> {};
    private Runnable onSave = () -> {};
    private Supplier<String> headerValidation = () -> "";
    private Supplier<java.util.Set<String>> knownClassNames = java.util.Set::of;
    private final Popup popup = new Popup();
    private final ListView<Suggestion> choices = new ListView<>();
    private final Popup titlePopup = new Popup();
    private final ListView<TitleEntry> titleChoices = new ListView<>();
    private boolean applyingTitle;
    private int titleReplaceStart = -1;
    private ScheduledFuture<?> pending;
    private long revision;
    private List<Problem> problems = List.of();

    RoutineCodeArea(Supplier<List<Suggestion>> suggestions, Consumer<String> addImport, Label lintStatus, BooleanSupplier resumable) {
        this(suggestions, List::of, addImport, lintStatus, resumable, DEFAULT_TITLE_SHORTCUT);
    }

    RoutineCodeArea(
        Supplier<List<Suggestion>> suggestions,
        Supplier<List<TitleEntry>> titleEntries,
        Consumer<String> addImport,
        Label lintStatus,
        BooleanSupplier resumable,
        KeyCombination titleShortcut
    ) {
        this.suggestions = suggestions;
        this.titleEntries = titleEntries;
        this.addImport = addImport;
        this.lintStatus = lintStatus;
        this.resumable = resumable;
        this.titleShortcut = titleShortcut == null ? DEFAULT_TITLE_SHORTCUT : titleShortcut;
        setParagraphGraphicFactory(LineNumberFactory.get(this));
        getStylesheets().add(RoutineCodeArea.class.getResource("routine-editor.css").toExternalForm());
        getStyleClass().add("routine-code-area");
        choices.setPrefSize(440, 210);
        choices.getStyleClass().add("routine-popup-list");
        popup.getContent().add(choices);
        popup.setAutoHide(true);
        choices.setOnMouseClicked(e -> { if (e.getClickCount() == 2) acceptSuggestion(); });
        choices.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ENTER || e.getCode() == KeyCode.TAB) { acceptSuggestion(); e.consume(); }
            else if (e.getCode() == KeyCode.ESCAPE) { popup.hide(); requestFocus(); e.consume(); }
        });
        titleChoices.setPrefSize(460, 210);
        titleChoices.getStyleClass().add("routine-popup-list");
        titlePopup.getContent().add(titleChoices);
        titlePopup.setAutoHide(true);
        titleChoices.setOnMouseClicked(e -> { if (e.getClickCount() == 2) acceptTitleChoice(); });
        titleChoices.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ENTER || e.getCode() == KeyCode.TAB) { acceptTitleChoice(); e.consume(); }
            else if (e.getCode() == KeyCode.ESCAPE) { titlePopup.hide(); requestFocus(); e.consume(); }
        });
        addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (popup.isShowing()) {
                if (e.getCode() == KeyCode.DOWN) {
                    int next = Math.min(choices.getItems().size() - 1,
                        choices.getSelectionModel().getSelectedIndex() + 1);
                    choices.getSelectionModel().select(next);
                    choices.scrollTo(next);
                    e.consume();
                    return;
                } else if (e.getCode() == KeyCode.UP) {
                    int prev = Math.max(0, choices.getSelectionModel().getSelectedIndex() - 1);
                    choices.getSelectionModel().select(prev);
                    choices.scrollTo(prev);
                    e.consume();
                    return;
                } else if (e.getCode() == KeyCode.ENTER || e.getCode() == KeyCode.TAB) {
                    acceptSuggestion();
                    e.consume();
                    return;
                } else if (e.getCode() == KeyCode.ESCAPE) {
                    popup.hide();
                    e.consume();
                    return;
                }
            }
            if (titlePopup.isShowing()) {
                if (e.getCode() == KeyCode.DOWN) {
                    int next = Math.min(titleChoices.getItems().size() - 1,
                        titleChoices.getSelectionModel().getSelectedIndex() + 1);
                    titleChoices.getSelectionModel().select(next);
                    titleChoices.scrollTo(next);
                    e.consume();
                    return;
                } else if (e.getCode() == KeyCode.UP) {
                    int prev = Math.max(0, titleChoices.getSelectionModel().getSelectedIndex() - 1);
                    titleChoices.getSelectionModel().select(prev);
                    titleChoices.scrollTo(prev);
                    e.consume();
                    return;
                } else if (e.getCode() == KeyCode.ENTER || e.getCode() == KeyCode.TAB) {
                    acceptTitleChoice();
                    e.consume();
                    return;
                } else if (e.getCode() == KeyCode.ESCAPE) {
                    titlePopup.hide();
                    e.consume();
                    return;
                }
            }
            if (this.titleShortcut.match(e)) {
                showTitleSuggestions(true);
                e.consume();
            } else if (this.suggestionsShortcut.match(e)) {
                titlePopup.hide();
                showSuggestions();
                e.consume();
            } else if (e.isControlDown() && e.getCode() == KeyCode.S) {
                onSave.run();
                e.consume();
            } else if (e.getCode() == KeyCode.TAB && !e.isControlDown() && !e.isAltDown() && !e.isShiftDown() && !popup.isShowing()) {
                replaceSelection("    ");
                e.consume();
            } else if (e.getCode() == KeyCode.ENTER && !e.isControlDown() && !e.isAltDown()) {
                int caret = getCaretPosition();
                String before = getText().substring(0, caret);
                String line = before.substring(before.lastIndexOf('\n') + 1);
                String indent = line.replaceFirst("^(\\s*).*", "$1");
                if (line.stripTrailing().endsWith("{")) indent += "    ";
                replaceSelection("\n" + indent);
                e.consume();
            }
        });
        textProperty().addListener((o, a, b) -> {
            if (!applyingTitle) {
                if (popup.isShowing()) showSuggestions();
                updateTitleSuggestions(false);
            }
            scheduleLint(b);
        });
        caretPositionProperty().addListener((o, a, b) -> {
            applyStyles();
            caretHintUpdater.run();
        });
        scheduleLint("");
    }

    void setShortcuts(KeyCombination titleShortcut, KeyCombination suggestionsShortcut) {
        this.titleShortcut = titleShortcut == null ? DEFAULT_TITLE_SHORTCUT : titleShortcut;
        this.suggestionsShortcut = suggestionsShortcut == null ? DEFAULT_SUGGESTIONS_SHORTCUT : suggestionsShortcut;
    }

    void setCaretHintUpdater(Runnable caretHintUpdater) {
        this.caretHintUpdater = caretHintUpdater == null ? () -> {} : caretHintUpdater;
    }

    void setOnSave(Runnable onSave) {
        this.onSave = onSave == null ? () -> {} : onSave;
    }

    void setHeaderValidation(Supplier<String> headerValidation) {
        this.headerValidation = headerValidation == null ? () -> "" : headerValidation;
    }

    void setKnownClassNames(Supplier<java.util.Set<String>> knownClassNames) {
        this.knownClassNames = knownClassNames == null ? java.util.Set::of : knownClassNames;
    }

    void recheck() { scheduleLint(getText()); }

    private void scheduleLint(String text) {
        long current = ++revision;
        boolean checkCheckpoints = resumable.getAsBoolean();
        if (pending != null) pending.cancel(false);
        problems = List.of();
        applyStyles();
        lintStatus.setText("Checking syntax…");
        pending = LINT.schedule(() -> {
            try {
                var parser = new JavaParser(new ParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_25));
                var result = parser.parseBlock("{" + text + "}");
                List<Problem> found = new ArrayList<>();
                for (var problem : result.getProblems()) {
                    var rangeOpt = problem.getLocation().flatMap(range -> range.getBegin().getRange());
                    int rawStart = rangeOpt.map(range -> offset(text, range.begin.line, range.begin.column)).orElse(0);
                    int start = Math.max(0, Math.min(rawStart, Math.max(0, text.length() - 1)));
                    int rawEnd = rangeOpt.map(range -> offset(text, range.end.line, range.end.column) + 1).orElse(start + 1);
                    int end = Math.min(text.length(), Math.max(start + 1, rawEnd));
                    found.add(new Problem(start, end, problem.getMessage()));
                }
                if (checkCheckpoints) result.getResult().ifPresent(block -> {
                    for (var call : block.findAll(com.github.javaparser.ast.expr.MethodCallExpr.class)) {
                        if (!call.getNameAsString().equals("checkpoint") || call.getScope().isPresent()) continue;
                        var statement = call.getParentNode().orElse(null);
                        if (!(statement instanceof com.github.javaparser.ast.stmt.ExpressionStmt) ||
                            statement.getParentNode().orElse(null) != block) {
                            var rangeOpt = call.getRange();
                            int rawStart = rangeOpt.map(range -> offset(text, range.begin.line, range.begin.column)).orElse(0);
                            int start = Math.max(0, Math.min(rawStart, Math.max(0, text.length() - 1)));
                            int rawEnd = rangeOpt.map(range -> offset(text, range.end.line, range.end.column) + 1).orElse(start + 1);
                            int end = Math.min(text.length(), Math.max(start + 1, rawEnd));
                            found.add(new Problem(start, end, "checkpoint must be a top-level body statement"));
                        }
                    }
                });
                var classes = knownClassNames.get();
                if (!classes.isEmpty()) {
                    var runCall = Pattern.compile("\\bcore\\s*\\.\\s*run\\s*\\(\\s*([A-Za-z_][A-Za-z0-9_.]*)\\s*(?=[,)])").matcher(text);
                    while (runCall.find()) {
                        String arg = runCall.group(1);
                        if (!arg.endsWith(".class") && classes.contains(arg)) {
                            found.add(new Problem(runCall.start(1), runCall.end(1),
                                "core.run expects " + arg + ".class (or an instance), not the bare class name"));
                        }
                    }
                }
                String headerIssue = headerValidation.get();
                Platform.runLater(() -> {
                    if (revision != current) return;
                    problems = List.copyOf(found);
                    if (!found.isEmpty()) {
                        lintStatus.setText(friendlyMessage(found.getFirst().message()));
                        setStatusStyle("routine-status-error");
                    } else if (headerIssue != null && !headerIssue.isBlank()) {
                        lintStatus.setText("Fill in: " + headerIssue);
                        setStatusStyle("routine-status-warn");
                    } else {
                        lintStatus.setText("Ready");
                        setStatusStyle("routine-status-ok");
                    }
                    applyStyles();
                    caretHintUpdater.run();
                });
            } catch (Throwable failure) {
                Platform.runLater(() -> {
                    if (revision != current) return;
                    problems = List.of();
                    lintStatus.setText("Syntax check failed: " + failure.getMessage());
                    applyStyles();
                });
            }
        }, 300, TimeUnit.MILLISECONDS);
    }
    private void setStatusStyle(String styleClass) {
        lintStatus.getStyleClass().removeAll("routine-status-ok", "routine-status-warn", "routine-status-error");
        lintStatus.getStyleClass().add(styleClass);
    }

    static String friendlyMessage(String raw) {
        if (raw == null || raw.isBlank()) return "Syntax error.";
        String cleaned = raw.replaceFirst("^Parse error\\.\\s*", "");
        int expectedIdx = cleaned.indexOf(", expected one of");
        if (expectedIdx > 0) {
            String foundPart = cleaned.substring(0, expectedIdx).trim();
            return foundPart + " — expected an expression, type, or valid statement.";
        }
        if (cleaned.contains("Encountered \"<EOF>\"")) {
            return "Unexpected end of body — check for missing '}' or ';'.";
        }
        return cleaned.length() > 160 ? cleaned.substring(0, 157) + "..." : cleaned;
    }

    private static int offset(String text, int line, int column) {
        int pos = 0;
        for (int i = 1; i < line && pos < text.length(); i++) {
            int next = text.indexOf('\n', pos);
            if (next < 0) return text.length();
            pos = next + 1;
        }
        return pos + Math.max(0, column - (line == 1 ? 2 : 1));
    }
    private void applyStyles() {
        String text = getText();
        if (text.isEmpty()) return;
        var styles = new ArrayList<java.util.Set<String>>(text.length());
        for (int i = 0; i < text.length(); i++) styles.add(new java.util.HashSet<>());
        var matcher = TOKENS.matcher(text);
        while (matcher.find()) {
            String style = matcher.group("COMMENT") != null ? "comment" : matcher.group("STRING") != null ? "string" : "keyword";
            for (int i = matcher.start(); i < matcher.end(); i++) styles.get(i).add(style);
        }
        for (Problem p : problems) for (int i = p.start(); i < p.end() && i < text.length(); i++) styles.get(i).add("syntax-error");
        int caret = getCaretPosition();
        int index = caret > 0 && "()[]{}".indexOf(text.charAt(caret - 1)) >= 0 ? caret - 1 : caret;
        if (index < text.length() && "()[]{}".indexOf(text.charAt(index)) >= 0) {
            int match = matchingBracket(text, index, styles);
            if (match >= 0) { styles.get(index).add("matching-bracket"); styles.get(match).add("matching-bracket"); }
        }
        var spans = new StyleSpansBuilder<Collection<String>>();
        int runStart = 0;
        for (int i = 1; i < styles.size(); i++) {
            if (!styles.get(i).equals(styles.get(runStart))) {
                spans.add(styles.get(runStart), i - runStart);
                runStart = i;
            }
        }
        spans.add(styles.get(runStart), styles.size() - runStart);
        setStyleSpans(0, spans.create());
    }
    private static int matchingBracket(String text, int index, List<java.util.Set<String>> styles) {
        if (styles.get(index).contains("comment") || styles.get(index).contains("string")) return -1;
        String opens = "([{", closes = ")]}";
        char c = text.charAt(index);
        int type = opens.indexOf(c), direction = 1;
        if (type < 0) { type = closes.indexOf(c); direction = -1; }
        if (type < 0) return -1;
        int depth = 0;
        for (int i = index; i >= 0 && i < text.length(); i += direction) {
            if (styles.get(i).contains("comment") || styles.get(i).contains("string")) continue;
            char ch = text.charAt(i);
            if (ch == c) depth++;
            else if (ch == (direction == 1 ? closes.charAt(type) : opens.charAt(type)) && --depth == 0) return i;
        }
        return -1;
    }
    private int prefixStart() {
        String text = getText(); int pos = getCaretPosition();
        while (pos > 0 && Character.isJavaIdentifierPart(text.charAt(pos - 1))) pos--;
        return pos;
    }
    private void showSuggestions() {
        int start = prefixStart();
        String prefix = getText().substring(start, getCaretPosition());
        var items = suggestions.get().stream()
            .filter(s -> prefix.isEmpty() || s.text().toLowerCase(java.util.Locale.ROOT).contains(prefix.toLowerCase(java.util.Locale.ROOT)))
            .distinct()
            .sorted(java.util.Comparator
                .comparing((Suggestion s) -> !s.text().regionMatches(true, 0, prefix, 0, prefix.length()))
                .thenComparing(Suggestion::text, String.CASE_INSENSITIVE_ORDER))
            .toList();
        if (items.isEmpty()) { popup.hide(); return; }
        choices.setItems(FXCollections.observableArrayList(items));
        choices.getSelectionModel().selectFirst();
        Bounds bounds = getCaretBounds().orElse(null);
        if (bounds == null || getScene() == null) return;
        popup.show(getScene().getWindow(), bounds.getMinX(), bounds.getMaxY());
    }
    private void acceptSuggestion() {
        var selected = choices.getSelectionModel().getSelectedItem();
        if (selected == null) return;
        replaceText(prefixStart(), getCaretPosition(), selected.text());
        if (selected.importName() != null) addImport.accept(selected.importName());
        popup.hide(); requestFocus();
    }

    private int atTitleStart(String text, int caret) {
        int lineStart = text.lastIndexOf('\n', Math.max(0, caret - 1)) + 1;
        for (int i = caret - 1; i >= lineStart; i--) {
            char ch = text.charAt(i);
            if (ch == '@') {
                var styles = getStyleAtPosition(i);
                if (styles.contains("comment") || styles.contains("string")) return -1;
                return i;
            }
            if (ch == ';' || ch == '{' || ch == '}' || ch == '(' || ch == ')') return -1;
        }
        return -1;
    }

    private void showTitleSuggestions(boolean force) {
        popup.hide();
        updateTitleSuggestions(force);
    }

    private void updateTitleSuggestions(boolean force) {
        String text = getText();
        int caret = getCaretPosition();
        int atStart = atTitleStart(text, caret);
        if (atStart < 0 && !force) {
            titlePopup.hide();
            return;
        }
        String query = atStart >= 0 ? text.substring(atStart + 1, caret) : "";
        String lower = query.toLowerCase(java.util.Locale.ROOT);
        var all = titleEntries.get();
        var matches = all.stream()
            .filter(entry -> lower.isEmpty() || entry.title().toLowerCase(java.util.Locale.ROOT).contains(lower))
            .sorted(java.util.Comparator
                .comparing((TitleEntry e) -> !e.title().toLowerCase(java.util.Locale.ROOT).startsWith(lower))
                .thenComparing(TitleEntry::title, String.CASE_INSENSITIVE_ORDER))
            .toList();

        if (!query.isEmpty()) {
            var exact = matches.stream()
                .filter(entry -> entry.title().equalsIgnoreCase(query))
                .toList();
            if (exact.size() == 1) {
                var match = exact.getFirst();
                int replaceStart = atStart;
                int replaceEnd = caret;
                String expected = text;
                Platform.runLater(() -> {
                    if (applyingTitle || !getText().equals(expected)) return;
                    if (replaceStart < 0 || replaceEnd > getLength()) return;
                    replaceWithTitle(replaceStart, replaceEnd, match);
                });
                return;
            }
        }

        if (matches.isEmpty()) {
            titlePopup.hide();
            return;
        }
        titleReplaceStart = atStart >= 0 ? atStart : caret;
        titleChoices.setItems(FXCollections.observableArrayList(matches));
        titleChoices.getSelectionModel().selectFirst();
        Bounds bounds = getCaretBounds().orElse(null);
        if (bounds == null || getScene() == null) return;
        titlePopup.show(getScene().getWindow(), bounds.getMinX(), bounds.getMaxY());
    }

    private void acceptTitleChoice() {
        var selected = titleChoices.getSelectionModel().getSelectedItem();
        if (selected == null) return;
        int caret = getCaretPosition();
        int start = titleReplaceStart >= 0 && titleReplaceStart <= caret ? titleReplaceStart : caret;
        replaceWithTitle(start, caret, selected);
    }

    private void replaceWithTitle(int start, int end, TitleEntry entry) {
        String text = getText();
        String before = text.substring(0, Math.max(0, Math.min(start, text.length())));
        boolean insideCoreRun = Pattern.compile("(?s).*\\bcore\\s*\\.\\s*run\\s*\\(\\s*$").matcher(before).matches();
        String insertion = insideCoreRun && !entry.displayClass().endsWith(".class")
            ? entry.displayClass() + ".class"
            : entry.displayClass();
        applyingTitle = true;
        try {
            replaceText(start, end, insertion);
            if (entry.importName() != null) addImport.accept(entry.importName());
        } finally {
            applyingTitle = false;
        }
        titleReplaceStart = -1;
        titlePopup.hide();
        requestFocus();
    }
}
