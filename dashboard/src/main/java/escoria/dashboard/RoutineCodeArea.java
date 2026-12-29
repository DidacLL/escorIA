package escoria.dashboard;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.expr.FieldAccessExpr;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.ast.expr.NameExpr;
import com.github.javaparser.ast.stmt.ExpressionStmt;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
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
import org.fxmisc.richtext.event.MouseOverTextEvent;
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
    private static final int STYLE_COMMENT = 1 << 0;
    private static final int STYLE_STRING = 1 << 1;
    private static final int STYLE_ANNOTATION = 1 << 2;
    private static final int STYLE_NUMBER = 1 << 3;
    private static final int STYLE_KEYWORD = 1 << 4;
    private static final int STYLE_SYNTAX_ERROR = 1 << 5;
    private static final int STYLE_MATCHING_BRACKET = 1 << 6;
    private static final int STYLE_UNMATCHED_BRACKET = 1 << 7;
    private static final String[] STYLE_NAMES = {
        "comment", "string", "annotation", "number",
        "keyword", "syntax-error", "matching-bracket", "unmatched-bracket"
    };
    @SuppressWarnings("unchecked")
    private static final List<String>[] STYLE_CACHE = new List[1 << STYLE_NAMES.length];
    private static final Pattern TOKENS = Pattern.compile(
        "(?<COMMENT>//[^\\n]*|/\\*[\\s\\S]*?(?:\\*/|$))|" +
        "(?<STRING>\"\"\"[\\s\\S]*?(?:\"\"\"|$)|\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*')|" +
        "(?<ANNOTATION>@[A-Za-z_][A-Za-z0-9_.]*)|" +
        "(?<![A-Za-z0-9_$])(?<NUMBER>0[xX][0-9a-fA-F][0-9a-fA-F_]*(?:\\.[0-9a-fA-F_]*)?(?:[pP][+-]?[0-9][0-9_]*)?[fFdDlL]?|0[bB][01][01_]*[lL]?|(?:[0-9][0-9_]*(?:\\.[0-9_]*)?|\\.[0-9][0-9_]*)(?:[eE][+-]?[0-9][0-9_]*)?[fFdDlL]?)(?![A-Za-z0-9_$])|" +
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
    private Supplier<Set<String>> knownClassNames = Set::of;
    private final Popup popup = new Popup();
    private final ListView<Suggestion> choices = new ListView<>();
    private final Popup titlePopup = new Popup();
    private final ListView<TitleEntry> titleChoices = new ListView<>();
    private final Popup diagnosticPopup = new Popup();
    private final Label diagnosticLabel = new Label();
    private boolean applyingTitle;
    private boolean acceptingSuggestion;
    private boolean lintPending;
    private String lastHeaderIssue = "";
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
        setMouseOverTextDelay(Duration.ofMillis(250));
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
        diagnosticLabel.getStyleClass().add("routine-diagnostic-tooltip");
        diagnosticLabel.setWrapText(true);
        diagnosticLabel.setMaxWidth(420);
        diagnosticPopup.getContent().add(diagnosticLabel);
        diagnosticPopup.setAutoHide(false);
        addEventHandler(MouseOverTextEvent.MOUSE_OVER_TEXT_BEGIN, e -> {
            Problem hovered = problemAt(e.getCharacterIndex(), false);
            if (hovered == null || getScene() == null || getScene().getWindow() == null) {
                diagnosticPopup.hide();
                return;
            }
            diagnosticLabel.setText(friendlyMessage(hovered.message()));
            var pos = e.getScreenPosition();
            diagnosticPopup.show(getScene().getWindow(), pos.getX() + 12, pos.getY() + 16);
        });
        addEventHandler(MouseOverTextEvent.MOUSE_OVER_TEXT_END, e -> diagnosticPopup.hide());
        focusedProperty().addListener((o, wasFocused, isFocused) -> {
            if (!isFocused) diagnosticPopup.hide();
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
            } else if (e.isControlDown() && !e.isAltDown() && e.getCode() == KeyCode.S) {
                onSave.run();
                e.consume();
            } else if (e.getCode() == KeyCode.TAB && !e.isControlDown() && !e.isAltDown() && e.isShiftDown()) {
                unindentSelection();
                e.consume();
            } else if (e.getCode() == KeyCode.TAB && !e.isControlDown() && !e.isAltDown() && !e.isShiftDown()) {
                indentSelectionOrInsertSpaces();
                e.consume();
            } else if (e.getCode() == KeyCode.ENTER && !e.isControlDown() && !e.isAltDown()) {
                handleEnter();
                e.consume();
            }
        });
        addEventFilter(KeyEvent.KEY_TYPED, e -> {
            if ("}".equals(e.getCharacter()) && dedentClosingBrace()) {
                e.consume();
            }
        });
        textProperty().addListener((o, a, b) -> {
            diagnosticPopup.hide();
            if (!applyingTitle && !acceptingSuggestion) {
                if (popup.isShowing()) {
                    showSuggestions();
                } else if (b.length() > a.length()) {
                    scheduleDotSuggestions(b);
                }
                updateTitleSuggestions(false);
            }
            scheduleLint(b);
        });
        caretPositionProperty().addListener((o, a, b) -> {
            applyStyles();
            if (!lintPending) updateLintStatusForCaret();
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

    void setKnownClassNames(Supplier<Set<String>> knownClassNames) {
        this.knownClassNames = knownClassNames == null ? Set::of : knownClassNames;
    }

    void recheck() { scheduleLint(getText()); }

    private void indentSelectionOrInsertSpaces() {
        var sel = getSelection();
        int selStart = sel.getStart();
        int selEnd = sel.getEnd();
        String text = getText();
        if (selEnd <= selStart || !text.substring(selStart, selEnd).contains("\n")) {
            replaceSelection("    ");
            return;
        }
        int lineStart = selStart == 0 ? 0 : text.lastIndexOf('\n', selStart - 1) + 1;
        int effectiveEnd = text.charAt(selEnd - 1) == '\n' ? selEnd - 1 : selEnd;
        int nextNl = text.indexOf('\n', effectiveEnd);
        int blockEnd = nextNl < 0 ? text.length() : nextNl;
        String block = text.substring(lineStart, blockEnd);
        String[] lines = block.split("\n", -1);
        int[] lineStarts = new int[lines.length];
        var indented = new StringBuilder(block.length() + 4 * lines.length);
        int cursor = lineStart;
        for (int i = 0; i < lines.length; i++) {
            lineStarts[i] = cursor;
            if (i > 0) indented.append('\n');
            indented.append("    ").append(lines[i]);
            cursor += lines[i].length() + 1;
        }
        boolean caretAtStart = getCaretPosition() == selStart;
        replaceText(lineStart, blockEnd, indented.toString());
        int newStart = adjustOffsetAfterIndent(selStart, lineStarts);
        int newEnd = adjustOffsetAfterIndent(selEnd, lineStarts);
        if (caretAtStart) selectRange(newEnd, newStart);
        else selectRange(newStart, newEnd);
    }

    private void unindentSelection() {
        var sel = getSelection();
        int selStart = sel.getStart();
        int selEnd = sel.getEnd();
        String text = getText();
        int lineStart = selStart == 0 ? 0 : text.lastIndexOf('\n', selStart - 1) + 1;
        int effectiveEnd = (selEnd > selStart && text.charAt(selEnd - 1) == '\n') ? selEnd - 1 : selEnd;
        int nextNl = text.indexOf('\n', effectiveEnd);
        int blockEnd = nextNl < 0 ? text.length() : nextNl;
        String block = text.substring(lineStart, blockEnd);
        String[] lines = block.split("\n", -1);
        int[] lineStarts = new int[lines.length];
        int[] removedPerLine = new int[lines.length];
        var unindented = new StringBuilder(block.length());
        int cursor = lineStart;
        int totalRemoved = 0;
        for (int i = 0; i < lines.length; i++) {
            lineStarts[i] = cursor;
            String line = lines[i];
            int removed = 0;
            if (line.startsWith("\t")) {
                removed = 1;
            } else {
                while (removed < 4 && removed < line.length() && line.charAt(removed) == ' ') removed++;
            }
            removedPerLine[i] = removed;
            totalRemoved += removed;
            if (i > 0) unindented.append('\n');
            unindented.append(line, removed, line.length());
            cursor += line.length() + 1;
        }
        if (totalRemoved == 0) return;
        boolean hasSelection = selEnd > selStart;
        boolean caretAtStart = hasSelection && getCaretPosition() == selStart;
        replaceText(lineStart, blockEnd, unindented.toString());
        int newStart = adjustOffsetAfterUnindent(selStart, lineStarts, removedPerLine);
        if (!hasSelection) {
            moveTo(newStart);
        } else {
            int newEnd = adjustOffsetAfterUnindent(selEnd, lineStarts, removedPerLine);
            if (caretAtStart) selectRange(newEnd, newStart);
            else selectRange(newStart, newEnd);
        }
    }

    private static int adjustOffsetAfterIndent(int pos, int[] lineStarts) {
        int shift = 0;
        for (int start : lineStarts) {
            if (pos > start) shift += 4;
            else break;
        }
        return pos + shift;
    }

    private static int adjustOffsetAfterUnindent(int pos, int[] lineStarts, int[] removedPerLine) {
        int shift = 0;
        for (int i = 0; i < lineStarts.length; i++) {
            if (pos <= lineStarts[i]) break;
            shift += Math.min(removedPerLine[i], pos - lineStarts[i]);
        }
        return pos - shift;
    }

    private void handleEnter() {
        var sel = getSelection();
        int selStart = sel.getStart();
        int selEnd = sel.getEnd();
        String text = getText();
        String before = text.substring(0, selStart);
        String line = before.substring(before.lastIndexOf('\n') + 1);
        String baseIndent = line.replaceFirst("^(\\s*).*", "$1");
        String after = text.substring(selEnd);
        if (line.stripTrailing().endsWith("{")) {
            int wsBeforeBrace = 0;
            while (wsBeforeBrace < after.length()
                && (after.charAt(wsBeforeBrace) == ' ' || after.charAt(wsBeforeBrace) == '\t')) {
                wsBeforeBrace++;
            }
            if (wsBeforeBrace < after.length() && after.charAt(wsBeforeBrace) == '}') {
                String innerIndent = baseIndent + "    ";
                replaceText(selStart, selEnd + wsBeforeBrace, "\n" + innerIndent + "\n" + baseIndent);
                moveTo(selStart + 1 + innerIndent.length());
                return;
            }
            replaceSelection("\n" + baseIndent + "    ");
            return;
        }
        replaceSelection("\n" + baseIndent);
    }

    private boolean dedentClosingBrace() {
        var sel = getSelection();
        int selStart = sel.getStart();
        int selEnd = sel.getEnd();
        String text = getText();
        if (selEnd > selStart && text.substring(selStart, selEnd).contains("\n")) return false;
        int lineStart = selStart == 0 ? 0 : text.lastIndexOf('\n', selStart - 1) + 1;
        String beforeOnLine = text.substring(lineStart, selStart);
        if (beforeOnLine.isEmpty()) return false;
        for (int i = 0; i < beforeOnLine.length(); i++) {
            char c = beforeOnLine.charAt(i);
            if (c != ' ' && c != '\t') return false;
        }
        int nextNl = text.indexOf('\n', selEnd);
        int lineEnd = nextNl < 0 ? text.length() : nextNl;
        for (int i = selEnd; i < lineEnd; i++) {
            char c = text.charAt(i);
            if (c != ' ' && c != '\t') return false;
        }
        int newLen = beforeOnLine.length();
        if (beforeOnLine.endsWith("\t")) {
            newLen--;
        } else {
            int spaces = 0;
            while (newLen > 0 && spaces < 4 && beforeOnLine.charAt(newLen - 1) == ' ') {
                newLen--;
                spaces++;
            }
        }
        if (newLen == beforeOnLine.length()) return false;
        replaceText(lineStart, selEnd, beforeOnLine.substring(0, newLen) + "}");
        return true;
    }

    private void scheduleDotSuggestions(String expectedText) {
        Platform.runLater(() -> {
            if (applyingTitle || acceptingSuggestion || !getText().equals(expectedText)) return;
            int caret = getCaretPosition();
            if (caret < 2 || caret > expectedText.length() || expectedText.charAt(caret - 1) != '.') return;
            char beforeDot = expectedText.charAt(caret - 2);
            if (beforeDot != ')' && !Character.isJavaIdentifierPart(beforeDot)) return;
            var dotStyles = getStyleAtPosition(caret - 1);
            var prevStyles = getStyleAtPosition(caret - 2);
            if (dotStyles.contains("comment") || dotStyles.contains("string")
                || prevStyles.contains("comment") || prevStyles.contains("string")
                || prevStyles.contains("number")) {
                return;
            }
            showSuggestions();
        });
    }

    private void scheduleLint(String text) {
        long current = ++revision;
        boolean checkCheckpoints = resumable.getAsBoolean();
        var rawClasses = knownClassNames.get();
        Set<String> classes = rawClasses == null || rawClasses.isEmpty() ? Set.of() : Set.copyOf(rawClasses);
        if (pending != null) pending.cancel(false);
        lintPending = true;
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
                result.getResult().ifPresent(block -> {
                    for (var call : block.findAll(MethodCallExpr.class)) {
                        if (call.getNameAsString().equals("checkpoint") && call.getScope().isEmpty()) {
                            if (!checkCheckpoints) {
                                found.add(nodeProblem(text, call, "Enable 'Resumable' under Advanced to use checkpoint(...)"));
                                continue;
                            }
                            var statement = call.getParentNode().orElse(null);
                            if (!(statement instanceof ExpressionStmt) || statement.getParentNode().orElse(null) != block) {
                                found.add(nodeProblem(text, call, "checkpoint must be a top-level body statement"));
                            }
                            var seenVars = new HashSet<String>();
                            for (var arg : call.getArguments()) {
                                if (!(arg instanceof NameExpr nameExpr)) {
                                    found.add(nodeProblem(text, arg, "Checkpoint requires a variable: " + arg));
                                } else if (!seenVars.add(nameExpr.getNameAsString())) {
                                    found.add(nodeProblem(text, arg, "Duplicate checkpoint variable: " + nameExpr.getNameAsString()));
                                }
                            }
                        } else if (!classes.isEmpty()
                            && call.getNameAsString().equals("run")
                            && call.getScope().filter(s -> s instanceof NameExpr ne && ne.getNameAsString().equals("core")).isPresent()
                            && !call.getArguments().isEmpty()) {
                            var firstArg = call.getArgument(0);
                            if (firstArg instanceof NameExpr || firstArg instanceof FieldAccessExpr) {
                                String argName = firstArg.toString();
                                if (classes.contains(argName)) {
                                    found.add(nodeProblem(text, firstArg,
                                        "core.run expects " + argName + ".class (or an instance), not the bare class name"));
                                }
                            }
                        }
                    }
                });
                Platform.runLater(() -> {
                    if (revision != current) return;
                    lintPending = false;
                    problems = List.copyOf(found);
                    lastHeaderIssue = headerValidation.get();
                    updateLintStatusForCaret();
                    applyStyles();
                    caretHintUpdater.run();
                });
            } catch (Throwable failure) {
                Platform.runLater(() -> {
                    if (revision != current) return;
                    lintPending = false;
                    problems = List.of();
                    lintStatus.setText("Syntax check failed: " + failure.getMessage());
                    setStatusStyle("routine-status-error");
                    applyStyles();
                });
            }
        }, 300, TimeUnit.MILLISECONDS);
    }

    private static Problem nodeProblem(String text, Node node, String message) {
        var rangeOpt = node.getRange();
        int rawStart = rangeOpt.map(range -> offset(text, range.begin.line, range.begin.column)).orElse(0);
        int start = Math.max(0, Math.min(rawStart, Math.max(0, text.length() - 1)));
        int rawEnd = rangeOpt.map(range -> offset(text, range.end.line, range.end.column) + 1).orElse(start + 1);
        int end = Math.min(text.length(), Math.max(start + 1, rawEnd));
        return new Problem(start, end, message);
    }

    private Problem problemAt(int position, boolean inclusiveEnd) {
        Problem best = null;
        for (Problem p : problems) {
            if (position >= p.start() && position < p.end()) {
                if (best == null || (p.end() - p.start()) < (best.end() - best.start())) best = p;
            }
        }
        if (best != null || !inclusiveEnd) return best;
        for (Problem p : problems) {
            if (position >= p.start() && position <= p.end()) {
                if (best == null || (p.end() - p.start()) < (best.end() - best.start())) best = p;
            }
        }
        return best;
    }

    private void updateLintStatusForCaret() {
        Problem atCaret = problemAt(getCaretPosition(), true);
        if (atCaret != null) {
            lintStatus.setText(friendlyMessage(atCaret.message()));
            setStatusStyle("routine-status-error");
        } else if (!problems.isEmpty()) {
            lintStatus.setText(friendlyMessage(problems.getFirst().message()));
            setStatusStyle("routine-status-error");
        } else if (lastHeaderIssue != null && !lastHeaderIssue.isBlank()) {
            lintStatus.setText("Fill in: " + lastHeaderIssue);
            setStatusStyle("routine-status-warn");
        } else {
            lintStatus.setText("Ready");
            setStatusStyle("routine-status-ok");
        }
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
    private static List<String> stylesForMask(int mask) {
        List<String> cached = STYLE_CACHE[mask];
        if (cached != null) return cached;
        if (mask == 0) {
            STYLE_CACHE[0] = List.of();
            return List.of();
        }
        var list = new ArrayList<String>(Integer.bitCount(mask));
        for (int bit = 0; bit < STYLE_NAMES.length; bit++) {
            if ((mask & (1 << bit)) != 0) {
                list.add(STYLE_NAMES[bit]);
            }
        }
        List<String> immutable = List.copyOf(list);
        STYLE_CACHE[mask] = immutable;
        return immutable;
    }

    private String styledText = "";
    private List<Problem> styledProblems = List.of();
    private int[] baseMasks = new int[0];
    private int previousBracket = -1;
    private int previousMatch = -1;

    private void applyStyles() {
        String text = getText();
        int len = text.length();
        if (len == 0) {
            styledText = "";
            baseMasks = new int[0];
            previousBracket = previousMatch = -1;
            return;
        }
        if (!text.equals(styledText) || !problems.equals(styledProblems)) {
            styledText = text;
            styledProblems = List.copyOf(problems);
            baseMasks = new int[len];
            var matcher = TOKENS.matcher(text);
            while (matcher.find()) {
                int bit = matcher.group("COMMENT") != null ? STYLE_COMMENT
                    : matcher.group("STRING") != null ? STYLE_STRING
                    : matcher.group("ANNOTATION") != null ? STYLE_ANNOTATION
                    : matcher.group("NUMBER") != null ? STYLE_NUMBER
                    : STYLE_KEYWORD;
                for (int i = matcher.start(); i < matcher.end(); i++) baseMasks[i] |= bit;
            }
            for (Problem p : problems) {
                int end = Math.min(p.end(), len);
                for (int i = Math.max(0, p.start()); i < end; i++) baseMasks[i] |= STYLE_SYNTAX_ERROR;
            }
            var spans = new StyleSpansBuilder<Collection<String>>();
            int runStart = 0;
            for (int i = 1; i < len; i++) {
                if (baseMasks[i] != baseMasks[runStart]) {
                    spans.add(stylesForMask(baseMasks[runStart]), i - runStart);
                    runStart = i;
                }
            }
            spans.add(stylesForMask(baseMasks[runStart]), len - runStart);
            setStyleSpans(0, spans.create());
        } else {
            restoreBracketStyle(previousBracket);
            restoreBracketStyle(previousMatch);
        }
        previousBracket = previousMatch = -1;
        int caret = Math.min(getCaretPosition(), len);
        int index = caret > 0 && "()[]{}".indexOf(text.charAt(caret - 1)) >= 0 ? caret - 1 : caret;
        if (index >= len || "()[]{}".indexOf(text.charAt(index)) < 0
                || (baseMasks[index] & (STYLE_COMMENT | STYLE_STRING)) != 0) return;
        previousBracket = index;
        previousMatch = matchingBracket(text, index, baseMasks);
        int style = previousMatch >= 0 ? STYLE_MATCHING_BRACKET : STYLE_UNMATCHED_BRACKET;
        setStyle(index, index + 1, stylesForMask(baseMasks[index] | style));
        if (previousMatch >= 0) {
            setStyle(previousMatch, previousMatch + 1, stylesForMask(baseMasks[previousMatch] | style));
        }
    }

    private void restoreBracketStyle(int index) {
        if (index >= 0 && index < baseMasks.length) setStyle(index, index + 1, stylesForMask(baseMasks[index]));
    }

    private static int matchingBracket(String text, int index, int[] masks) {
        if ((masks[index] & (STYLE_COMMENT | STYLE_STRING)) != 0) return -1;
        String opens = "([{", closes = ")]}";
        char c = text.charAt(index);
        int type = opens.indexOf(c), direction = 1;
        if (type < 0) { type = closes.indexOf(c); direction = -1; }
        if (type < 0) return -1;
        int depth = 0;
        for (int i = index; i >= 0 && i < text.length(); i += direction) {
            if ((masks[i] & (STYLE_COMMENT | STYLE_STRING)) != 0) continue;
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
        if (bounds == null || getScene() == null || getScene().getWindow() == null) { popup.hide(); return; }
        popup.show(getScene().getWindow(), bounds.getMinX(), bounds.getMaxY());
    }
    private void acceptSuggestion() {
        var selected = choices.getSelectionModel().getSelectedItem();
        popup.hide();
        if (selected == null) return;
        acceptingSuggestion = true;
        try {
            replaceText(prefixStart(), getCaretPosition(), selected.text());
            if (selected.importName() != null) addImport.accept(selected.importName());
        } finally {
            acceptingSuggestion = false;
        }
        requestFocus();
    }

    private int atTitleStart(String text, int caret) {
        int lineStart = caret == 0 ? 0 : text.lastIndexOf('\n', caret - 1) + 1;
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
        if (bounds == null || getScene() == null || getScene().getWindow() == null) { titlePopup.hide(); return; }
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
