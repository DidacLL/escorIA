package escoria.toolkit;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import javax.swing.JFrame;
import javax.swing.JPasswordField;
import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("local")
class DesktopSelectionRecoveryTest {

    @Test
    void exposesOriginAndSelectionContractsOnWindows() throws Exception {
        assumeInteractiveWindows();

        DesktopSelection selection = DesktopSelection.system().orElseThrow();

        var normalized = new DesktopSelection.Origin(123L, 456L, null, null);
        assertEquals("", normalized.windowTitle());
        assertEquals("", normalized.processName());

        assertThrows(NullPointerException.class, () -> new DesktopSelection.Selection(null, normalized));
        assertThrows(NullPointerException.class, () -> new DesktopSelection.Selection("text", null));

        assertEquals(Optional.empty(), selection.fromOrigin(new DesktopSelection.Origin(0L, 0L, "", "")));
    }

    @Test
    void underPointerLeavesClipboardUntouched() throws Exception {
        assumeInteractiveWindows();

        DesktopSelection selection = DesktopSelection.system().orElseThrow();
        String clipboardBefore = readClipboardStringOrNull();

        // Should never throw or mutate the system clipboard.
        selection.underPointer();

        String clipboardAfter = readClipboardStringOrNull();
        assertEquals(clipboardBefore, clipboardAfter);
    }

    @Test
    @EnabledIfSystemProperty(named = "escoria.desktop.interactive", matches = "true")
    void recoversWin32EditAndRichEditSelectionsAcrossFocusChangeWithoutLeakingPasswords() throws Exception {
        assumeInteractiveWindows();

        DesktopSelection selection = DesktopSelection.system().orElseThrow();
        String marker = UUID.randomUUID().toString().substring(0, 8);
        String editTarget = "selection-edit-" + marker;
        String richTarget = "selection-rich-" + marker;

        // 1. Classic Win32 Edit control (TextBox) unfocused behind a foreground Swing frame.
        try (var editWindow = WinFormsTargetWindow.launch(
                "escorIA Edit " + marker,
                "EDIT",
                "Prefix " + editTarget + " suffix",
                7,
                editTarget.length());
             var swingFocusFrame = SwingPasswordFrame.show("escorIA Swing Focus " + marker, "swing-secret-" + marker)) {

            var editOrigin = new DesktopSelection.Origin(
                editWindow.hwnd(),
                editWindow.pid(),
                editWindow.title(),
                "powershell.exe"
            );

            // Direct recovery from Origin succeeds even while the Swing window is foreground/focused.
            DesktopSelection.Selection direct = selection.fromOrigin(editOrigin).orElseThrow(
                () -> new AssertionError("Expected fromOrigin to recover Win32 Edit selection")
            );
            assertEquals(editTarget, direct.text());
            assertEquals(editWindow.hwnd(), direct.origin().windowHandle());
            assertEquals(editWindow.pid(), direct.origin().processId());
            assertTrue(direct.origin().processName().toLowerCase(Locale.ROOT).contains("powershell"));

            // Focus-independent recovery skipping the test JVM PID recovers the Win32 Edit selection.
            DesktopSelection.Selection recovered = selection.recoverSelection(ProcessHandle.current().pid())
                .orElseThrow(() -> new AssertionError("Expected recoverSelection to recover unfocused Win32 Edit"));
            assertEquals(editTarget, recovered.text());
            assertEquals(editWindow.hwnd(), recovered.origin().windowHandle());

            // currentOrigin() reports a live foreground window with valid handle/PID.
            Optional<DesktopSelection.Origin> current = selection.currentOrigin();
            assertTrue(current.isPresent());
            assertTrue(current.get().windowHandle() != 0L);
            assertTrue(current.get().processId() > 0L);

            // Swing JPasswordField must never leak its selected secret, even via real HWND fromOrigin.
            long swingHwnd = WindowsAppWindows.visibleWindows().stream()
                .filter(c -> c.window().processId() == ProcessHandle.current().pid()
                    && swingFocusFrame.title().equals(c.window().title()))
                .mapToLong(WindowsAppWindows::handleValue)
                .findFirst()
                .orElse(0L);
            assertTrue(swingHwnd != 0L, "Expected visible HWND for Swing JPasswordField frame");
            var swingOrigin = new DesktopSelection.Origin(
                swingHwnd,
                ProcessHandle.current().pid(),
                swingFocusFrame.title(),
                ""
            );
            assertEquals(Optional.empty(), selection.fromOrigin(swingOrigin));
            Optional<DesktopSelection.Selection> foregroundAttempt = selection.recoverSelection();
            foregroundAttempt.ifPresent(found -> assertFalse(found.text().contains("swing-secret-" + marker)));
        }

        // 2. RichEdit control (RichTextBox) recovery across focus change.
        try (var richWindow = WinFormsTargetWindow.launch(
                "escorIA RichEdit " + marker,
                "RICHEDIT",
                "Header " + richTarget + " footer",
                7,
                richTarget.length());
             var swingFocusFrame = SwingPasswordFrame.show("escorIA Focus Guard " + marker, "swing-secret-" + marker)) {

            var richOrigin = new DesktopSelection.Origin(
                richWindow.hwnd(),
                richWindow.pid(),
                richWindow.title(),
                "powershell.exe"
            );

            DesktopSelection.Selection directRich = selection.fromOrigin(richOrigin).orElseThrow(
                () -> new AssertionError("Expected fromOrigin to recover RichEdit selection")
            );
            assertEquals(richTarget, directRich.text());

            DesktopSelection.Selection recoveredRich = selection.recoverSelection(ProcessHandle.current().pid())
                .orElseThrow(() -> new AssertionError("Expected recoverSelection to recover unfocused RichEdit"));
            assertEquals(richTarget, recoveredRich.text());
            assertEquals(richWindow.hwnd(), recoveredRich.origin().windowHandle());
        }

        // 3. Native Win32 password control (ES_PASSWORD / UseSystemPasswordChar) must NEVER be read.
        try (var pwdWindow = WinFormsTargetWindow.launch(
                "escorIA Password " + marker,
                "PASSWORD",
                "native-secret-" + marker,
                0,
                ("native-secret-" + marker).length())) {

            var pwdOrigin = new DesktopSelection.Origin(
                pwdWindow.hwnd(),
                pwdWindow.pid(),
                pwdWindow.title(),
                "powershell.exe"
            );
            assertEquals(Optional.empty(), selection.fromOrigin(pwdOrigin));

            Optional<DesktopSelection.Selection> recovered = selection.recoverSelection(ProcessHandle.current().pid());
            recovered.ifPresent(found -> {
                assertNotEquals(pwdWindow.hwnd(), found.origin().windowHandle());
                assertFalse(found.text().contains("native-secret-" + marker));
            });
        }
    }

