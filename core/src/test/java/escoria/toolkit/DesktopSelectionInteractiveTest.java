package escoria.toolkit;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JFrame;
import javax.swing.JPasswordField;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.awt.Robot;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "escoria.desktop.interactive", matches = "true")
class DesktopSelectionInteractiveTest {

    @TempDir
    Path tempDir;

    @Test
    void realNotepadSelectionAndEmptyForegroundDeadEndFallthrough() throws Exception {
        assumeInteractiveWindows();

        DesktopSelection selection = DesktopSelection.system().orElseThrow();
        String marker = "notepad-marker-" + UUID.randomUUID().toString().substring(0, 8);
        String content = "Header " + marker + " Footer";
        Path txtFile = tempDir.resolve("escoria-probe-" + marker + ".txt");
        Files.writeString(txtFile, content);

        Set<Long> preExistingNotepads = ProcessHandle.allProcesses()
            .filter(p -> p.info().command().map(c -> c.toLowerCase(Locale.ROOT).endsWith("notepad.exe")).orElse(false))
            .map(ProcessHandle::pid)
            .collect(Collectors.toSet());

        Process notepadProc;
        try {
            notepadProc = new ProcessBuilder("notepad.exe", txtFile.toAbsolutePath().toString())
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .start();
        } catch (IOException unavailable) {
            Assumptions.assumeTrue(false, "notepad.exe unavailable: " + unavailable.getMessage());
            return;
        }

        try {
            WindowsAppWindows.Candidate notepadWin = awaitWindow(
                c -> c.window().title().contains("escoria-probe-" + marker)
                    || (c.window().processId() == notepadProc.pid() && !c.window().title().isBlank()),
                10_000
            );
            long notepadHwnd = WindowsAppWindows.handleValue(notepadWin);
            long notepadPid = notepadWin.window().processId();

            WindowsAppWindows.requestFocus(notepadWin, false);
            awaitForeground(notepadHwnd, 2_000);

            Robot robot = new Robot();
            robot.setAutoDelay(30);
            if (!WindowsAppWindows.foreground(notepadWin)) {
                int[] npRect = getWindowRect(notepadHwnd);
                var tx = GraphicsEnvironment.getLocalGraphicsEnvironment()
                    .getDefaultScreenDevice().getDefaultConfiguration().getDefaultTransform();
                int cx = (int) Math.round(((npRect[0] + npRect[2]) / 2.0) / tx.getScaleX());
                int cy = (int) Math.round(((npRect[1] + npRect[3]) / 2.0) / tx.getScaleY());
                robot.mouseMove(cx, cy);
                robot.mousePress(java.awt.event.InputEvent.BUTTON1_DOWN_MASK);
                robot.mouseRelease(java.awt.event.InputEvent.BUTTON1_DOWN_MASK);
                awaitForeground(notepadHwnd, 3_000);
            }
            Thread.sleep(250);
            robot.keyPress(KeyEvent.VK_CONTROL);
            robot.keyPress(KeyEvent.VK_A);
            robot.keyRelease(KeyEvent.VK_A);
            robot.keyRelease(KeyEvent.VK_CONTROL);
            Thread.sleep(250);

            var notepadOrigin = new DesktopSelection.Origin(
                notepadHwnd,
                notepadPid,
                notepadWin.window().title(),
                "notepad.exe"
            );

            DesktopSelection.Selection directFg = selection.fromOrigin(notepadOrigin)
                .orElseThrow(() -> new AssertionError("Expected fromOrigin to recover foreground notepad.exe selection"));
            assertTrue(directFg.text().contains(marker), "Got: " + directFg.text());

            // Move pointer far away AND switch focus to a NON-excluded empty Swing JFrame (empty foreground dead-end).
            try (var emptyForeground = SwingEmptyFrame.show("escorIA Empty FG " + marker, 700, 350)) {
                WindowsAppWindows.Candidate fgCandidate = awaitWindow(
                    c -> c.window().title().equals(emptyForeground.title()),
                    5_000
                );
                awaitForeground(WindowsAppWindows.handleValue(fgCandidate), 5_000);
                robot.mouseMove(900, 500);
                Thread.sleep(150);

                DesktopSelection.Selection unfocused = selection.fromOrigin(notepadOrigin)
                    .orElseThrow(() -> new AssertionError("Expected fromOrigin to recover unfocused notepad.exe selection"));
                assertTrue(unfocused.text().contains(marker));

                // With no excluded process the foreground is the source. Never substitute
                // a selection retained in a different window when the foreground has none.
                assertTrue(selection.recoverSelection().isEmpty());
            }
        } finally {
            notepadProc.descendants().forEach(ProcessHandle::destroyForcibly);
            notepadProc.destroyForcibly();
            notepadProc.waitFor(3, TimeUnit.SECONDS);
            ProcessHandle.allProcesses()
                .filter(p -> p.info().command().map(c -> c.toLowerCase(Locale.ROOT).endsWith("notepad.exe")).orElse(false))
                .filter(p -> !preExistingNotepads.contains(p.pid()))
                .forEach(ProcessHandle::destroyForcibly);
        }
    }

