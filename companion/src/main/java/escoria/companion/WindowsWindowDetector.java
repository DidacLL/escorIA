package escoria.companion;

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
import java.util.Locale;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;

/**
 * Windows (Win32 + DWM) implementation of {@link WindowDetector} using Java 25 Panama FFM.
 */
final class WindowsWindowDetector implements WindowDetector {
    private static final Logger LOG = Logger.getLogger(WindowsWindowDetector.class.getName());

    static boolean isSupported() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    @Override
    public Optional<WindowAssociation.CursorTarget> windowAtCursor(long excludedProcessId) {
        if (!isSupported()) {
            return Optional.empty();
        }
        try {
            return Win32.findWindowAtCursor(excludedProcessId);
        } catch (Throwable failure) {
            if (failure instanceof Error error && !(error instanceof LinkageError)) throw error;
            LOG.log(Level.WARNING, "Cannot inspect desktop window", failure);
            return Optional.empty();
        }
    }

    @Override public Optional<WindowAssociation> refresh(WindowAssociation previous) {
        try {
            return Win32.refresh(previous);
        } catch (Throwable failure) {
            if (failure instanceof Error error && !(error instanceof LinkageError)) throw error;
            LOG.log(Level.FINE, "Cannot refresh associated window", failure);
            return Optional.empty();
        }
    }

    /** Lazy Win32 FFM bindings so class loading stays safe on non-Windows platforms. */
    private static final class Win32 {
        private static final int TITLE_CAPACITY = 1024;
        private static final int DWMWA_CLOAKED = 14;
        private static final int DWMWA_EXTENDED_FRAME_BOUNDS = 9;