    private static void assumeInteractiveWindows() {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "Requires non-headless desktop");
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        Assumptions.assumeTrue(os.contains("win"), "Requires Windows");
        Assumptions.assumeTrue(DesktopSelection.system().isPresent(), "Requires DesktopSelection.system()");
    }

    private static String readClipboardStringOrNull() {
        try {
            var clipboard = Toolkit.getDefaultToolkit().getSystemClipboard();
            if (clipboard.isDataFlavorAvailable(DataFlavor.stringFlavor)) {
                return (String) clipboard.getData(DataFlavor.stringFlavor);
            }
        } catch (Exception ignored) {
            // Non-text or busy clipboard; leave untouched.
        }
        return null;
    }

    private static final class WinFormsTargetWindow implements AutoCloseable {
        private final Process process;
        private final BufferedWriter stdin;
        private final long hwnd;
        private final long pid;
        private final String title;

        private WinFormsTargetWindow(Process process, BufferedWriter stdin, long hwnd, long pid, String title) {
            this.process = process;
            this.stdin = stdin;
            this.hwnd = hwnd;
            this.pid = pid;
            this.title = title;
        }

        static WinFormsTargetWindow launch(String title, String kind, String text, int selStart, int selLength)
            throws IOException, InterruptedException {
            String windows = System.getenv("SystemRoot");
            Path powershell = Path.of(windows, "System32", "WindowsPowerShell", "v1.0", "powershell.exe");

            String script = """
                $ErrorActionPreference = 'Stop'
                Add-Type -AssemblyName System.Windows.Forms
                Add-Type -AssemblyName System.Drawing
                [System.Windows.Forms.Application]::EnableVisualStyles()

                $form = New-Object System.Windows.Forms.Form
                $form.Text = '%s'
                $form.Width = 420
                $form.Height = 160
                $form.StartPosition = 'Manual'
                $form.Location = New-Object System.Drawing.Point(80, 80)

                if ('%s' -eq 'RICHEDIT') {
                    $box = New-Object System.Windows.Forms.RichTextBox
                } else {
                    $box = New-Object System.Windows.Forms.TextBox
                    if ('%s' -eq 'PASSWORD') {
                        $box.UseSystemPasswordChar = $true
                    } else {
                        $box.Multiline = $true
                    }
                }
                $box.Dock = 'Fill'
                $box.HideSelection = $false
                $box.Text = '%s'
                $form.Controls.Add($box)

                $form.Add_Shown({
                    $form.Activate()
                    $box.Focus() | Out-Null
                    $box.SelectionStart = %d
                    $box.SelectionLength = %d
                    [Console]::Out.WriteLine("READY $($form.Handle.ToInt64())")
                    [Console]::Out.Flush()
                })

                $reader = [System.Threading.Tasks.Task]::Run([Action]{
                    try {
                        while ($null -ne ($line = [Console]::In.ReadLine())) {
                            if ($line -eq 'EXIT') {
                                if (-not $form.IsDisposed) {
                                    $form.BeginInvoke([Action]{ $form.Close() }) | Out-Null
                                }
                                break
                            }
                        }
                    } catch {}
                })

                [System.Windows.Forms.Application]::Run($form)
                """.formatted(
                escapePs(title),
                kind,
                kind,
                escapePs(text),
                selStart,
                selLength
            );

            String encoded = Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
            Process process = new ProcessBuilder(
                powershell.toString(),
                "-NoLogo", "-NoProfile", "-NonInteractive", "-STA",
                "-EncodedCommand", encoded
            )
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start();

            var stdin = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
            var stdout = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));

            try {
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                while (System.nanoTime() < deadline) {
                    if (stdout.ready()) {
                        String line = stdout.readLine();
                        if (line != null && line.startsWith("READY ")) {
                            long hwnd = Long.parseLong(line.substring(6).trim());
                            return new WinFormsTargetWindow(process, stdin, hwnd, process.pid(), title);
                        }
                    }
                    if (!process.isAlive()) {
                        throw new IOException("WinForms helper exited prematurely with " + process.exitValue());
                    }
                    Thread.sleep(25);
                }
                throw new IOException("Timed out waiting for WinForms target window");
            } catch (Exception failure) {
                process.destroyForcibly();
                throw failure;
            }
        }

        long hwnd() {
            return hwnd;
        }

        long pid() {
            return pid;
        }

        String title() {
            return title;
        }

        @Override
        public void close() {
            try {
                stdin.write("EXIT");
                stdin.newLine();
                stdin.flush();
                if (!process.waitFor(2, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                }
            } catch (Exception ignored) {
                process.destroyForcibly();
            } finally {
                if (process.isAlive()) {
                    process.destroyForcibly();
                }
            }
        }

        private static String escapePs(String value) {
            return value.replace("'", "''");
        }
    }

    private static final class SwingPasswordFrame implements AutoCloseable {
        private final JFrame frame;
        private final String title;

        private SwingPasswordFrame(JFrame frame, String title) {
            this.frame = frame;
            this.title = title;
        }

        static SwingPasswordFrame show(String title, String secret) throws Exception {
            var holder = new JFrame[1];
            SwingUtilities.invokeAndWait(() -> {
                var frame = new JFrame(title);
                var pwd = new JPasswordField(secret);
                pwd.selectAll();
                frame.add(pwd);
                frame.setSize(320, 120);
                frame.setLocation(540, 80);
                frame.setVisible(true);
                frame.toFront();
                pwd.requestFocusInWindow();
                holder[0] = frame;
            });
            return new SwingPasswordFrame(holder[0], title);
        }

        String title() {
            return title;
        }

        @Override
        public void close() throws Exception {
            SwingUtilities.invokeAndWait(() -> {
                frame.setVisible(false);
                frame.dispose();
            });
        }
    }
}
