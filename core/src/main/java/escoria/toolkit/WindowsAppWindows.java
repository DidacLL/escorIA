package escoria.toolkit;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;

/** Window enumeration, bounded responsiveness checks, visible geometry and normal Win32 activation. */
final class WindowsAppWindows {

    record Candidate(MemorySegment handle, int threadId, DesktopApplications.Window window) {}

    private static final int TITLE_CAPACITY = 2048;
    private static final int SW_RESTORE = 9;
    private static final int DWMWA_EXTENDED_FRAME_BOUNDS = 9;
    private static final int DWMWA_CLOAKED = 14;
    private static final int GA_ROOT = 2;
    private static final int WM_NULL = 0;
    private static final int SMTO_BLOCK = 0x0001;
    private static final int SMTO_ABORTIFHUNG = 0x0002;
    private static final int SMTO_ERRORONEXIT = 0x0020;

    private static final StructLayout POINT_LAYOUT = MemoryLayout.structLayout(
        JAVA_INT.withName("x"),
        JAVA_INT.withName("y")
    );

    private static final Linker LINKER = Linker.nativeLinker();
    private static final SymbolLookup USER32 = WindowsDesktop.user32();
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
    private static final MethodHandle IS_WINDOW = bind("IsWindow", JAVA_INT, ADDRESS);
    private static final MethodHandle WINDOW_RECT = bind("GetWindowRect", JAVA_INT, ADDRESS, ADDRESS);
    private static final MethodHandle WINDOW_FROM_POINT = bind("WindowFromPoint", ADDRESS, POINT_LAYOUT);
    private static final MethodHandle GET_ANCESTOR = bind("GetAncestor", ADDRESS, ADDRESS, JAVA_INT);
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
                if (isCloaked(handle, cloaked)) continue;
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

    /** Returns visible physical pixel bounds (DWM extended frame when available), or empty if closed/hidden/minimized/cloaked. */
    static Optional<DesktopWindows.WindowBounds> bounds(long handleAddress) throws IOException {
        if (handleAddress == 0L) return Optional.empty();
        var handle = MemorySegment.ofAddress(handleAddress);
        try (var arena = Arena.ofConfined()) {
            var cloaked = arena.allocate(JAVA_INT);
            if (!isVisibleUnminimizedUncloaked(handle, cloaked)) {
                return Optional.empty();
            }
            return readRect(handle, arena);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IOException("Could not read Windows window bounds.", failure);
        }
    }

    static boolean isVisibleHandle(long handleAddress) throws IOException {
        if (handleAddress == 0L) return false;
        var handle = MemorySegment.ofAddress(handleAddress);
        try (var arena = Arena.ofConfined()) {
            return isVisibleUnminimizedUncloaked(handle, arena.allocate(JAVA_INT));
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IOException("Could not check Windows window visibility.", failure);
        }
    }

    static Optional<DesktopWindows.DesktopWindow> foregroundWindow() throws IOException {
        try (var arena = Arena.ofConfined()) {
            var handle = (MemorySegment) FOREGROUND.invokeExact();
            return describeHandle(handle, arena);
        } catch (RuntimeException | Error | IOException failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IOException("Could not read Windows foreground window.", failure);
        }
    }

    static Optional<DesktopWindows.DesktopWindow> windowAt(int screenX, int screenY, long excludePid)
        throws IOException {
        try (var arena = Arena.ofConfined()) {
            MemorySegment point = arena.allocate(POINT_LAYOUT);
            point.set(JAVA_INT, 0, screenX);
            point.set(JAVA_INT, 4, screenY);
            var raw = (MemorySegment) WINDOW_FROM_POINT.invokeExact(point);
            if (!raw.equals(MemorySegment.NULL)) {
                var root = (MemorySegment) GET_ANCESTOR.invokeExact(raw, GA_ROOT);
                var target = root.equals(MemorySegment.NULL) ? raw : root;
                var described = describeHandle(target, arena);
                if (described.isPresent() && described.get().processId() != excludePid) {
                    return described;
                }
            }
            // Fall back to visible Z-order windows containing the point (e.g. when the caller's own overlay is on top).
            for (var window : visibleWindowsWithBounds()) {
                if (window.processId() != excludePid && window.bounds().contains(screenX, screenY)) {
                    return Optional.of(window);
                }
            }
            return Optional.empty();
        } catch (RuntimeException | Error | IOException failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IOException("Could not locate Windows window at screen point.", failure);
        }
    }