    @Test
    void wordpadRichEditUnderPointerAndFocusSwitchWithoutTouchingClipboard() throws Exception {
        assumeInteractiveWindows();
        Path wordpadExe = Path.of("C:\\Program Files\\Windows NT\\Accessories\\wordpad.exe");
        Assumptions.assumeTrue(Files.isRegularFile(wordpadExe), "wordpad.exe not installed");

        DesktopSelection selection = DesktopSelection.system().orElseThrow();
        String marker = "wordpad-hover-" + UUID.randomUUID().toString().substring(0, 8);
        Path rtfFile = tempDir.resolve("escoria-wp-" + marker + ".txt");
        Files.writeString(rtfFile, ("Header " + marker + " " + marker + " Footer\r\n").repeat(12));

        Process wpProc = new ProcessBuilder(wordpadExe.toString(), rtfFile.toAbsolutePath().toString())
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .start();

        try {
            WindowsAppWindows.Candidate wpWin = awaitWindow(
                c -> c.window().processId() == wpProc.pid() && !c.window().title().isBlank(),
                10_000
            );
            long wpHwnd = WindowsAppWindows.handleValue(wpWin);
            WindowsAppWindows.requestFocus(wpWin, false);
            awaitForeground(wpHwnd, 2_000);

            Robot robot = new Robot();
            robot.setAutoDelay(30);
            if (!WindowsAppWindows.foreground(wpWin)) {
                int[] wpRect = getWindowRect(wpHwnd);
                var wpTx = GraphicsEnvironment.getLocalGraphicsEnvironment()
                    .getDefaultScreenDevice().getDefaultConfiguration().getDefaultTransform();
                int cx = (int) Math.round(((wpRect[0] + wpRect[2]) / 2.0) / wpTx.getScaleX());
                int cy = (int) Math.round(((wpRect[1] + wpRect[3]) / 2.0) / wpTx.getScaleY());
                robot.mouseMove(cx, cy);
                robot.mousePress(java.awt.event.InputEvent.BUTTON1_DOWN_MASK);
                robot.mouseRelease(java.awt.event.InputEvent.BUTTON1_DOWN_MASK);
                awaitForeground(wpHwnd, 3_000);
            }
            Thread.sleep(350);
            robot.keyPress(KeyEvent.VK_CONTROL);
            robot.keyPress(KeyEvent.VK_A);
            robot.keyRelease(KeyEvent.VK_A);
            robot.keyRelease(KeyEvent.VK_CONTROL);
            Thread.sleep(250);

            // Place pointer across the text lines area inside WordPad's document view (center-left of window).
            int[] rect = getWindowRect(wpHwnd);
            var tx = GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getDefaultScreenDevice().getDefaultConfiguration().getDefaultTransform();
            int[] yOffsets = { 210, 230, 250, 270, 190 };
            Optional<String> hovered = Optional.empty();
            String clipBefore = readClipboardStringOrNull();
            for (int yOff : yOffsets) {
                int logicalX = (int) Math.round((rect[0] + (rect[2] - rect[0]) / 2) / tx.getScaleX());
                int logicalY = (int) Math.round((rect[1] + yOff) / tx.getScaleY());
                robot.mouseMove(logicalX, logicalY);
                Thread.sleep(100);
                hovered = selection.underPointer();
                if (hovered.isPresent() && hovered.get().contains(marker)) {
                    break;
                }
            }
            assertEquals(clipBefore, readClipboardStringOrNull(), "underPointer() must not mutate clipboard");
            System.out.println("[PROBE] wordpad.exe underPointer() => " + hovered);
            assertTrue(hovered.isPresent() && hovered.get().contains(marker),
                "Expected underPointer() over WordPad RICHEDIT50W selection to return marker, got: " + hovered);

            // Switch focus to non-excluded empty frame and move pointer away.
            var wpOrigin = new DesktopSelection.Origin(wpHwnd, wpProc.pid(), wpWin.window().title(), "wordpad.exe");
            try (var emptyForeground = SwingEmptyFrame.show("escorIA WordPad FG Guard " + marker, 920, 320)) {
                WindowsAppWindows.Candidate fgCandidate = awaitWindow(
                    c -> c.window().title().equals(emptyForeground.title()),
                    5_000
                );
                awaitForeground(WindowsAppWindows.handleValue(fgCandidate), 5_000);
                robot.mouseMove(960, 360);
                Thread.sleep(150);

                DesktopSelection.Selection recovered = selection.fromOrigin(wpOrigin)
                    .orElseThrow(() -> new AssertionError("Expected fromOrigin to recover unfocused wordpad.exe"));
                assertTrue(recovered.text().contains(marker));

                assertTrue(selection.recoverSelection().isEmpty());
            }
        } finally {
            killProcessTree(wpProc);
        }
    }

