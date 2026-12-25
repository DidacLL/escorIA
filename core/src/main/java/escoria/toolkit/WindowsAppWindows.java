package escoria.toolkit;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;

/** Window enumeration, bounded responsiveness checks and normal Win32 activation. */
final class WindowsAppWindows {

    record Candidate(MemorySegment handle, int threadId, DesktopApplications.Window window) {}

    private static final int TITLE_CAPACITY = 2048;
    private static final int SW_RESTORE = 9;
    private static final int DWMWA_CLOAKED = 14;
    private static final int WM_NULL = 0;
    private static final int SMTO_BLOCK = 0x0001;
    private static final int SMTO_ABORTIFHUNG = 0x0002;
    private static final int SMTO_ERRORONEXIT = 0x0020;

    private static final Linker LINKER = Linker.nativeLinker();
    private static final SymbolLookup USER32 = SymbolLookup.libraryLookup("user32.dll", Arena.global());
    private static final FunctionDescriptor ENUM_CALLBACK = FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS);
    private static final MethodHandle COLLECT = collector();
    private static final MethodHandle ENUM_WINDOWS = bind("EnumWindows", JAVA_INT, ADDRESS, ADDRESS);
    private static final MethodHandle VISIBLE = bind("IsWindowVisible", JAVA_INT, ADDRESS);
    private static final MethodHandle ENABLED = bind("IsWindowEnabled", JAVA_INT, ADDRESS);
    private static final MethodHandle MINIMIZED = bind("IsIconic", JAVA_INT, ADDRESS);
    private static final MethodHandle TITLE = bind("GetWindowTextW", JAVA_INT, ADDRESS, ADDRESS, JAVA_INT);
    private static final MethodHandle OWNER = bind("GetWindowThreadProcessId", JAVA_INT, ADDRESS, ADDRESS);
    private static final MethodHandle SEND_TIMEOUT =
        bind("SendMessageTimeoutW", ADDRESS, ADDRESS, JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, JAVA_INT, ADDRESS);
    private static final MethodHandle RESTORE = bind("ShowWindowAsync", JAVA_INT, ADDRESS, JAVA_INT);
    private static final MethodHandle ACTIVATE = bind("SetForegroundWindow", JAVA_INT, ADDRESS);
    private static final MethodHandle FOREGROUND = bind("GetForegroundWindow", ADDRESS);
    private static final MethodHandle WINDOW_ATTRIBUTE = LINKER.downcallHandle(
        SymbolLookup.libraryLookup("dwmapi.dll", Arena.global()).find("DwmGetWindowAttribute").orElseThrow(),
        FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT));

    private WindowsAppWindows() {}

    static List<Candidate> visibleWindows() throws IOException {
        var handles = new ArrayList<MemorySegment>();
        var candidates = new ArrayList<Candidate>();
        try (var arena = Arena.ofConfined()) {
            var callback = LINKER.upcallStub(COLLECT.bindTo(handles), ENUM_CALLBACK, arena);
            if ((int) ENUM_WINDOWS.invokeExact(callback, MemorySegment.NULL) == 0) {
                throw new IOException("Windows could not enumerate desktop windows.");
            }
            var owner = arena.allocate(JAVA_INT);
            var cloaked = arena.allocate(JAVA_INT);
            var title = arena.allocate(TITLE_CAPACITY * 2L, 2);
            for (var handle : handles) {
                if ((int) VISIBLE.invokeExact(handle) == 0) continue;
                int attribute = (int) WINDOW_ATTRIBUTE.invokeExact(handle, DWMWA_CLOAKED, cloaked, Integer.BYTES);
                if (attribute == 0 && cloaked.get(JAVA_INT, 0) != 0) continue;
                int thread = (int) OWNER.invokeExact(handle, owner);
                if (thread == 0) continue;
                int length = (int) TITLE.invokeExact(handle, title, TITLE_CAPACITY);
                if (length == 0) continue;
                var text = title.asSlice(0, length * 2L).toArray(JAVA_BYTE);
                var window = new DesktopApplications.Window(new String(text, StandardCharsets.UTF_16LE),
                    Integer.toUnsignedLong(owner.get(JAVA_INT, 0)));
                candidates.add(new Candidate(handle, thread, window));
            }
        } catch (RuntimeException | Error | IOException failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IOException("Could not read Windows desktop windows.", failure);
        }
        return candidates;
    }

    static boolean responsive(Candidate target, int milliseconds) throws IOException {
        try (var arena = Arena.ofConfined()) {
            if (!currentOwner(target, arena) || (int) VISIBLE.invokeExact(target.handle()) == 0
                || (int) ENABLED.invokeExact(target.handle()) == 0) return false;

            // WM_NULL tests dispatch without giving the target an application command.
            var result = (MemorySegment) SEND_TIMEOUT.invokeExact(target.handle(), WM_NULL,
                MemorySegment.NULL, MemorySegment.NULL, SMTO_BLOCK | SMTO_ABORTIFHUNG | SMTO_ERRORONEXIT,
                milliseconds, arena.allocate(ADDRESS));
            return !result.equals(MemorySegment.NULL);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IOException("Could not check Windows window readiness.", failure);
        }
    }

    static boolean minimized(Candidate target) throws IOException {
        try {
            return (int) MINIMIZED.invokeExact(target.handle()) != 0;
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IOException("Could not read the Windows window show state.", failure);
        }
    }

    static void requestFocus(Candidate target, boolean minimized) throws IOException {
        try (var arena = Arena.ofConfined()) {
            if (!currentOwner(target, arena)) return;
            if (minimized) {
                int ignored = (int) RESTORE.invokeExact(target.handle(), SW_RESTORE);
            } else {
                // The system can deny activation. The caller observes the actual foreground window.
                int ignored = (int) ACTIVATE.invokeExact(target.handle());
            }
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IOException("Could not request Windows window activation.", failure);
        }
    }

    static boolean foreground(Candidate target) throws IOException {
        try (var arena = Arena.ofConfined()) {
            var foreground = (MemorySegment) FOREGROUND.invokeExact();
            return foreground.equals(target.handle()) && currentOwner(target, arena);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IOException("Could not verify the Windows foreground window.", failure);
        }
    }

    private static boolean currentOwner(Candidate target, Arena arena) throws Throwable {
        var owner = arena.allocate(JAVA_INT);
        int thread = (int) OWNER.invokeExact(target.handle(), owner);
        return thread == target.threadId()
            && Integer.toUnsignedLong(owner.get(JAVA_INT, 0)) == target.window().processId();
    }

    private static MethodHandle bind(String name, MemoryLayout result,
                                     MemoryLayout... parameters) {
        return LINKER.downcallHandle(USER32.find(name).orElseThrow(), FunctionDescriptor.of(result, parameters));
    }

    private static MethodHandle collector() {
        try {
            return MethodHandles.lookup().findStatic(WindowsAppWindows.class, "collect",
                MethodType.methodType(int.class, List.class, MemorySegment.class, MemorySegment.class));
        } catch (ReflectiveOperationException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    private static int collect(List<MemorySegment> handles, MemorySegment handle, MemorySegment ignored) {
        handles.add(handle);
        return 1;
    }
}
