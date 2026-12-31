package escoria.toolkit;

import java.awt.AWTException;
import java.awt.Point;
import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.OptionalLong;
import java.util.concurrent.CancellationException;

/** Win32 implementation of the Toolkit's shared desktop contracts. */
final class WindowsDesktop implements MouseButtons, ForegroundApplication {

    static final WindowsDesktop INSTANCE = new WindowsDesktop();

    private WindowsDesktop() {}

    static boolean isSupported() {
        return System.getProperty("os.name", "").startsWith("Windows");
    }

    /** The Windows PowerShell host required by the .NET UI Automation and Start menu APIs. */
    static Path powerShellExecutable() throws IOException {
        String systemRoot = System.getenv("SystemRoot");
        if (systemRoot == null || systemRoot.isBlank()) {
            throw new IOException("Windows SystemRoot is unavailable.");
        }
        Path executable = Path.of(systemRoot, "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
        if (!Files.isRegularFile(executable)) {
            throw new IOException("Windows PowerShell is unavailable at " + executable + ".");
        }
        return executable;
    }

    @Override
    public boolean isDown(Button button) {
        int virtualKey = switch (button) {
            case LEFT -> 0x01;
            case RIGHT -> 0x02;
            case MIDDLE -> 0x04;
            case X1 -> 0x05;
            case X2 -> 0x06;
        };
        try {
            return (short) User32.GET_ASYNC_KEY_STATE.invokeExact(virtualKey) < 0;
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("Could not read Windows mouse button state.", failure);
        }
    }

    @Override
    public OptionalLong processId() {
        try (var arena = Arena.ofConfined()) {
            var window = (MemorySegment) User32.GET_FOREGROUND_WINDOW.invokeExact();
            if (window.equals(MemorySegment.NULL)) {
                return OptionalLong.empty();
            }

            var processId = arena.allocate(ValueLayout.JAVA_INT);
            int thread = (int) User32.GET_WINDOW_THREAD_PROCESS_ID.invokeExact(window, processId);
            var current = (MemorySegment) User32.GET_FOREGROUND_WINDOW.invokeExact();
            if (thread == 0 || !window.equals(current)) {
                return OptionalLong.empty();
            }

            int pid = processId.get(ValueLayout.JAVA_INT, 0);
            return pid == 0 ? OptionalLong.empty() : OptionalLong.of(Integer.toUnsignedLong(pid));
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("Could not read the Windows foreground process.", failure);
        }
    }

    /** UI Automation consumes physical desktop coordinates, including on scaled displays. */
    Point physicalPointer() throws IOException {
        try (var arena = Arena.ofConfined()) {
            var point = arena.allocate(2L * Integer.BYTES, Integer.BYTES);
            if ((int) User32.GET_PHYSICAL_CURSOR_POS.invokeExact(point) == 0) {
                throw new IOException("Could not read the Windows physical pointer position.");
            }
            return new Point(point.getAtIndex(ValueLayout.JAVA_INT, 0), point.getAtIndex(ValueLayout.JAVA_INT, 1));
        } catch (IOException | RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IOException("Could not read the Windows physical pointer position.", failure);
        }
    }

    static final int INPUT_KEYBOARD = 1;
    static final int KEYEVENTF_KEYUP = 0x0002;
    static final int KEYEVENTF_UNICODE = 0x0004;
    static final short VK_TAB = 0x09;
    static final short VK_RETURN = 0x0D;
    static final MemoryLayout INPUT_LAYOUT = createInputLayout();
    static final long INPUT_PAYLOAD_OFFSET =
        INPUT_LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement("payload"));

