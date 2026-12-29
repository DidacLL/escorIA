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

    record NativeMonitor(int left, int top, int right, int bottom, double scaleX, double scaleY) {
        int width() { return right - left; }
        int height() { return bottom - top; }
    }

    static boolean isSupported() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    @Override
    public Optional<NativePoint> cursorPosition() {
        if (!isSupported()) {
            return Optional.empty();
        }
        try {
            return Win32.cursorPosition();
        } catch (Throwable failure) {
            if (failure instanceof Error error && !(error instanceof LinkageError)) throw error;
            LOG.log(Level.FINE, "Cannot read desktop cursor position", failure);
            return Optional.empty();
        }
    }

    @Override
    public Optional<WindowAssociation.CursorTarget> windowAt(int nativeX, int nativeY, long excludedProcessId) {
        if (!isSupported()) {
            return Optional.empty();
        }
        try {
            return Win32.findWindowAt(nativeX, nativeY, excludedProcessId);
        } catch (Throwable failure) {
            if (failure instanceof Error error && !(error instanceof LinkageError)) throw error;
            LOG.log(Level.WARNING, "Cannot inspect desktop window", failure);
            return Optional.empty();
        }
    }

    @Override
    public Optional<WindowAssociation.CursorTarget> windowAtCursor(long excludedProcessId) {
        return cursorPosition().flatMap(pos -> windowAt(pos.x(), pos.y(), excludedProcessId));
    }

    @Override
    public Optional<WindowAssociation> refresh(WindowAssociation previous) {
        if (!isSupported() || previous == null || previous.windowHandle() == 0L) {
            return Optional.empty();
        }
        try {
            return Win32.refresh(previous);
        } catch (Throwable failure) {
            if (failure instanceof Error error && !(error instanceof LinkageError)) throw error;
            LOG.log(Level.FINE, "Cannot refresh associated window", failure);
            return Optional.empty();
        }
    }

    @Override
    public double snapThresholdNative(double logicalThresholdPx, ScreenGeometry cursorScreen) {
        return logicalThresholdPx * Math.max(cursorScreen.scaleX(), cursorScreen.scaleY());
    }

    @Override
    public LogicalPoint resolveCornerPoint(
        WindowAssociation.CursorTarget drop,
        int cornerNativeX,
        int cornerNativeY,
        double pointerLogicalX,
        double pointerLogicalY,
        ScreenGeometry cursorScreen,
        List<ScreenGeometry> allScreens
    ) {
        // Win32 RECT right/bottom are exclusive; inset by 1px toward the window interior so a corner
        // touching the monitor seam resolves to the window's actual monitor rather than the neighbor.
        WindowAssociation w = drop.window();
        int probeCornerX = cornerNativeX == w.right() && w.right() > w.left() ? cornerNativeX - 1 : cornerNativeX;
        int probeCornerY = cornerNativeY == w.bottom() && w.bottom() > w.top() ? cornerNativeY - 1 : cornerNativeY;
        NativeMonitor cursorMonitor = monitorAt(drop.x(), drop.y()).orElse(null);
        NativeMonitor cornerMonitor = monitorAt(probeCornerX, probeCornerY).orElse(null);
        return resolveCornerWithMonitors(
            pointerLogicalX, pointerLogicalY,
            drop.x(), drop.y(),
            cornerNativeX, cornerNativeY,
            cursorScreen, allScreens,
            cursorMonitor, cornerMonitor
        );
    }

    static LogicalPoint resolveCornerWithMonitors(
        double pointerLogicalX, double pointerLogicalY,
        int cursorNativeX, int cursorNativeY,
        int cornerNativeX, int cornerNativeY,
        ScreenGeometry cursorScreen,
        List<ScreenGeometry> allScreens,
        NativeMonitor cursorMonitor,
        NativeMonitor cornerMonitor
    ) {
        if (cursorMonitor != null && cornerMonitor != null) {
            boolean sameMonitor = cursorMonitor.left() == cornerMonitor.left()
                && cursorMonitor.top() == cornerMonitor.top();
            if (sameMonitor) {
                double logicalX = pointerLogicalX + (cornerNativeX - cursorNativeX) / cursorScreen.scaleX();
                double logicalY = pointerLogicalY + (cornerNativeY - cursorNativeY) / cursorScreen.scaleY();
                return new LogicalPoint(logicalX, logicalY, cursorScreen);
            }
            ScreenGeometry matched = matchScreen(cursorScreen, cursorMonitor, cornerMonitor, allScreens);
            if (matched != null) {
                double logicalX = matched.minX() + (cornerNativeX - cornerMonitor.left()) / matched.scaleX();
                double logicalY = matched.minY() + (cornerNativeY - cornerMonitor.top()) / matched.scaleY();
                return new LogicalPoint(logicalX, logicalY, matched);
            }
        }
        // Fallback when native-to-JavaFX monitor correspondence cannot be established uniquely.
        double logicalX = pointerLogicalX + (cornerNativeX - cursorNativeX) / cursorScreen.scaleX();
        double logicalY = pointerLogicalY + (cornerNativeY - cursorNativeY) / cursorScreen.scaleY();
        ScreenGeometry target = findContainingScreen(logicalX, logicalY, allScreens, cursorScreen);
        return new LogicalPoint(logicalX, logicalY, target);
    }

    /**
     * Associates {@code cornerMonitor} with a JavaFX {@link ScreenGeometry} using platform geometry
     * (physical dimensions, effective DPI scale, primary-monitor origin, and relative side to
     * {@code cursorMonitor}). Returns {@code null} when correspondence is ambiguous rather than
     * guessing with weighted scores.
     */
    private static ScreenGeometry matchScreen(
        ScreenGeometry cursorScreen,
        NativeMonitor cursorMonitor,
        NativeMonitor cornerMonitor,
        List<ScreenGeometry> allScreens
    ) {
        if (cornerMonitor == null || allScreens == null || allScreens.isEmpty()) {
            return null;
        }
        boolean cornerIsPrimary = cornerMonitor.left() == 0 && cornerMonitor.top() == 0;
        boolean strictlyRight = cornerMonitor.left() >= cursorMonitor.right();
        boolean strictlyLeft = cornerMonitor.right() <= cursorMonitor.left();
        boolean strictlyBelow = cornerMonitor.top() >= cursorMonitor.bottom();
        boolean strictlyAbove = cornerMonitor.bottom() <= cursorMonitor.top();

        ScreenGeometry match = null;
        int matches = 0;
        for (ScreenGeometry candidate : allScreens) {
            if (candidate.equals(cursorScreen)) {
                continue;
            }
            double physW = candidate.width() * candidate.scaleX();
            double physH = candidate.height() * candidate.scaleY();
            if (Math.abs(physW - cornerMonitor.width()) > 2.0
                    || Math.abs(physH - cornerMonitor.height()) > 2.0) {
                continue;
            }
            if (Math.abs(candidate.scaleX() - cornerMonitor.scaleX()) > 0.01
                    || Math.abs(candidate.scaleY() - cornerMonitor.scaleY()) > 0.01) {
                continue;
            }
            boolean candidateIsPrimary = Math.abs(candidate.minX()) < 1.0 && Math.abs(candidate.minY()) < 1.0;
            if (cornerIsPrimary != candidateIsPrimary) {
                continue;
            }
            if (cursorScreen != null) {
                if (strictlyRight && candidate.minX() < cursorScreen.minX() + cursorScreen.width() - 1.0) {
                    continue;
                }
                if (strictlyLeft && candidate.minX() + candidate.width() > cursorScreen.minX() + 1.0) {
                    continue;
                }
                if (strictlyBelow && candidate.minY() < cursorScreen.minY() + cursorScreen.height() - 1.0) {
                    continue;
                }
                if (strictlyAbove && candidate.minY() + candidate.height() > cursorScreen.minY() + 1.0) {
                    continue;
                }
            }
            match = candidate;
            matches++;
        }
        return matches == 1 ? match : null;
    }

    private static ScreenGeometry findContainingScreen(
        double x, double y, List<ScreenGeometry> screens, ScreenGeometry fallback
    ) {
        if (screens != null) {
            for (ScreenGeometry s : screens) {
                if (x >= s.minX() && x < s.minX() + s.width()
                    && y >= s.minY() && y < s.minY() + s.height()) {
                    return s;
                }
            }
        }
        return fallback;
    }

    Optional<NativeMonitor> monitorAt(int nativeX, int nativeY) {
        if (!isSupported()) {
            return Optional.empty();
        }
        try {
            return Win32.monitorAt(nativeX, nativeY);
        } catch (Throwable failure) {
            if (failure instanceof Error error && !(error instanceof LinkageError)) throw error;
            LOG.log(Level.FINE, "Cannot inspect monitor bounds", failure);
            return Optional.empty();
        }
    }

    @Override
    public double doubleClickTimeMillis() {
        if (!isSupported()) {
            return 500.0;
        }
        try {
            int ms = Win32.doubleClickTimeMillis();
            return ms > 0 ? ms : 500.0;
        } catch (Throwable failure) {
            if (failure instanceof Error error && !(error instanceof LinkageError)) throw error;
            return 500.0;
        }
    }

    /** Lazy Win32 FFM bindings so class loading stays safe on non-Windows platforms. */
    private static final class Win32 {
        private static final int TITLE_CAPACITY = 1024;
        private static final int CLASS_CAPACITY = 64;
        private static final int DWMWA_CLOAKED = 14;
        private static final int DWMWA_EXTENDED_FRAME_BOUNDS = 9;
        private static final int MONITOR_DEFAULTTONEAREST = 2;
        private static final int MDT_EFFECTIVE_DPI = 0;

        private static final MemoryLayout POINT_LAYOUT = MemoryLayout.structLayout(
            JAVA_INT.withName("x"),
            JAVA_INT.withName("y")
        );
        private static final long POINT_X =
            POINT_LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement("x"));
        private static final long POINT_Y =
            POINT_LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement("y"));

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
        private static final MemoryLayout MONITORINFO_LAYOUT = MemoryLayout.structLayout(
            JAVA_INT.withName("cbSize"),
            RECT_LAYOUT.withName("rcMonitor"),
            RECT_LAYOUT.withName("rcWork"),
            JAVA_INT.withName("dwFlags")
        );
        private static final long MONITORINFO_RECT =
            MONITORINFO_LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement("rcMonitor"));

        private static final Linker LINKER = Linker.nativeLinker();
        private static final SymbolLookup USER32 =
            SymbolLookup.libraryLookup("user32.dll", Arena.global());
        private static final FunctionDescriptor ENUM_CALLBACK =
            FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS);
        private static final MethodHandle COLLECT = collector();
        private static final MethodHandle ENUM_WINDOWS =
            bind("EnumWindows", JAVA_INT, ADDRESS, ADDRESS);
        private static final MethodHandle IS_WINDOW =
            bind("IsWindow", JAVA_INT, ADDRESS);
        private static final MethodHandle IS_WINDOW_VISIBLE =
            bind("IsWindowVisible", JAVA_INT, ADDRESS);
        private static final MethodHandle IS_ICONIC =
            bind("IsIconic", JAVA_INT, ADDRESS);
        private static final MethodHandle GET_SHELL_WINDOW =
            bind("GetShellWindow", ADDRESS);
        private static final MethodHandle GET_DOUBLE_CLICK_TIME =
            bind("GetDoubleClickTime", JAVA_INT);
        private static final MethodHandle GET_CURSOR_POS = bind("GetCursorPos", JAVA_INT, ADDRESS);
        private static final MethodHandle GET_WINDOW_RECT =
            bind("GetWindowRect", JAVA_INT, ADDRESS, ADDRESS);
        private static final MethodHandle GET_WINDOW_THREAD_PROCESS_ID =
            bind("GetWindowThreadProcessId", JAVA_INT, ADDRESS, ADDRESS);
        private static final MethodHandle GET_WINDOW_TEXT_W =
            bind("GetWindowTextW", JAVA_INT, ADDRESS, ADDRESS, JAVA_INT);
        private static final MethodHandle GET_CLASS_NAME_W =
            bind("GetClassNameW", JAVA_INT, ADDRESS, ADDRESS, JAVA_INT);
        private static final MethodHandle MONITOR_FROM_POINT =
            bind("MonitorFromPoint", ADDRESS, POINT_LAYOUT, JAVA_INT);
        private static final MethodHandle GET_MONITOR_INFO_W =
            bind("GetMonitorInfoW", JAVA_INT, ADDRESS, ADDRESS);
        private static final MethodHandle DWM_GET_WINDOW_ATTRIBUTE = bindDwmAttribute();
        private static final MethodHandle GET_DPI_FOR_MONITOR = bindDpiForMonitor();

        static Optional<NativePoint> cursorPosition() throws Throwable {
            try (var arena = Arena.ofConfined()) {
                var point = arena.allocate(POINT_LAYOUT);
                if ((int) GET_CURSOR_POS.invokeExact(point) == 0) {
                    return Optional.empty();
                }
                return Optional.of(new NativePoint(point.get(JAVA_INT, POINT_X), point.get(JAVA_INT, POINT_Y)));
            }
        }

        static Optional<WindowAssociation.CursorTarget> findWindowAt(
            int screenX, int screenY, long excludedProcessId
        ) throws Throwable {
            try (var arena = Arena.ofConfined()) {
                var shellWindow = (MemorySegment) GET_SHELL_WINDOW.invokeExact();
                var handles = new ArrayList<MemorySegment>();
                var callback = LINKER.upcallStub(COLLECT.bindTo(handles), ENUM_CALLBACK, arena);
                if ((int) ENUM_WINDOWS.invokeExact(callback, MemorySegment.NULL) == 0) {
                    return Optional.empty();
                }

                var ownerPid = arena.allocate(JAVA_INT);
                var cloaked = arena.allocate(JAVA_INT);
                var rect = arena.allocate(RECT_LAYOUT);
                var titleBuffer = arena.allocate(TITLE_CAPACITY * 2L, 2);
                var classBuffer = arena.allocate(CLASS_CAPACITY * 2L, 2);

                for (var handle : handles) {
                    if (shellWindow != null && handle.address() == shellWindow.address()) {
                        continue;
                    }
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
                    if (isDesktopShellClass(handle, classBuffer)) {
                        continue;
                    }

                    var window = readWindow(handle, pid, null, rect, titleBuffer);
                    if (window.windowTitle().isBlank()) continue;
                    return Optional.of(new WindowAssociation.CursorTarget(window, screenX, screenY));
                }
                return Optional.empty();
            }
        }

        static Optional<WindowAssociation> refresh(WindowAssociation previous) throws Throwable {
            if (previous.windowHandle() == 0L) {
                return Optional.empty();
            }
            try (var arena = Arena.ofConfined()) {
                var handle = MemorySegment.ofAddress(previous.windowHandle());
                if ((int) IS_WINDOW.invokeExact(handle) == 0
                        || (int) IS_WINDOW_VISIBLE.invokeExact(handle) == 0
                        || (int) IS_ICONIC.invokeExact(handle) != 0) {
                    return Optional.empty();
                }
                var cloaked = arena.allocate(JAVA_INT);
                if (isCloaked(handle, cloaked)) {
                    return Optional.empty();
                }
                var pid = arena.allocate(JAVA_INT);
                if ((int) GET_WINDOW_THREAD_PROCESS_ID.invokeExact(handle, pid) == 0
                        || Integer.toUnsignedLong(pid.get(JAVA_INT, 0)) != previous.processId()) {
                    return Optional.empty();
                }
                var rect = arena.allocate(RECT_LAYOUT);
                if (!readFrameBounds(handle, rect)) return Optional.empty();
                int left = rect.get(JAVA_INT, RECT_LEFT);
                int top = rect.get(JAVA_INT, RECT_TOP);
                int right = rect.get(JAVA_INT, RECT_RIGHT);
                int bottom = rect.get(JAVA_INT, RECT_BOTTOM);
                if (right <= left || bottom <= top) {
                    return Optional.empty();
                }
                var titleBuffer = arena.allocate(TITLE_CAPACITY * 2L, 2);
                var window = readWindow(handle, previous.processId(), previous.processName(), rect, titleBuffer);
                return window.windowTitle().isBlank() ? Optional.empty() : Optional.of(window);
            }
        }

        static Optional<NativeMonitor> monitorAt(int nativeX, int nativeY) throws Throwable {
            try (var arena = Arena.ofConfined()) {
                var point = arena.allocate(POINT_LAYOUT);
                point.set(JAVA_INT, POINT_X, nativeX);
                point.set(JAVA_INT, POINT_Y, nativeY);
                var monitor = (MemorySegment) MONITOR_FROM_POINT.invokeExact(point, MONITOR_DEFAULTTONEAREST);
                if (monitor == null || monitor.address() == 0L) {
                    return Optional.empty();
                }
                return readMonitor(monitor, arena);
            }
        }

        private static Optional<NativeMonitor> readMonitor(MemorySegment monitor, Arena arena) throws Throwable {
            var info = arena.allocate(MONITORINFO_LAYOUT);
            info.set(JAVA_INT, 0, Math.toIntExact(MONITORINFO_LAYOUT.byteSize()));
            if ((int) GET_MONITOR_INFO_W.invokeExact(monitor, info) == 0) {
                return Optional.empty();
            }
            var rc = info.asSlice(MONITORINFO_RECT, RECT_LAYOUT.byteSize());
            double scaleX = 1.0;
            double scaleY = 1.0;
            if (GET_DPI_FOR_MONITOR != null) {
                var dpiX = arena.allocate(JAVA_INT);
                var dpiY = arena.allocate(JAVA_INT);
                if ((int) GET_DPI_FOR_MONITOR.invokeExact(monitor, MDT_EFFECTIVE_DPI, dpiX, dpiY) == 0) {
                    int x = dpiX.get(JAVA_INT, 0);
                    int y = dpiY.get(JAVA_INT, 0);
                    if (x > 0) scaleX = x / 96.0;
                    if (y > 0) scaleY = y / 96.0;
                }
            }
            return Optional.of(new NativeMonitor(
                rc.get(JAVA_INT, RECT_LEFT), rc.get(JAVA_INT, RECT_TOP),
                rc.get(JAVA_INT, RECT_RIGHT), rc.get(JAVA_INT, RECT_BOTTOM),
                scaleX, scaleY));
        }

        static int doubleClickTimeMillis() throws Throwable {
            return (int) GET_DOUBLE_CLICK_TIME.invokeExact();
        }

        private static boolean isDesktopShellClass(MemorySegment handle, MemorySegment classBuffer) throws Throwable {
            int len = (int) GET_CLASS_NAME_W.invokeExact(handle, classBuffer, CLASS_CAPACITY);
            if (len <= 0) return false;
            String name = new String(classBuffer.asSlice(0, len * 2L).toArray(JAVA_BYTE), StandardCharsets.UTF_16LE);
            return "Progman".equals(name) || "WorkerW".equals(name);
        }

        private static WindowAssociation readWindow(MemorySegment handle, long pid, String knownProcessName,
                                                    MemorySegment rect, MemorySegment titleBuffer) throws Throwable {
            int titleLen = (int) GET_WINDOW_TEXT_W.invokeExact(handle, titleBuffer, TITLE_CAPACITY);
            String title = titleLen <= 0 ? "" : new String(titleBuffer.asSlice(0, titleLen * 2L)
                .toArray(JAVA_BYTE), StandardCharsets.UTF_16LE);
            String processName = knownProcessName != null && !knownProcessName.isBlank()
                ? knownProcessName : WindowAssociation.resolveProcessName(pid);
            return new WindowAssociation(handle.address(), pid, title, processName,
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
            } catch (RuntimeException | LinkageError unavailable) {
                return null;
            }
        }

        private static MethodHandle bindDpiForMonitor() {
            try {
                SymbolLookup shcore = SymbolLookup.libraryLookup("shcore.dll", Arena.global());
                return shcore.find("GetDpiForMonitor")
                    .map(symbol -> LINKER.downcallHandle(
                        symbol,
                        FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, ADDRESS)
                    ))
                    .orElse(null);
            } catch (RuntimeException | LinkageError unavailable) {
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
