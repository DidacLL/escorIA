package escoria.toolkit;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.util.OptionalLong;

/** Win32 implementation of the Toolkit's shared desktop contracts. */
final class WindowsDesktop implements MouseButtons, ForegroundApplication {

    static final WindowsDesktop INSTANCE = new WindowsDesktop();

    private WindowsDesktop() {}

    static boolean isSupported() {
        return System.getProperty("os.name", "").startsWith("Windows");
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

    private static final class User32 {
        private static final SymbolLookup LIBRARY = SymbolLookup.libraryLookup("user32.dll", Arena.global());
        private static final Linker LINKER = Linker.nativeLinker();
        private static final MethodHandle GET_ASYNC_KEY_STATE = bind("GetAsyncKeyState",
            FunctionDescriptor.of(ValueLayout.JAVA_SHORT, ValueLayout.JAVA_INT));
        private static final MethodHandle GET_FOREGROUND_WINDOW = bind("GetForegroundWindow",
            FunctionDescriptor.of(ValueLayout.ADDRESS));
        private static final MethodHandle GET_WINDOW_THREAD_PROCESS_ID = bind("GetWindowThreadProcessId",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));

        private static MethodHandle bind(String name, FunctionDescriptor descriptor) {
            return LINKER.downcallHandle(LIBRARY.find(name).orElseThrow(), descriptor);
        }
    }
}