    /** Validates that text contains only printable characters, tabs, newlines, and valid UTF-16 pairs. */
    static void validateText(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (i + 1 >= text.length() || !Character.isLowSurrogate(text.charAt(i + 1))) {
                    throw new IllegalArgumentException(
                        "Unpaired high surrogate in text to type: U+" + String.format("%04X", (int) c));
                }
                i++;
            } else if (Character.isLowSurrogate(c)) {
                throw new IllegalArgumentException(
                    "Unpaired low surrogate in text to type: U+" + String.format("%04X", (int) c));
            } else if (Character.isISOControl(c) && c != '\n' && c != '\r' && c != '\t') {
                throw new IllegalArgumentException(
                    "Unsupported control character for text typing: U+" + String.format("%04X", (int) c));
            }
        }
    }

    /** Sends Unicode keyboard events without translating text through the active keyboard layout. */
    void typeText(String text) throws AWTException {
        validateText(text);
        if (Thread.currentThread().isInterrupted()) {
            throw new CancellationException("Desktop typing interrupted.");
        }
        int count = Math.multiplyExact(text.length(), 2);
        if (count == 0) return;
        try (var arena = Arena.ofConfined()) {
            var inputs = encodeTextInputs(arena, text);
            long stride = INPUT_LAYOUT.byteSize();
            int sent = (int) User32.SEND_INPUT.invokeExact(count, inputs, (int) stride);
            if (sent != count) {
                // Complete a partially accepted press/release pair before reporting failure.
                if (sent > 0 && sent < count && (sent & 1) != 0) {
                    var release = inputs.asSlice(sent * stride, stride);
                    int ignored = (int) User32.SEND_INPUT.invokeExact(1, release, (int) stride);
                }
                throw new AWTException("Windows accepted " + sent + " of " + count + " keyboard events.");
            }
        } catch (AWTException | RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            var exception = new AWTException("Could not send Windows text input.");
            exception.initCause(failure);
            throw exception;
        }
    }

    static MemorySegment encodeTextInputs(Arena arena, String text) {
        validateText(text);
        int count = Math.multiplyExact(text.length(), 2);
        var inputs = arena.allocate(INPUT_LAYOUT, count);
        long stride = INPUT_LAYOUT.byteSize();
        for (int i = 0; i < text.length(); i++) {
            char character = text.charAt(i);
            // Enter and Tab retain their ordinary key behaviour; other text uses UTF-16 input.
            short virtualKey = switch (character) {
                case '\n', '\r' -> VK_RETURN;
                case '\t' -> VK_TAB;
                default -> 0;
            };
            short scan = virtualKey == 0 ? (short) character : 0;
            int flags = virtualKey == 0 ? KEYEVENTF_UNICODE : 0;
            setKeyInput(inputs.asSlice(i * 2L * stride, stride), virtualKey, scan, flags);
            setKeyInput(inputs.asSlice((i * 2L + 1) * stride, stride), virtualKey, scan,
                flags | KEYEVENTF_KEYUP);
        }
        return inputs;
    }

    private static void setKeyInput(MemorySegment input, short key, short scan, int flags) {
        input.set(ValueLayout.JAVA_INT, 0, INPUT_KEYBOARD);
        long offset = INPUT_PAYLOAD_OFFSET;
        input.set(ValueLayout.JAVA_SHORT, offset, key);
        input.set(ValueLayout.JAVA_SHORT, offset + Short.BYTES, scan);
        input.set(ValueLayout.JAVA_INT, offset + 2L * Short.BYTES, flags);
    }

    private static MemoryLayout createInputLayout() {
        // Win32 INPUT is a DWORD followed by an aligned union of mouse and keyboard events.
        if (ValueLayout.ADDRESS.byteSize() == 8) {
            var keyboard = MemoryLayout.structLayout(
                ValueLayout.JAVA_SHORT, ValueLayout.JAVA_SHORT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT,
                MemoryLayout.paddingLayout(4), ValueLayout.ADDRESS);
            var mouse = MemoryLayout.structLayout(
                ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT,
                ValueLayout.JAVA_INT, MemoryLayout.paddingLayout(4), ValueLayout.ADDRESS);
            return MemoryLayout.structLayout(
                ValueLayout.JAVA_INT, MemoryLayout.paddingLayout(4),
                MemoryLayout.unionLayout(keyboard, mouse).withName("payload"));
        }
        var keyboard = MemoryLayout.structLayout(
            ValueLayout.JAVA_SHORT, ValueLayout.JAVA_SHORT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT,
            ValueLayout.ADDRESS);
        var mouse = MemoryLayout.structLayout(
            ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT,
            ValueLayout.JAVA_INT, ValueLayout.ADDRESS);
        return MemoryLayout.structLayout(
            ValueLayout.JAVA_INT,
            MemoryLayout.unionLayout(keyboard, mouse).withName("payload"));
    }

    private static final class User32 {
        private static final SymbolLookup LIBRARY = SymbolLookup.libraryLookup("user32.dll", Arena.global());
        private static final Linker LINKER = Linker.nativeLinker();
        private static final MethodHandle SEND_INPUT = bind("SendInput",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
        private static final MethodHandle GET_ASYNC_KEY_STATE = bind("GetAsyncKeyState",
            FunctionDescriptor.of(ValueLayout.JAVA_SHORT, ValueLayout.JAVA_INT));
        private static final MethodHandle GET_PHYSICAL_CURSOR_POS = bind("GetPhysicalCursorPos",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
        private static final MethodHandle GET_FOREGROUND_WINDOW = bind("GetForegroundWindow",
            FunctionDescriptor.of(ValueLayout.ADDRESS));
        private static final MethodHandle GET_WINDOW_THREAD_PROCESS_ID = bind("GetWindowThreadProcessId",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));

        private static MethodHandle bind(String name, FunctionDescriptor descriptor) {
            return LINKER.downcallHandle(LIBRARY.find(name).orElseThrow(), descriptor);
        }
    }
}