        private static final MemoryLayout RECT_LAYOUT = MemoryLayout.structLayout(
            JAVA_INT.withName("left"),
            JAVA_INT.withName("top"),
            JAVA_INT.withName("right"),
            JAVA_INT.withName("bottom")
        );
        private static final long RECT_LEFT =
            RECT_LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement("left"));
        private static final long RECT_TOP =
            RECT_LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement("top"));
        private static final long RECT_RIGHT =
            RECT_LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement("right"));
        private static final long RECT_BOTTOM =
            RECT_LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement("bottom"));

        private static final Linker LINKER = Linker.nativeLinker();
        private static final SymbolLookup USER32 =
            SymbolLookup.libraryLookup("user32.dll", Arena.global());
        private static final FunctionDescriptor ENUM_CALLBACK =
            FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS);
        private static final MethodHandle COLLECT = collector();
        private static final MethodHandle ENUM_WINDOWS =
            bind("EnumWindows", JAVA_INT, ADDRESS, ADDRESS);
        private static final MethodHandle IS_WINDOW_VISIBLE =
            bind("IsWindowVisible", JAVA_INT, ADDRESS);
        private static final MethodHandle IS_ICONIC =
            bind("IsIconic", JAVA_INT, ADDRESS);
        private static final MethodHandle GET_CURSOR_POS = bind("GetCursorPos", JAVA_INT, ADDRESS);
        private static final MethodHandle GET_WINDOW_RECT =
            bind("GetWindowRect", JAVA_INT, ADDRESS, ADDRESS);
        private static final MethodHandle GET_WINDOW_THREAD_PROCESS_ID =
            bind("GetWindowThreadProcessId", JAVA_INT, ADDRESS, ADDRESS);
        private static final MethodHandle GET_WINDOW_TEXT_W =
            bind("GetWindowTextW", JAVA_INT, ADDRESS, ADDRESS, JAVA_INT);
        private static final MethodHandle DWM_GET_WINDOW_ATTRIBUTE = bindDwmAttribute();

        static Optional<WindowAssociation.CursorTarget> findWindowAtCursor(long excludedProcessId) throws Throwable {
            try (var arena = Arena.ofConfined()) {
                var point = arena.allocate(JAVA_INT, 2);
                if ((int) GET_CURSOR_POS.invokeExact(point) == 0) {
                    return Optional.empty();
                }
                int screenX = point.getAtIndex(JAVA_INT, 0);
                int screenY = point.getAtIndex(JAVA_INT, 1);
                var handles = new ArrayList<MemorySegment>();
                var callback = LINKER.upcallStub(COLLECT.bindTo(handles), ENUM_CALLBACK, arena);
                if ((int) ENUM_WINDOWS.invokeExact(callback, MemorySegment.NULL) == 0) {
                    return Optional.empty();
                }

                var ownerPid = arena.allocate(JAVA_INT);
                var cloaked = arena.allocate(JAVA_INT);
                var rect = arena.allocate(RECT_LAYOUT);
                var titleBuffer = arena.allocate(TITLE_CAPACITY * 2L, 2);

                for (var handle : handles) {
                    if ((int) IS_WINDOW_VISIBLE.invokeExact(handle) == 0) {
                        continue;
                    }
                    if ((int) IS_ICONIC.invokeExact(handle) != 0) {
                        continue;
                    }
                    if (isCloaked(handle, cloaked)) {
                        continue;
                    }
                    int threadId = (int) GET_WINDOW_THREAD_PROCESS_ID.invokeExact(handle, ownerPid);
                    if (threadId == 0) {
                        continue;
                    }
                    long pid = Integer.toUnsignedLong(ownerPid.get(JAVA_INT, 0));
                    if (pid == 0 || (excludedProcessId > 0 && pid == excludedProcessId)) {
                        continue;
                    }
                    if (!readFrameBounds(handle, rect)) {
                        continue;
                    }
                    int left = rect.get(JAVA_INT, RECT_LEFT);
                    int top = rect.get(JAVA_INT, RECT_TOP);
                    int right = rect.get(JAVA_INT, RECT_RIGHT);
                    int bottom = rect.get(JAVA_INT, RECT_BOTTOM);
                    if (right <= left || bottom <= top) {
                        continue;
                    }
                    if (screenX < left || screenX >= right || screenY < top || screenY >= bottom) {
                        continue;
                    }

                    var window = readWindow(handle, pid, rect, titleBuffer);
                    if (window.windowTitle().isBlank()) continue;
                    return Optional.of(new WindowAssociation.CursorTarget(window, screenX, screenY));
                }
                return Optional.empty();
            }
        }

        static Optional<WindowAssociation> refresh(WindowAssociation previous) throws Throwable {
            try (var arena = Arena.ofConfined()) {
                var handle = MemorySegment.ofAddress(previous.windowHandle());
                var pid = arena.allocate(JAVA_INT);
                if ((int) GET_WINDOW_THREAD_PROCESS_ID.invokeExact(handle, pid) == 0
                        || Integer.toUnsignedLong(pid.get(JAVA_INT, 0)) != previous.processId()) {
                    return Optional.empty();
                }
                var rect = arena.allocate(RECT_LAYOUT);
                if (!readFrameBounds(handle, rect)) return Optional.empty();
                var titleBuffer = arena.allocate(TITLE_CAPACITY * 2L, 2);
                return Optional.of(readWindow(handle, previous.processId(), rect, titleBuffer));
            }
        }

        private static WindowAssociation readWindow(MemorySegment handle, long pid, MemorySegment rect,
                                                    MemorySegment titleBuffer) throws Throwable {
            int titleLen = (int) GET_WINDOW_TEXT_W.invokeExact(handle, titleBuffer, TITLE_CAPACITY);
            String title = titleLen <= 0 ? "" : new String(titleBuffer.asSlice(0, titleLen * 2L)
                .toArray(JAVA_BYTE), StandardCharsets.UTF_16LE);
            return new WindowAssociation(handle.address(), pid, title, WindowAssociation.resolveProcessName(pid),
                rect.get(JAVA_INT, RECT_LEFT), rect.get(JAVA_INT, RECT_TOP),
                rect.get(JAVA_INT, RECT_RIGHT), rect.get(JAVA_INT, RECT_BOTTOM));
        }

        private static boolean readFrameBounds(MemorySegment handle, MemorySegment rect) throws Throwable {
            if (DWM_GET_WINDOW_ATTRIBUTE != null) {
                int result = (int) DWM_GET_WINDOW_ATTRIBUTE.invokeExact(handle,
                    DWMWA_EXTENDED_FRAME_BOUNDS, rect, Math.toIntExact(RECT_LAYOUT.byteSize()));
                if (result == 0) return true;
            }
            return (int) GET_WINDOW_RECT.invokeExact(handle, rect) != 0;
        }

        private static boolean isCloaked(MemorySegment handle, MemorySegment cloakedOut) throws Throwable {
            if (DWM_GET_WINDOW_ATTRIBUTE == null) {
                return false;
            }
            int hr = (int) DWM_GET_WINDOW_ATTRIBUTE.invokeExact(
                handle,
                DWMWA_CLOAKED,
                cloakedOut,
                Integer.BYTES
            );
            return hr == 0 && cloakedOut.get(JAVA_INT, 0) != 0;
        }

        private static MethodHandle bind(String name, MemoryLayout result, MemoryLayout... parameters) {
            return LINKER.downcallHandle(
                USER32.find(name).orElseThrow(),
                FunctionDescriptor.of(result, parameters)
            );
        }

        private static MethodHandle bindDwmAttribute() {
            try {
                SymbolLookup dwmapi = SymbolLookup.libraryLookup("dwmapi.dll", Arena.global());
                return dwmapi.find("DwmGetWindowAttribute")
                    .map(symbol -> LINKER.downcallHandle(
                        symbol,
                        FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT)
                    ))
                    .orElse(null);
            } catch (Throwable ignored) {
                return null;
            }
        }

        private static MethodHandle collector() {
            try {
                return MethodHandles.lookup().findStatic(
                    Win32.class,
                    "collect",
                    MethodType.methodType(int.class, List.class, MemorySegment.class, MemorySegment.class)
                );
            } catch (ReflectiveOperationException failure) {
                throw new ExceptionInInitializerError(failure);
            }
        }

        @SuppressWarnings("unused")
        private static int collect(List<MemorySegment> handles, MemorySegment handle, MemorySegment ignored) {
            handles.add(handle);
            return 1;
        }
    }
}