    @Test
    void globalHotkeyCapturesForegroundWindowOrigin() throws Exception {
        assumeInteractiveWindows();

        String title = "escorIA Hotkey Origin " + UUID.randomUUID();
        var captured = new CompletableFuture<DesktopSelection.Origin>();
        try (var frame = SwingEmptyFrame.show(title, 860, 260);
             var events = DesktopEvents.platformDefault()) {
            WindowsAppWindows.Candidate window = awaitWindow(
                candidate -> candidate.window().title().equals(title),
                5_000
            );
            long expectedHandle = WindowsAppWindows.handleValue(window);
            long expectedProcess = ProcessHandle.current().pid();
            WindowsAppWindows.requestFocus(window, false);
            awaitForeground(expectedHandle, 5_000);

            events.registerHotkeyWithOrigin(
                Set.of(DesktopEvents.Modifier.CTRL), "F12", "Ctrl+F12", captured::complete
            );
            Robot robot = new Robot();
            robot.setAutoDelay(30);
            robot.keyPress(KeyEvent.VK_CONTROL);
            try {
                robot.keyPress(KeyEvent.VK_F12);
                robot.keyRelease(KeyEvent.VK_F12);
            } finally {
                robot.keyRelease(KeyEvent.VK_CONTROL);
            }

            DesktopSelection.Origin origin = captured.get(5, TimeUnit.SECONDS);
            assertEquals(expectedHandle, origin.windowHandle());
            assertEquals(expectedProcess, origin.processId());
            assertEquals(title, origin.windowTitle());
        }
    }

