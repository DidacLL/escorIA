package escoria.toolkit;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.VarHandle;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;
import static java.lang.foreign.ValueLayout.JAVA_SHORT;

/**
 * Layout-independent Unicode text input on Windows via Win32 {@code SendInput(KEYEVENTF_UNICODE)}.
 *
 * <p>Avoids AWT {@code Robot.keyPress} failures on shifted punctuation ({@code @}, {@code :},
 * {@code /}) and non-US keyboard layouts (accents, dead keys).
 */
final class WindowsKeyboard {

    private static final int INPUT_KEYBOARD = 1;
    private static final int KEYEVENTF_KEYUP = 0x0002;
    private static final int KEYEVENTF_UNICODE = 0x0004;
    private static final short VK_TAB = 0x09;
    private static final short VK_RETURN = 0x0D;

    // Win64 INPUT struct (40 bytes): DWORD type + 4B pad + 32B union (MOUSEINPUT=32B, KEYBDINPUT=24B + 8B tail pad).
    private static final StructLayout INPUT_LAYOUT = MemoryLayout.structLayout(
        JAVA_INT.withName("type"),
        MemoryLayout.paddingLayout(4),
        JAVA_SHORT.withName("wVk"),
        JAVA_SHORT.withName("wScan"),
        JAVA_INT.withName("dwFlags"),
        JAVA_INT.withName("time"),
        MemoryLayout.paddingLayout(4),
        JAVA_LONG.withName("dwExtraInfo"),
        MemoryLayout.paddingLayout(8)
    );
    private static final long STRIDE = INPUT_LAYOUT.byteSize();

    private static final VarHandle TYPE = INPUT_LAYOUT.varHandle(MemoryLayout.PathElement.groupElement("type"));
    private static final VarHandle WVK = INPUT_LAYOUT.varHandle(MemoryLayout.PathElement.groupElement("wVk"));
    private static final VarHandle WSCAN = INPUT_LAYOUT.varHandle(MemoryLayout.PathElement.groupElement("wScan"));
    private static final VarHandle FLAGS = INPUT_LAYOUT.varHandle(MemoryLayout.PathElement.groupElement("dwFlags"));

    private static final Linker LINKER = Linker.nativeLinker();
    private static final MethodHandle SEND_INPUT = LINKER.downcallHandle(
        SymbolLookup.libraryLookup("user32.dll", Arena.global()).find("SendInput").orElseThrow(),
        FunctionDescriptor.of(JAVA_INT, JAVA_INT, ADDRESS, JAVA_INT)
    );

    private WindowsKeyboard() {}

    static long inputStructSize() {
        return STRIDE;
    }

    /** Sends every UTF-16 code unit in {@code text} as Unicode key events in a single Win32 {@code SendInput} batch. */
    static void typeText(String text) {
        if (text.isEmpty()) {
            return;
        }
        int eventCount = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) != '\r') {
                eventCount += 2;
            }
        }
        if (eventCount == 0) {
            return;
        }

        try (var arena = Arena.ofConfined()) {
            MemorySegment buffer = arena.allocate(STRIDE * eventCount, INPUT_LAYOUT.byteAlignment());
            int index = 0;
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (c == '\r') {
                    continue;
                }
                if (c == '\n') {
                    writeKey(buffer, index++, VK_RETURN, (short) 0, 0);
                    writeKey(buffer, index++, VK_RETURN, (short) 0, KEYEVENTF_KEYUP);
                } else if (c == '\t') {
                    writeKey(buffer, index++, VK_TAB, (short) 0, 0);
                    writeKey(buffer, index++, VK_TAB, (short) 0, KEYEVENTF_KEYUP);
                } else {
                    writeKey(buffer, index++, (short) 0, (short) c, KEYEVENTF_UNICODE);
                    writeKey(buffer, index++, (short) 0, (short) c, KEYEVENTF_UNICODE | KEYEVENTF_KEYUP);
                }
            }
            int sent = (int) SEND_INPUT.invokeExact(eventCount, buffer, (int) STRIDE);
            if (sent != eventCount) {
                throw new IllegalStateException("Windows SendInput delivered " + sent + " of " + eventCount + " events.");
            }
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("Windows SendInput failed.", failure);
        }
    }

    private static void writeKey(MemorySegment buffer, int index, short vk, short scan, int flags) {
        long offset = index * STRIDE;
        TYPE.set(buffer, offset, INPUT_KEYBOARD);
        WVK.set(buffer, offset, vk);
        WSCAN.set(buffer, offset, scan);
        FLAGS.set(buffer, offset, flags);
    }
}