    static List<DesktopWindows.DesktopWindow> visibleWindowsWithBounds() throws IOException {
        var candidates = visibleWindows();
        var result = new ArrayList<DesktopWindows.DesktopWindow>(candidates.size());
        try (var arena = Arena.ofConfined()) {
            for (var candidate : candidates) {
                if ((int) MINIMIZED.invokeExact(candidate.handle()) != 0) continue;
                var rect = readRect(candidate.handle(), arena);
                if (rect.isPresent()) {
                    result.add(new DesktopWindows.DesktopWindow(
                        candidate.handle().address(),
                        candidate.window().processId(),
                        candidate.window().title(),
                        rect.get()
                    ));
                }
            }
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IOException("Could not read visible Windows window bounds.", failure);
        }
        return result;
    }

    private static boolean isVisibleUnminimizedUncloaked(MemorySegment handle, MemorySegment cloakedBuf)
        throws Throwable {
        if (handle == null || handle.equals(MemorySegment.NULL)) return false;
        if ((int) IS_WINDOW.invokeExact(handle) == 0) return false;
        if ((int) VISIBLE.invokeExact(handle) == 0) return false;
        if ((int) MINIMIZED.invokeExact(handle) != 0) return false;
        return !isCloaked(handle, cloakedBuf);
    }

    private static boolean isCloaked(MemorySegment handle, MemorySegment cloakedBuf) throws Throwable {
        cloakedBuf.set(JAVA_INT, 0, 0);
        int hr = (int) WINDOW_ATTRIBUTE.invokeExact(handle, DWMWA_CLOAKED, cloakedBuf, Integer.BYTES);
        return hr == 0 && cloakedBuf.get(JAVA_INT, 0) != 0;
    }

    private static Optional<DesktopWindows.WindowBounds> readRect(MemorySegment handle, Arena arena) throws Throwable {
        var rect = arena.allocate(Integer.BYTES * 4L, Integer.BYTES);
        // Prefer DWM extended frame bounds (excludes Windows 10/11 invisible drop-shadow borders).
        int dwmHr = (int) WINDOW_ATTRIBUTE.invokeExact(handle, DWMWA_EXTENDED_FRAME_BOUNDS, rect, Integer.BYTES * 4);
        if (dwmHr != 0 && (int) WINDOW_RECT.invokeExact(handle, rect) == 0) {
            return Optional.empty();
        }
        int left = rect.get(JAVA_INT, 0);
        int top = rect.get(JAVA_INT, 4);
        int right = rect.get(JAVA_INT, 8);
        int bottom = rect.get(JAVA_INT, 12);
        int width = right - left;
        int height = bottom - top;
        if (width <= 0 || height <= 0) {
            return Optional.empty();
        }
        return Optional.of(new DesktopWindows.WindowBounds(left, top, width, height));
    }

    private static Optional<DesktopWindows.DesktopWindow> describeHandle(MemorySegment handle, Arena arena)
        throws Throwable {
        if (!isVisibleUnminimizedUncloaked(handle, arena.allocate(JAVA_INT))) {
            return Optional.empty();
        }
        var owner = arena.allocate(JAVA_INT);
        if ((int) OWNER.invokeExact(handle, owner) == 0) {
            return Optional.empty();
        }
        long pid = Integer.toUnsignedLong(owner.get(JAVA_INT, 0));
        var titleBuf = arena.allocate(TITLE_CAPACITY * 2L, 2);
        int length = (int) TITLE.invokeExact(handle, titleBuf, TITLE_CAPACITY);
        String title = length <= 0
            ? ""
            : new String(titleBuf.asSlice(0, length * 2L).toArray(JAVA_BYTE), StandardCharsets.UTF_16LE);
        var rect = readRect(handle, arena);
        if (rect.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new DesktopWindows.DesktopWindow(handle.address(), pid, title, rect.get()));
    }

    private static boolean currentOwner(Candidate target, Arena arena) throws Throwable {
        var owner = arena.allocate(JAVA_INT);
        int thread = (int) OWNER.invokeExact(target.handle(), owner);
        return thread == target.threadId()
            && Integer.toUnsignedLong(owner.get(JAVA_INT, 0)) == target.window().processId();
    }

    private static MethodHandle bind(String name, MemoryLayout result, MemoryLayout... parameters) {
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
