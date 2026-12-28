package escoria.dashboard;

import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.stage.Popup;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.fxmisc.richtext.model.StyleSpan;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoutineCodeAreaTest {

    @BeforeAll
    static void initJavaFx() {
        try {
            Platform.startup(() -> {});
        } catch (IllegalStateException alreadyStarted) {
            // Toolkit already initialized in this JVM.
        } catch (UnsupportedOperationException noDisplay) {
            Assumptions.abort("JavaFX display unavailable in headless environment: " + noDisplay.getMessage());
        }
        Platform.setImplicitExit(false);
    }

    private static <T> T onFxThread(Supplier<T> action) {
        if (Platform.isFxApplicationThread()) {
            return action.get();
        }
        var future = new CompletableFuture<T>();
        Platform.runLater(() -> {
            try {
                future.complete(action.get());
            } catch (Throwable t) {
                future.completeExceptionally(t);
            }
        });
        try {
            return future.get(15, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        } catch (ExecutionException e) {
            throw new RuntimeException(e.getCause());
        } catch (TimeoutException e) {
            throw new RuntimeException("Timed out waiting for FX thread", e);
        }
    }

    private static void awaitLintSettled(Label status) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            String text = onFxThread(status::getText);
            if (!text.isEmpty() && !text.equals("Checking syntax…")) {
                return;
            }
            Thread.sleep(25);
        }
        throw new AssertionError("Timed out waiting for lint status; last value: " + onFxThread(status::getText));
    }

    @Test
    void mergesConsecutiveStyleSpansAndHighlightsTextBlocks() {
        onFxThread(() -> {
            var status = new Label();
            var area = new RoutineCodeArea(List::of, s -> {}, status, () -> false);
            String code = """
                var message = \"""
                    hello (world)
                    \""";
                return message;
                """;
            area.replaceText(code);

            var spans = area.getStyleSpans(0, code.length());
            assertTrue(spans.getSpanCount() < code.length() / 2,
                () -> "Expected run-length merged spans, got " + spans.getSpanCount() + " for " + code.length() + " chars");

            int parenIndex = code.indexOf('(');
            var stylesAtParen = area.getStyleAtPosition(parenIndex);
            assertTrue(stylesAtParen.contains("string"), () -> "Expected text block content styled as string: " + stylesAtParen);
            assertFalse(stylesAtParen.contains("matching-bracket"), () -> "Bracket inside text block should not match: " + stylesAtParen);
            return null;
        });
    }

    @Test
    void reportsValidSyntaxAndMisplacedCheckpointWithFullCallRange() throws Exception {
        var status = onFxThread(Label::new);
        var resumable = new AtomicBoolean(false);
        var area = onFxThread(() -> new RoutineCodeArea(List::of, s -> {}, status, resumable::get));

        onFxThread(() -> {
            area.replaceText("return input;");
            return null;
        });
        awaitLintSettled(status);
        assertEquals("Ready", onFxThread(status::getText));

        String badCheckpoint = """
            if (true) {
                checkpoint(input);
            }
            return input;
            """;
        onFxThread(() -> {
            resumable.set(true);
            area.replaceText(badCheckpoint);
            area.recheck();
            return null;
        });
        awaitLintSettled(status);
        String msg = onFxThread(status::getText);
        assertTrue(msg.contains("checkpoint must be a top-level body statement"), () -> "Unexpected lint status: " + msg);

        int errorChars = onFxThread(() -> {
            int count = 0;
            for (StyleSpan<Collection<String>> span : area.getStyleSpans(0, badCheckpoint.length())) {
                if (span.getStyle().contains("syntax-error")) {
                    count += span.getLength();
                }
            }
            return count;
        });
        assertTrue(errorChars >= "checkpoint(input)".length(),
            () -> "Expected full checkpoint call underlined, got " + errorChars + " chars");
    }

    @Test
    void reportsSyntaxErrorsWithoutStickingOnChecking() throws Exception {
        var status = onFxThread(Label::new);
        var area = onFxThread(() -> new RoutineCodeArea(List::of, s -> {}, status, () -> false));

        onFxThread(() -> {
            area.replaceText("var x = ;");
            return null;
        });
        awaitLintSettled(status);
        String msg = onFxThread(status::getText);
        assertFalse(msg.isBlank() || msg.equals("Ready"), () -> "Expected syntax error status, got: " + msg);
    }

    @Test
    void replacesExactTitleCaseInsensitivelyAndAddsImport() {
        var addedImports = new java.util.ArrayList<String>();
        var status = onFxThread(Label::new);
        var entries = List.of(
            new RoutineCodeArea.TitleEntry("Extract Text", "ExtractText", "escoria.operations.ExtractText"),
            new RoutineCodeArea.TitleEntry("Rank Items", "RankItems", "escoria.operations.RankItems")
        );
        var area = onFxThread(() -> new RoutineCodeArea(
            List::of, () -> entries, addedImports::add, status, () -> false, RoutineCodeArea.DEFAULT_TITLE_SHORTCUT
        ));

        onFxThread(() -> {
            area.replaceText("core.run(@extract text");
            return null;
        });
        // Wait for deferred Platform.runLater auto-replacement.
        onFxThread(() -> null);

        assertEquals("core.run(ExtractText.class", onFxThread(area::getText));
        assertEquals(List.of("escoria.operations.ExtractText"), addedImports);
    }

    @Test
    void flagsMissingDotClassInCoreRunAndShowsIncompleteHeader() throws Exception {
        var status = onFxThread(Label::new);
        var area = onFxThread(() -> new RoutineCodeArea(List::of, s -> {}, status, () -> false));
        area.setKnownClassNames(() -> java.util.Set.of("CentroidClassifyRoutine"));
        area.setHeaderValidation(() -> "Select a Family or enter both Input type and Output type.");

        onFxThread(() -> {
            area.replaceText("core.run(CentroidClassifyRoutine, input);");
            return null;
        });
        awaitLintSettled(status);
        String missingClass = onFxThread(status::getText);
        assertTrue(missingClass.contains("CentroidClassifyRoutine.class"),
            () -> "Expected missing .class hint, got: " + missingClass);

        onFxThread(() -> {
            area.replaceText("return input;");
            return null;
        });
        awaitLintSettled(status);
        String headerMsg = onFxThread(status::getText);
        assertTrue(headerMsg.startsWith("Fill in:"),
            () -> "Expected incomplete header message, got: " + headerMsg);
    }

    @Test
    void doesNotFlagCoreRunMissingDotClassInsideCommentsOrStringLiterals() throws Exception {
        var status = onFxThread(Label::new);
        var area = onFxThread(() -> new RoutineCodeArea(List::of, s -> {}, status, () -> false));
        area.setKnownClassNames(() -> java.util.Set.of("Foo", "Outer.Bar"));

        String code = """
            // core.run(Foo, input)
            /* core.run(Outer.Bar, input) */
            var example = "core.run(Foo, input)";
            return example;
            """;
        onFxThread(() -> {
            area.replaceText(code);
            return null;
        });
        awaitLintSettled(status);
        assertEquals("Ready", onFxThread(status::getText));

        onFxThread(() -> {
            area.replaceText("core.run(Outer.Bar, input);");
            return null;
        });
        awaitLintSettled(status);
        String qualifiedMsg = onFxThread(status::getText);
        assertTrue(qualifiedMsg.contains("Outer.Bar.class"),
            () -> "Expected missing .class hint for qualified name, got: " + qualifiedMsg);
    }

    @Test
    void derivesValidJavaClassNameFromTitle() {
        assertEquals("SummarizeNotes", RoutineEditor.classNameFromTitle("summarize notes"));
        assertEquals("MyOperation", RoutineEditor.classNameFromTitle("myOperation"));
        assertEquals("Routine2Step", RoutineEditor.classNameFromTitle("2 step"));
        assertEquals("PatataFrita", RoutineEditor.classNameFromTitle("  patata-frita! "));
        assertEquals("", RoutineEditor.classNameFromTitle("   "));
    }

    @Test
    void displaysCompilerMessagesWithoutInferringTheirMeaningFromEnglishText() {
        String messages = "Body line 2, column 5: no se encuentra el símbolo\n"
            + "Body line 3, column 8: incompatible types";
        String display = RoutineEditor.compilationDiagnostics(false, messages);
        assertTrue(display.startsWith("Compilation failed"));
        assertTrue(display.endsWith(messages));
        assertFalse(display.contains("Quick hint:"));
        assertEquals("Compiled! Restart Core to run this Routine in Playground.",
            RoutineEditor.compilationDiagnostics(true, ""));
    }

    @Test
    void highlightsAnnotationsAndNumbersWhilePreservingAtTitleCompletion() {
        var addedImports = new java.util.ArrayList<String>();
        var entries = List.of(
            new RoutineCodeArea.TitleEntry("Extract Text", "ExtractText", "escoria.operations.ExtractText")
        );
        var area = onFxThread(() -> new RoutineCodeArea(
            List::of, () -> entries, addedImports::add, new Label(), () -> false, RoutineCodeArea.DEFAULT_TITLE_SHORTCUT
        ));

        String code = """
            // comment 42 @Ignored
            @SuppressWarnings("all")
            var a = 42;
            var b = 0xFF;
            var c = 1_000L;
            var d = 3.14f;
            return "text";
            """;
        onFxThread(() -> {
            area.replaceText(code);
            return null;
        });

        onFxThread(() -> {
            assertTrue(area.getStyleOfChar(code.indexOf("// comment")).contains("comment"));
            assertTrue(area.getStyleOfChar(code.indexOf("@SuppressWarnings")).contains("annotation"));
            assertTrue(area.getStyleOfChar(code.indexOf("42;")).contains("number"));
            assertTrue(area.getStyleOfChar(code.indexOf("0xFF")).contains("number"));
            assertTrue(area.getStyleOfChar(code.indexOf("1_000L")).contains("number"));
            assertTrue(area.getStyleOfChar(code.indexOf("3.14f")).contains("number"));
            assertTrue(area.getStyleOfChar(code.indexOf("var a")).contains("keyword"));
            assertTrue(area.getStyleOfChar(code.indexOf("\"text\"")).contains("string"));

            area.replaceText("@SuppressWarnings(\"all\")\n@extract text");
            return null;
        });
        onFxThread(() -> null);

        assertEquals("@SuppressWarnings(\"all\")\nExtractText", onFxThread(area::getText));
        assertEquals(List.of("escoria.operations.ExtractText"), addedImports);
    }

    @Test
    void tabIndentsMultiLineSelectionAndShiftTabUnindentsConsumingEvent() {
        onFxThread(() -> {
            var area = new RoutineCodeArea(List::of, s -> {}, new Label(), () -> false);
            area.replaceText("one\ntwo\nthree");
            area.selectRange(1, 10);

            var tab = new KeyEvent(area, area, KeyEvent.KEY_PRESSED, "", "", KeyCode.TAB, false, false, false, false);
            area.fireEvent(tab);
            assertTrue(tab.isConsumed());
            assertEquals("    one\n    two\n    three", area.getText());
            assertEquals("ne\n    two\n    th", area.getSelectedText());

            var shiftTabMulti = new KeyEvent(area, area, KeyEvent.KEY_PRESSED, "", "", KeyCode.TAB, true, false, false, false);
            area.fireEvent(shiftTabMulti);
            assertTrue(shiftTabMulti.isConsumed());
            assertEquals("one\ntwo\nthree", area.getText());

            // Single-line Shift+Tab with caret (no selection) unindents and consumes TAB.
            area.replaceText("    single");
            area.moveTo(6);
            var shiftTabSingle = new KeyEvent(area, area, KeyEvent.KEY_PRESSED, "", "", KeyCode.TAB, true, false, false, false);
            area.fireEvent(shiftTabSingle);
            assertTrue(shiftTabSingle.isConsumed());
            assertEquals("single", area.getText());
            assertEquals(2, area.getCaretPosition());

            // Single-line Shift+Tab on unindented line still consumes TAB so focus does not leave editor.
            var shiftTabAtZero = new KeyEvent(area, area, KeyEvent.KEY_PRESSED, "", "", KeyCode.TAB, true, false, false, false);
            area.fireEvent(shiftTabAtZero);
            assertTrue(shiftTabAtZero.isConsumed());
            assertEquals("single", area.getText());
            return null;
        });
    }

    @Test
    void enterSplitsBracesCleanlyAndClosingBraceKeyTypedDedents() {
        onFxThread(() -> {
            var area = new RoutineCodeArea(List::of, s -> {}, new Label(), () -> false);
            area.replaceText("    if (true) {}");
            area.moveTo("    if (true) {".length());

            var enter = new KeyEvent(area, area, KeyEvent.KEY_PRESSED, "", "", KeyCode.ENTER, false, false, false, false);
            area.fireEvent(enter);
            assertTrue(enter.isConsumed());
            assertEquals("    if (true) {\n        \n    }", area.getText());
            assertEquals("    if (true) {\n        ".length(), area.getCaretPosition());

            // Typing '}' on a whitespace-only indented line dedents 4 spaces.
            area.replaceText("    if (true) {\n        ");
            area.moveTo(area.getLength());
            var braceTyped = new KeyEvent(area, area, KeyEvent.KEY_TYPED, "}", "}", KeyCode.UNDEFINED, false, false, false, false);
            area.fireEvent(braceTyped);
            assertTrue(braceTyped.isConsumed());
            assertEquals("    if (true) {\n    }", area.getText());

            // Typing '}' on a line with non-whitespace characters does not dedent.
            area.replaceText("    return x");
            area.moveTo(area.getLength());
            var nonWsBrace = new KeyEvent(area, area, KeyEvent.KEY_TYPED, "}", "}", KeyCode.UNDEFINED, false, false, false, false);
            area.fireEvent(nonWsBrace);
            assertEquals("    return x}", area.getText());
            return null;
        });
    }

    @Test
    void marksMatchedAndUnmatchedBracketsOutsideCommentsAndStringsOnly() {
        onFxThread(() -> {
            var area = new RoutineCodeArea(List::of, s -> {}, new Label(), () -> false);
            String code = "var ok = (1 + 2);\nvar bad = (3;\n// (\nvar s = \"(\";";
            area.replaceText(code);

            int matchedOpen = code.indexOf("(1");
            int matchedClose = code.indexOf(");");
            area.moveTo(matchedOpen + 1);
            assertTrue(area.getStyleOfChar(matchedOpen).contains("matching-bracket"));
            assertTrue(area.getStyleOfChar(matchedClose).contains("matching-bracket"));
            assertFalse(area.getStyleOfChar(matchedOpen).contains("unmatched-bracket"));

            int unmatchedOpen = code.indexOf("(3");
            area.moveTo(unmatchedOpen + 1);
            assertTrue(area.getStyleOfChar(unmatchedOpen).contains("unmatched-bracket"));
            assertFalse(area.getStyleOfChar(unmatchedOpen).contains("matching-bracket"));

            int commentParen = code.indexOf("// (") + 3;
            area.moveTo(commentParen + 1);
            assertTrue(area.getStyleOfChar(commentParen).contains("comment"));
            assertFalse(area.getStyleOfChar(commentParen).contains("unmatched-bracket"));
            assertFalse(area.getStyleOfChar(commentParen).contains("matching-bracket"));

            int stringParen = code.indexOf("\"(") + 1;
            area.moveTo(stringParen + 1);
            assertTrue(area.getStyleOfChar(stringParen).contains("string"));
            assertFalse(area.getStyleOfChar(stringParen).contains("unmatched-bracket"));
            assertFalse(area.getStyleOfChar(stringParen).contains("matching-bracket"));
            return null;
        });
    }

    @Test
    void validatesCheckpointRulesUpdatesStatusForCaretErrorAndChecksCss() throws Exception {
        var status = onFxThread(Label::new);
        var resumable = new AtomicBoolean(false);
        var area = onFxThread(() -> new RoutineCodeArea(List::of, s -> {}, status, resumable::get));

        assertEquals(Duration.ofMillis(250), onFxThread(area::getMouseOverTextDelay));

        // 1. checkpoint(...) flagged when resumable is false.
        onFxThread(() -> {
            area.replaceText("var a = input;\ncheckpoint(a);\nreturn a;");
            return null;
        });
        awaitLintSettled(status);
        String notResumableMsg = onFxThread(status::getText);
        assertTrue(notResumableMsg.contains("Resumable"), () -> "Expected resumable hint, got: " + notResumableMsg);

        // 2. Non-identifier argument flagged when resumable is true.
        onFxThread(() -> {
            resumable.set(true);
            area.replaceText("var a = input;\ncheckpoint(\"x\");\nreturn a;");
            area.recheck();
            return null;
        });
        awaitLintSettled(status);
        String nonIdentMsg = onFxThread(status::getText);
        assertTrue(nonIdentMsg.contains("Checkpoint requires a variable"), () -> "Unexpected lint: " + nonIdentMsg);

        // 3. Duplicate checkpoint args + caret-aware status for non-first error.
        String multiError = "var first = ;\nvar a = input;\ncheckpoint(a, a);\nreturn a;";
        onFxThread(() -> {
            area.moveTo(0);
            area.replaceText(multiError);
            area.recheck();
            return null;
        });
        awaitLintSettled(status);
        String firstMsg = onFxThread(status::getText);
        assertFalse(firstMsg.contains("Duplicate checkpoint variable"),
            () -> "Expected first error initially, got: " + firstMsg);

        onFxThread(() -> {
            area.moveTo(multiError.indexOf(", a)") + 2);
            return null;
        });
        String secondMsg = onFxThread(status::getText);
        assertTrue(secondMsg.contains("Duplicate checkpoint variable: a"),
            () -> "Expected duplicate checkpoint error at caret, got: " + secondMsg);

        // 4. CSS .syntax-error uses wavy underline without overriding -fx-fill.
        try (var in = RoutineCodeArea.class.getResourceAsStream("routine-editor.css")) {
            String css = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            var m = Pattern.compile("\\.syntax-error\\s*\\{([^}]*)\\}", Pattern.DOTALL).matcher(css);
            assertTrue(m.find(), "Expected .syntax-error rule in routine-editor.css");
            String ruleBody = m.group(1);
            assertTrue(ruleBody.contains("-rtfx-underline-color"));
            assertTrue(ruleBody.contains("-rtfx-underline-wave-radius"));
            assertFalse(ruleBody.contains("-fx-fill"));
        }
    }

    @Test
    void typingDotShowsSuggestionsAndAcceptingInsertsTextImportWithoutReopening() {
        var addedImports = new java.util.ArrayList<String>();
        var status = onFxThread(Label::new);
        var stageRef = new Stage[1];
        var area = onFxThread(() -> {
            var codeArea = new RoutineCodeArea(
                () -> List.of(new RoutineCodeArea.Suggestion("builder()", "escoria.toolkit.DesktopForms")),
                addedImports::add,
                status,
                () -> false
            );
            var stage = new Stage();
            stage.setOpacity(0);
            stage.setScene(new Scene(codeArea, 480, 240));
            stage.show();
            codeArea.applyCss();
            codeArea.layout();
            codeArea.requestFocus();
            stageRef[0] = stage;
            return codeArea;
        });

        try {
            onFxThread(() -> {
                area.replaceText("DesktopForms");
                area.moveTo("DesktopForms".length());
                area.insertText(area.getLength(), ".");
                return null;
            });
            // Flush deferred Platform.runLater from scheduleDotSuggestions.
            onFxThread(() -> null);

            long openPopupsBefore = onFxThread(() ->
                Window.getWindows().stream().filter(w -> w instanceof Popup && w.isShowing()).count());
            assertTrue(openPopupsBefore >= 1, "Expected suggestions popup to show after typing '.'");

            boolean consumed = onFxThread(() -> {
                var enter = new KeyEvent(area, area, KeyEvent.KEY_PRESSED, "", "", KeyCode.ENTER, false, false, false, false);
                area.fireEvent(enter);
                return enter.isConsumed();
            });
            assertTrue(consumed);
            // Flush any deferred runLater calls to ensure popup does not reopen.
            onFxThread(() -> null);

            assertEquals("DesktopForms.builder()", onFxThread(area::getText));
            assertEquals(List.of("escoria.toolkit.DesktopForms"), addedImports);
            long openPopupsAfter = onFxThread(() ->
                Window.getWindows().stream().filter(w -> w instanceof Popup && w.isShowing()).count());
            assertEquals(0, openPopupsAfter, "Expected popup to hide after accepting suggestion and not reopen");
        } finally {
            onFxThread(() -> {
                if (stageRef[0] != null) stageRef[0].hide();
                return null;
            });
        }
    }

    @Test
    void handlesLeadingNewlineAtOffsetZeroWithoutIndexErrors() {
        onFxThread(() -> {
            var area = new RoutineCodeArea(List::of, s -> {}, new Label(), () -> false);

            // 1. "\n    foo" with Shift+Tab at caret 0.
            area.replaceText("\n    foo");
            area.moveTo(0);
            var shiftTab = new KeyEvent(area, area, KeyEvent.KEY_PRESSED, "", "", KeyCode.TAB, true, false, false, false);
            area.fireEvent(shiftTab);
            assertTrue(shiftTab.isConsumed());
            assertEquals("\n    foo", area.getText());

            // 2. "\nfoo" with '}' KEY_TYPED at caret 0.
            area.replaceText("\nfoo");
            area.moveTo(0);
            var braceTyped = new KeyEvent(area, area, KeyEvent.KEY_TYPED, "}", "}", KeyCode.UNDEFINED, false, false, false, false);
            area.fireEvent(braceTyped);
            assertEquals("}\nfoo", area.getText());

            // 3. "\n" with Tab selection [0, 1].
            area.replaceText("\n");
            area.selectRange(0, 1);
            var tabSingleNewline = new KeyEvent(area, area, KeyEvent.KEY_PRESSED, "", "", KeyCode.TAB, false, false, false, false);
            area.fireEvent(tabSingleNewline);
            assertTrue(tabSingleNewline.isConsumed());
            assertEquals("    \n", area.getText());

            // 4. "\nfoo" with Tab selection [0, 2].
            area.replaceText("\nfoo");
            area.selectRange(0, 2);
            var tabLeadingNewline = new KeyEvent(area, area, KeyEvent.KEY_PRESSED, "", "", KeyCode.TAB, false, false, false, false);
            area.fireEvent(tabLeadingNewline);
            assertTrue(tabLeadingNewline.isConsumed());
            assertEquals("    \n    foo", area.getText());
            return null;
        });
    }
}
