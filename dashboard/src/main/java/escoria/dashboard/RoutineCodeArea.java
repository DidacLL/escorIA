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
    private record Problem(int start, int end, String message) {}
    private static final Pattern TOKENS = Pattern.compile(
        "(?<COMMENT>//[^\\n]*|/\\*[\\s\\S]*?(?:\\*/|$))|" +
        "(?<STRING>\"\"\"[\\s\\S]*?(?:\"\"\"|$)|\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*')|" +
        "(?<KEYWORD>\\b(?:abstract|assert|boolean|break|byte|case|catch|char|class|const|continue|default|do|double|else|enum|extends|final|finally|float|for|if|implements|import|instanceof|int|interface|long|native|new|package|private|protected|public|record|return|sealed|short|static|strictfp|super|switch|synchronized|this|throw|throws|transient|try|var|void|volatile|while|yield|true|false|null)\\b)");
    private static final ScheduledExecutorService LINT = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "Routine syntax check"); t.setDaemon(true); return t;
    });
    private final Supplier<List<Suggestion>> suggestions;
    private final Consumer<String> addImport;
    private final Label lintStatus;
    private final BooleanSupplier resumable;
    private final Popup popup = new Popup();
    private final ListView<Suggestion> choices = new ListView<>();
    private ScheduledFuture<?> pending;
    private long revision;
    private List<Problem> problems = List.of();

    RoutineCodeArea(Supplier<List<Suggestion>> suggestions, Consumer<String> addImport, Label lintStatus, BooleanSupplier resumable) {
        this.suggestions = suggestions;
        this.addImport = addImport;
        this.lintStatus = lintStatus;
        this.resumable = resumable;
        setParagraphGraphicFactory(LineNumberFactory.get(this));
        getStylesheets().add(RoutineCodeArea.class.getResource("routine-editor.css").toExternalForm());
        choices.setPrefSize(320, 180);
        popup.getContent().add(choices);
        popup.setAutoHide(true);
        choices.setOnMouseClicked(e -> { if (e.getClickCount() == 2) acceptSuggestion(); });
        choices.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ENTER || e.getCode() == KeyCode.TAB) { acceptSuggestion(); e.consume(); }
            else if (e.getCode() == KeyCode.ESCAPE) { popup.hide(); requestFocus(); e.consume(); }
        });
        addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.isControlDown() && e.getCode() == KeyCode.SPACE) { showSuggestions(); e.consume(); }
            else if (e.getCode() == KeyCode.ENTER && !e.isControlDown() && !e.isAltDown()) {
                int caret = getCaretPosition();
                String before = getText().substring(0, caret);
                String line = before.substring(before.lastIndexOf('\n') + 1);
                String indent = line.replaceFirst("^(\\s*).*", "$1");
                if (line.stripTrailing().endsWith("{")) indent += "    ";
                replaceSelection("\n" + indent);
                e.consume();
            }
        });
        textProperty().addListener((o, a, b) -> scheduleLint(b));
        caretPositionProperty().addListener((o, a, b) -> applyStyles());
        scheduleLint("");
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
                Platform.runLater(() -> {
                    if (revision != current) return;
                    problems = List.copyOf(found);
                    lintStatus.setText(found.isEmpty() ? "Syntax OK · Ctrl+Space for suggestions" :
                        "Syntax: " + found.getFirst().message());
                    applyStyles();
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
        var items = suggestions.get().stream().filter(s -> s.text().regionMatches(true, 0, prefix, 0, prefix.length())).distinct().sorted(java.util.Comparator.comparing(Suggestion::text)).toList();
        if (items.isEmpty()) { popup.hide(); return; }
        choices.setItems(FXCollections.observableArrayList(items));
        choices.getSelectionModel().selectFirst();
        Bounds bounds = getCaretBounds().orElse(null);
        if (bounds == null || getScene() == null) return;
        popup.show(getScene().getWindow(), bounds.getMinX(), bounds.getMaxY());
        choices.requestFocus();
    }
    private void acceptSuggestion() {
        var selected = choices.getSelectionModel().getSelectedItem();
        if (selected == null) return;
        replaceText(prefixStart(), getCaretPosition(), selected.text());
        if (selected.importName() != null) addImport.accept(selected.importName());
        popup.hide(); requestFocus();
    }
}