    @Test
    void realMsEdgeNestedSpanSelectionUnderPointerAndFocusSwitch() throws Exception {
        assumeInteractiveWindows();
        Path edgeExe = findEdgeExecutable().orElse(null);
        Assumptions.assumeTrue(edgeExe != null, "msedge.exe not installed");

        DesktopSelection selection = DesktopSelection.system().orElseThrow();
        String marker = "edge-nested-" + UUID.randomUUID().toString().substring(0, 8);
        String readyTitle = "READY:" + marker;
        Path htmlFile = tempDir.resolve("edge-probe-" + marker + ".html");
        Path profileDir = tempDir.resolve("edge-profile-" + marker);
        Files.createDirectories(profileDir);

        Files.writeString(htmlFile, """
            <!doctype html>
            <html>
            <head><title>escorIA Edge Loading</title></head>
            <body style="margin:0;padding:0;width:100vw;height:100vh;display:flex;align-items:center;justify-content:center;font-family:sans-serif;font-size:42px;">
              <p id="outer" style="padding:20px;">Before <span id="inner" style="display:inline-block;padding:60px 100px;">%s</span> after</p>
              <script>
                function selectTarget() {
                  const inner = document.getElementById('inner');
                  const range = document.createRange();
                  range.selectNodeContents(inner);
                  const sel = window.getSelection();
                  sel.removeAllRanges();
                  sel.addRange(range);
                  const r = inner.getBoundingClientRect();
                  const border = Math.max(0, Math.round((window.outerWidth - window.innerWidth) / 2));
                  const topChrome = Math.max(0, (window.outerHeight - window.innerHeight) - border);
                  const cx = Math.round(window.screenX + border + r.left + r.width / 2);
                  const cy = Math.round(window.screenY + topChrome + r.top + r.height / 2);
                  document.title = 'READY:%s@' + cx + ',' + cy;
                }
                window.addEventListener('load', selectTarget);
                window.addEventListener('resize', selectTarget);
                setInterval(selectTarget, 250);
              </script>
            </body>
            </html>
            """.formatted(marker, marker));

        Process edgeProc = new ProcessBuilder(
            edgeExe.toString(),
            "--guest",
            "--new-window",
            "--user-data-dir=" + profileDir.toAbsolutePath(),
            "--no-first-run",
            "--no-default-browser-check",
            "--disable-extensions",
            "--window-position=80,80",
            "--window-size=900,560",
            htmlFile.toUri().toString()
        )
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .start();

        try {
            WindowsAppWindows.Candidate edgeWin = awaitWindow(
                c -> c.window().title().contains(readyTitle),
                15_000
            );
            long edgeHwnd = WindowsAppWindows.handleValue(edgeWin);
            long edgePid = edgeWin.window().processId();
            WindowsAppWindows.requestFocus(edgeWin, false);
            awaitForeground(edgeHwnd, 5_000);
            Thread.sleep(500);

            // Re-read refreshed title so coordinates reflect final window placement.
            WindowsAppWindows.Candidate refreshedEdge = WindowsAppWindows.windowForHandle(edgeHwnd).orElse(edgeWin);
            var edgeOrigin = new DesktopSelection.Origin(
                edgeHwnd,
                edgePid,
                refreshedEdge.window().title(),
                "msedge.exe"
            );

            // Probe 1: fromOrigin while foreground.
            Optional<DesktopSelection.Selection> fgRecovered = selection.fromOrigin(edgeOrigin);
            System.out.println("[PROBE] msedge.exe foreground fromOrigin => " + fgRecovered);
            assertTrue(fgRecovered.isPresent() && fgRecovered.get().text().contains(marker),
                "Expected fromOrigin to recover nested <span> selection from msedge.exe, got: " + fgRecovered);

            // Probe 2: underPointer() over the rendered nested <span> coordinates reported by the page.
            int[] spanCenter = parseTitleCoords(refreshedEdge.window().title(), edgeHwnd);
            Robot robot = new Robot();
            robot.mouseMove(spanCenter[0], spanCenter[1]);
            Thread.sleep(200);
            String clipBefore = readClipboardStringOrNull();
            Optional<String> edgeHovered = selection.underPointer();
            assertEquals(clipBefore, readClipboardStringOrNull(), "underPointer() must not mutate clipboard");
            System.out.println("[PROBE] msedge.exe underPointer() at (" + spanCenter[0] + "," + spanCenter[1] + ") => " + edgeHovered);
            assertTrue(edgeHovered.isPresent() && edgeHovered.get().contains(marker),
                "Expected underPointer() to recover nested <span> in msedge.exe without early-return bug, got: " + edgeHovered);

            // Probe 3: Switch focus to a non-excluded empty window and verify only the explicit origin recovers the previous selection.
            try (var emptyForeground = SwingEmptyFrame.show("escorIA Edge FG Guard " + marker, 1020, 120)) {
                WindowsAppWindows.Candidate fgCandidate = awaitWindow(
                    c -> c.window().title().equals(emptyForeground.title()),
                    5_000
                );
                awaitForeground(WindowsAppWindows.handleValue(fgCandidate), 5_000);
                robot.mouseMove(1080, 160);
                Thread.sleep(150);

                Optional<DesktopSelection.Selection> unfocusedEdge = selection.fromOrigin(edgeOrigin);
                System.out.println("[PROBE] msedge.exe unfocused fromOrigin => " + unfocusedEdge);
                assertTrue(unfocusedEdge.isPresent() && unfocusedEdge.get().text().contains(marker),
                    "Expected unfocused fromOrigin on msedge.exe to recover nested <span>, got: " + unfocusedEdge);

                assertTrue(selection.recoverSelection().isEmpty());
            }
        } finally {
            killProcessTree(edgeProc);
            ProcessHandle.allProcesses()
                .filter(p -> p.info().command().map(c -> c.toLowerCase(Locale.ROOT).endsWith("msedge.exe")).orElse(false))
                .filter(p -> p.info().commandLine().map(cmd -> cmd.contains("edge-profile-" + marker)).orElse(false))
                .forEach(ProcessHandle::destroyForcibly);
            Thread.sleep(300);
        }
    }

