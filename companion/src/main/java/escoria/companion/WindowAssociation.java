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
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;

/**
 * Immutable snapshot of a desktop window currently associated with the Companion.
 *
 * <p>Bounds ({@code left}, {@code top}, {@code right}, {@code bottom}) and {@link #windowAtCursor}
 * coordinates use Win32 screen coordinates. On non-Windows or headless environments, native
 * detection returns {@link Optional#empty()} without failing.
 */
public record WindowAssociation(
    long windowHandle,
    long processId,
    String windowTitle,
    String processName,
    int left,
    int top,
    int right,
    int bottom
) {

    private static final int SHORT_LABEL_MAX_LENGTH = 32;

    public WindowAssociation {
        windowTitle = windowTitle == null ? "" : windowTitle;
        processName = processName == null ? "" : processName;
    }

    /** Returns a compact display label built from the window title, falling back to process name. */
    public String shortLabel() {
        String raw = windowTitle.isBlank() ? processName : windowTitle;
        String trimmed = raw.strip();
        if (trimmed.isEmpty()) {
            return "";
        }
        return trimmed.length() <= SHORT_LABEL_MAX_LENGTH
            ? trimmed
            : trimmed.substring(0, SHORT_LABEL_MAX_LENGTH - 1) + "…";
    }

    /**
     * Returns {@code true} when {@code (screenX, screenY)} lies within {@code thresholdPx} pixels
     * (Euclidean distance) of any of the four window corners.
     */
    public boolean isNearCorner(double screenX, double screenY, double thresholdPx) {
        if (thresholdPx < 0 || !Double.isFinite(thresholdPx)
            || !Double.isFinite(screenX) || !Double.isFinite(screenY)) {
            return false;
        }
        double[] corner = nearestCorner(screenX, screenY);
        double dx = screenX - corner[0];
        double dy = screenY - corner[1];
        return (dx * dx + dy * dy) <= thresholdPx * thresholdPx;
    }

    /** Returns the {@code {x, y}} coordinates of whichever window corner is closest to the point. */
    public double[] nearestCorner(double screenX, double screenY) {
        double cornerX = Math.abs(screenX - left) <= Math.abs(screenX - right) ? left : right;
        double cornerY = Math.abs(screenY - top) <= Math.abs(screenY - bottom) ? top : bottom;
        return new double[] { cornerX, cornerY };
    }

    /** Window under the cursor together with its position in the same native coordinate space. */
    public record CursorTarget(WindowAssociation window, int x, int y) {}

    /**
     * Detects the topmost visible, non-minimized, non-cloaked desktop window under the
     * actual cursor, excluding any window owned by the supplied process. Native cursor and
     * window coordinates are obtained together to avoid mixing JavaFX and Win32 screen origins.
     */
    public static Optional<CursorTarget> windowAtCursor(long excludedProcessId) {
        if (!isWindows() || isHeadless()) {
            return Optional.empty();
        }
        try {
            return Win32.findWindowAtCursor(excludedProcessId);
        } catch (Throwable ignored) {
            return Optional.empty();
        }
    }

    private static boolean isWindows() {
        String os = System.getProperty("os.name", "");
        return os.toLowerCase(Locale.ROOT).contains("win");
    }

    private static boolean isHeadless() {
        return Boolean.getBoolean("java.awt.headless");
    }

    private static String resolveProcessName(long pid) {
        return ProcessHandle.of(pid)
            .flatMap(handle -> handle.info().command())
            .map(WindowAssociation::fileNameOf)
            .orElse("");
    }

    private static String fileNameOf(String command) {
        if (command == null || command.isBlank()) {
            return "";
        }
        try {
            Path fileName = Path.of(command).getFileName();
            return fileName == null ? "" : fileName.toString();
        } catch (InvalidPathException ignored) {
            int slash = Math.max(command.lastIndexOf('\\'), command.lastIndexOf('/'));
            return slash >= 0 && slash + 1 < command.length() ? command.substring(slash + 1) : command;
        }
    }

    /** Lazy Win32 FFM bindings so class loading stays safe on non-Windows platforms. */
    private static final class Win32 {
        private static final int TITLE_CAPACITY = 1024;
        private static final int DWMWA_CLOAKED = 14;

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

        static Optional<CursorTarget> findWindowAtCursor(long excludedProcessId) throws Throwable {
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
                    if ((int) GET_WINDOW_RECT.invokeExact(handle, rect) == 0) {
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

                    int titleLen = (int) GET_WINDOW_TEXT_W.invokeExact(handle, titleBuffer, TITLE_CAPACITY);
                    if (titleLen <= 0) {
                        continue;
                    }
                    String title = new String(
                        titleBuffer.asSlice(0, titleLen * 2L).toArray(JAVA_BYTE),
                        StandardCharsets.UTF_16LE
                    );
                    if (title.isBlank()) {
                        continue;
                    }

                    var window = new WindowAssociation(
                        handle.address(),
                        pid,
                        title,
                        resolveProcessName(pid),
                        left,
                        top,
                        right,
                        bottom
                    );
                    return Optional.of(new CursorTarget(window, screenX, screenY));
                }
                return Optional.empty();
            }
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
