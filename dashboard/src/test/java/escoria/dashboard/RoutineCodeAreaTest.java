package escoria.dashboard;

import javafx.application.Platform;
import javafx.scene.control.Label;
import org.fxmisc.richtext.model.StyleSpan;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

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
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        } catch (ExecutionException e) {
            throw new RuntimeException(e.getCause());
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
    void derivesValidJavaClassNameFromTitle() {
        assertEquals("SummarizeNotes", RoutineEditor.classNameFromTitle("summarize notes"));
        assertEquals("MyOperation", RoutineEditor.classNameFromTitle("myOperation"));
        assertEquals("Routine2Step", RoutineEditor.classNameFromTitle("2 step"));
        assertEquals("PatataFrita", RoutineEditor.classNameFromTitle("  patata-frita! "));
        assertEquals("", RoutineEditor.classNameFromTitle("   "));
    }

    @Test
    void translatesCommonCompilerErrorsIntoPlainHints() {
        String hint = RoutineEditor.friendlyCompilerSummary(
            "error: cannot find symbol\nerror: missing return statement\nerror: ';' expected"
        );
        assertTrue(hint.contains("Quick hint:"));
        assertTrue(hint.contains("wasn't recognized"));
        assertTrue(hint.contains("return"));
        assertTrue(hint.contains("semicolon"));
        assertEquals("", RoutineEditor.friendlyCompilerSummary(""));
    }
}