    @Test
    void swingTextAreaObservationAndPasswordProtection() throws Exception {
        assumeInteractiveWindows();

        DesktopSelection selection = DesktopSelection.system().orElseThrow();
        String marker = "swing-" + UUID.randomUUID().toString().substring(0, 8);
        String areaText = "Swing selectable " + marker + " text";
        String secret = "swing-pwd-" + marker;

        var holder = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            var frame = new JFrame("escorIA Swing Probe " + marker);
            var area = new JTextArea(areaText);
            area.select(17, 17 + marker.length());
            frame.add(area);
            frame.setSize(400, 180);
            frame.setLocation(120, 120);
            frame.setVisible(true);
            frame.toFront();
            area.requestFocusInWindow();
            holder[0] = frame;
        });

        try {
            WindowsAppWindows.Candidate swingWin = awaitWindow(
                c -> c.window().title().equals("escorIA Swing Probe " + marker),
                5_000
            );
            long swingHwnd = WindowsAppWindows.handleValue(swingWin);
            var swingOrigin = new DesktopSelection.Origin(
                swingHwnd, ProcessHandle.current().pid(), swingWin.window().title(), "java.exe"
            );
            Optional<DesktopSelection.Selection> swingAreaResult = selection.fromOrigin(swingOrigin);
            System.out.println("[PROBE] Swing JTextArea without JAB fromOrigin => " + swingAreaResult);
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                holder[0].setVisible(false);
                holder[0].dispose();
            });
        }

        var pwdHolder = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            var frame = new JFrame("escorIA Swing PWD " + marker);
            var pwd = new JPasswordField(secret);
            pwd.selectAll();
            frame.add(pwd);
            frame.setSize(340, 120);
            frame.setLocation(160, 160);
            frame.setVisible(true);
            frame.toFront();
            pwd.requestFocusInWindow();
            pwdHolder[0] = frame;
        });

        try {
            WindowsAppWindows.Candidate pwdWin = awaitWindow(
                c -> c.window().title().equals("escorIA Swing PWD " + marker),
                5_000
            );
            var pwdOrigin = new DesktopSelection.Origin(
                WindowsAppWindows.handleValue(pwdWin),
                ProcessHandle.current().pid(),
                pwdWin.window().title(),
                "java.exe"
            );
            assertEquals(Optional.empty(), selection.fromOrigin(pwdOrigin));
            Optional<DesktopSelection.Selection> anyRecovered = selection.recoverSelection();
            anyRecovered.ifPresent(found -> {
                assertNotEquals(pwdOrigin.windowHandle(), found.origin().windowHandle());
                assertFalse(found.text().contains(secret));
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                pwdHolder[0].setVisible(false);
                pwdHolder[0].dispose();
            });
        }
    }

    private static void assumeInteractiveWindows() {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "Requires non-headless desktop");
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        Assumptions.assumeTrue(os.contains("win"), "Requires Windows");
        Assumptions.assumeTrue(DesktopSelection.system().isPresent(), "Requires DesktopSelection.system()");
    }

    private static Optional<Path> findEdgeExecutable() {
        List<Path> candidates = List.of(
            Path.of("C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe"),
            Path.of("C:\\Program Files\\Microsoft\\Edge\\Application\\msedge.exe")
        );
        return candidates.stream().filter(Files::isRegularFile).findFirst();
    }

    private static WindowsAppWindows.Candidate awaitWindow(
        java.util.function.Predicate<WindowsAppWindows.Candidate> predicate,
        long timeoutMillis
    ) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        while (System.nanoTime() < deadline) {
            for (var c : WindowsAppWindows.visibleWindows()) {
                if (predicate.test(c)) {
                    return c;
                }
            }
            Thread.sleep(50);
        }
        throw new AssertionError("Timed out waiting for matching window");
    }

    private static void awaitForeground(long expectedHwnd, long timeoutMillis) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        while (System.nanoTime() < deadline) {
            var fg = WindowsAppWindows.foregroundWindow();
            if (fg.isPresent() && WindowsAppWindows.handleValue(fg.get()) == expectedHwnd) {
                return;
            }
            Thread.sleep(50);
        }
    }

    private static int[] parseTitleCoords(String title, long hwnd) throws Exception {
        int at = title.indexOf('@');
        if (at >= 0) {
            int end = title.indexOf(' ', at);
            String coordPart = (end > at ? title.substring(at + 1, end) : title.substring(at + 1)).trim();
            int comma = coordPart.indexOf(',');
            if (comma > 0) {
                try {
                    int x = Integer.parseInt(coordPart.substring(0, comma).trim());
                    int y = Integer.parseInt(coordPart.substring(comma + 1).trim());
                    return new int[] { x, y };
                } catch (NumberFormatException ignored) {
                    // Fall through to window-center calculation.
                }
            }
        }
        int[] rect = getWindowRect(hwnd);
        var tx = GraphicsEnvironment.getLocalGraphicsEnvironment()
            .getDefaultScreenDevice().getDefaultConfiguration().getDefaultTransform();
        return new int[] {
            (int) Math.round(((rect[0] + rect[2]) / 2.0) / tx.getScaleX()),
            (int) Math.round(((rect[1] + rect[3]) / 2.0 + 40) / tx.getScaleY())
        };
    }

    private static int[] getWindowRect(long hwnd) throws Exception {
        var linker = java.lang.foreign.Linker.nativeLinker();
        var user32 = java.lang.foreign.SymbolLookup.libraryLookup("user32.dll", java.lang.foreign.Arena.global());
        var getWindowRect = linker.downcallHandle(
            user32.find("GetWindowRect").orElseThrow(),
            java.lang.foreign.FunctionDescriptor.of(
                java.lang.foreign.ValueLayout.JAVA_INT,
                java.lang.foreign.ValueLayout.ADDRESS,
                java.lang.foreign.ValueLayout.ADDRESS
            )
        );
        try (var arena = java.lang.foreign.Arena.ofConfined()) {
            var rect = arena.allocate(16, 4);
            int ok = (int) getWindowRect.invokeExact(java.lang.foreign.MemorySegment.ofAddress(hwnd), rect);
            if (ok == 0) {
                throw new IOException("GetWindowRect failed for " + hwnd);
            }
            return new int[] {
                rect.get(java.lang.foreign.ValueLayout.JAVA_INT, 0),
                rect.get(java.lang.foreign.ValueLayout.JAVA_INT, 4),
                rect.get(java.lang.foreign.ValueLayout.JAVA_INT, 8),
                rect.get(java.lang.foreign.ValueLayout.JAVA_INT, 12)
            };
        } catch (Throwable t) {
            throw new IOException(t);
        }
    }

    private static String readClipboardStringOrNull() {
        try {
            var clipboard = Toolkit.getDefaultToolkit().getSystemClipboard();
            if (clipboard.isDataFlavorAvailable(DataFlavor.stringFlavor)) {
                return (String) clipboard.getData(DataFlavor.stringFlavor);
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static void killProcessTree(Process proc) {
        if (proc == null) return;
        proc.descendants().forEach(ProcessHandle::destroyForcibly);
        proc.destroyForcibly();
        try {
            proc.waitFor(3, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class SwingEmptyFrame implements AutoCloseable {
        private final JFrame frame;
        private final String title;

        private SwingEmptyFrame(JFrame frame, String title) {
            this.frame = frame;
            this.title = title;
        }

        static SwingEmptyFrame show(String title, int x, int y) throws Exception {
            var holder = new JFrame[1];
            SwingUtilities.invokeAndWait(() -> {
                var frame = new JFrame(title);
                frame.setSize(320, 140);
                frame.setLocation(x, y);
                frame.setVisible(true);
                frame.toFront();
                frame.requestFocus();
                holder[0] = frame;
            });
            return new SwingEmptyFrame(holder[0], title);
        }

        String title() { return title; }

        @Override
        public void close() throws Exception {
            SwingUtilities.invokeAndWait(() -> {
                frame.setVisible(false);
                frame.dispose();
            });
        }
    }
}
