package escoria.toolkit;

import java.awt.Point;
import java.awt.Rectangle;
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
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;

/** Window enumeration, bounded responsiveness checks and normal Win32 activation. */
final class WindowsAppWindows {

    record Candidate(MemorySegment handle, int threadId, DesktopApplications.Window window) {}

    record EditSelection(boolean isPassword, String text) {
        static final EditSelection EMPTY = new EditSelection(false, null);
        static final EditSelection PASSWORD = new EditSelection(true, null);
    }

    private static final int TITLE_CAPACITY = 2048;
    private static final int CLASS_NAME_CAPACITY = 128;
    private static final int MAX_SELECTION_CHARS = 262_144;
    private static final int MAX_PLAIN_EDIT_READ_CHARS = 4_194_304;
    private static final Duration CHILD_SELECTION_BUDGET = Duration.ofSeconds(1);
    private static final int SW_RESTORE = 9;
    private static final int DWMWA_EXTENDED_FRAME_BOUNDS = 9;
    private static final int DWMWA_CLOAKED = 14;
    private static final int WM_NULL = 0;
    private static final int WM_GETTEXT = 0x000D;
    private static final int WM_GETTEXTLENGTH = 0x000E;
    private static final int EM_GETSEL = 0x00B0;
    private static final int EM_GETPASSWORDCHAR = 0x00D2;
    private static final int GWL_STYLE = -16;
    private static final int ES_PASSWORD = 0x0020;
    private static final int SMTO_BLOCK = 0x0001;
    private static final int SMTO_ABORTIFHUNG = 0x0002;
    private static final int SMTO_ERRORONEXIT = 0x0020;
    private static final int SMTO_FLAGS = SMTO_BLOCK | SMTO_ABORTIFHUNG | SMTO_ERRORONEXIT;

    private static final MemoryLayout GUI_THREAD_INFO_LAYOUT = MemoryLayout.structLayout(
        JAVA_INT.withName("cbSize"),
        JAVA_INT.withName("flags"),
        ADDRESS.withName("hwndActive"),
        ADDRESS.withName("hwndFocus"),
        ADDRESS.withName("hwndCapture"),
        ADDRESS.withName("hwndMenuOwner"),
        ADDRESS.withName("hwndMoveSize"),
        ADDRESS.withName("hwndCaret"),
        JAVA_INT.withName("rcCaretLeft"),
        JAVA_INT.withName("rcCaretTop"),
        JAVA_INT.withName("rcCaretRight"),
        JAVA_INT.withName("rcCaretBottom")
    );
    private static final long GUI_THREAD_INFO_HWND_FOCUS_OFFSET =
        GUI_THREAD_INFO_LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement("hwndFocus"));
    private static final long GUI_THREAD_INFO_HWND_CARET_OFFSET =
        GUI_THREAD_INFO_LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement("hwndCaret"));
    private static final long GUI_THREAD_INFO_RC_CARET_LEFT_OFFSET =
        GUI_THREAD_INFO_LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement("rcCaretLeft"));
    private static final long GUI_THREAD_INFO_RC_CARET_TOP_OFFSET =
        GUI_THREAD_INFO_LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement("rcCaretTop"));
    private static final long GUI_THREAD_INFO_RC_CARET_RIGHT_OFFSET =
        GUI_THREAD_INFO_LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement("rcCaretRight"));
    private static final long GUI_THREAD_INFO_RC_CARET_BOTTOM_OFFSET =
        GUI_THREAD_INFO_LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement("rcCaretBottom"));

    private static final MemoryLayout RECT_LAYOUT = MemoryLayout.structLayout(
        JAVA_INT.withName("left"),
        JAVA_INT.withName("top"),
        JAVA_INT.withName("right"),
        JAVA_INT.withName("bottom")
    );
    private static final MemoryLayout POINT_LAYOUT = MemoryLayout.structLayout(
        JAVA_INT.withName("x"),
        JAVA_INT.withName("y")
    );

    private static final Linker LINKER = Linker.nativeLinker();
    private static final SymbolLookup USER32 = SymbolLookup.libraryLookup("user32.dll", Arena.global());
    private static final FunctionDescriptor ENUM_CALLBACK = FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS);
    private static final MethodHandle COLLECT = collector();
    private static final MethodHandle ENUM_WINDOWS = bind("EnumWindows", JAVA_INT, ADDRESS, ADDRESS);
    private static final MethodHandle ENUM_CHILD_WINDOWS = bind("EnumChildWindows", JAVA_INT, ADDRESS, ADDRESS, ADDRESS);
    private static final MethodHandle IS_WINDOW = bind("IsWindow", JAVA_INT, ADDRESS);
    private static final MethodHandle IS_CHILD = bind("IsChild", JAVA_INT, ADDRESS, ADDRESS);
    private static final MethodHandle VISIBLE = bind("IsWindowVisible", JAVA_INT, ADDRESS);
    private static final MethodHandle ENABLED = bind("IsWindowEnabled", JAVA_INT, ADDRESS);
    private static final MethodHandle MINIMIZED = bind("IsIconic", JAVA_INT, ADDRESS);
    private static final MethodHandle TITLE = bind("GetWindowTextW", JAVA_INT, ADDRESS, ADDRESS, JAVA_INT);
    private static final MethodHandle CLASS_NAME = bind("GetClassNameW", JAVA_INT, ADDRESS, ADDRESS, JAVA_INT);
    private static final MethodHandle WINDOW_LONG = bind("GetWindowLongW", JAVA_INT, ADDRESS, JAVA_INT);
    private static final MethodHandle OWNER = bind("GetWindowThreadProcessId", JAVA_INT, ADDRESS, ADDRESS);
    private static final MethodHandle GUI_THREAD_INFO = bind("GetGUIThreadInfo", JAVA_INT, JAVA_INT, ADDRESS);
    private static final MethodHandle SEND_TIMEOUT =
        bind("SendMessageTimeoutW", ADDRESS, ADDRESS, JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, JAVA_INT, ADDRESS);
    private static final MethodHandle RESTORE = bind("ShowWindowAsync", JAVA_INT, ADDRESS, JAVA_INT);
    private static final MethodHandle ACTIVATE = bind("SetForegroundWindow", JAVA_INT, ADDRESS);
    private static final MethodHandle FOREGROUND = bind("GetForegroundWindow", ADDRESS);
    private static final MethodHandle WINDOW_RECT = bind("GetWindowRect", JAVA_INT, ADDRESS, ADDRESS);
    private static final MethodHandle CLIENT_TO_SCREEN = bind("ClientToScreen", JAVA_INT, ADDRESS, ADDRESS);
    private static final MethodHandle WINDOW_ATTRIBUTE = LINKER.downcallHandle(
        SymbolLookup.libraryLookup("dwmapi.dll", Arena.global()).find("DwmGetWindowAttribute").orElseThrow(),
        FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT));

    private WindowsAppWindows() {}

    static String processName(long processId) {
        if (processId <= 0) return "";
        return ProcessHandle.of(processId)
            .flatMap(handle -> handle.info().command())
            .map(command -> {
                try {
                    Path name = Path.of(command).getFileName();
                    return name == null ? command : name.toString();
                } catch (RuntimeException invalidPath) {
                    return command;
                }
            })
            .orElse("");
    }

    static long handleValue(Candidate candidate) {
        return candidate.handle().address();
    }

    static Optional<Candidate> foregroundWindow() throws IOException {
        try (var arena = Arena.ofConfined()) {
            var handle = (MemorySegment) FOREGROUND.invokeExact();
            if (handle.equals(MemorySegment.NULL) || (int) VISIBLE.invokeExact(handle) == 0) {
                return Optional.empty();
            }
            var owner = arena.allocate(JAVA_INT);
            int thread = (int) OWNER.invokeExact(handle, owner);
            var current = (MemorySegment) FOREGROUND.invokeExact();
            if (thread == 0 || !handle.equals(current)) {
                return Optional.empty();
            }
            long pid = Integer.toUnsignedLong(owner.get(JAVA_INT, 0));
            if (pid == 0) {
                return Optional.empty();
            }
            String title = readTitle(handle, arena);
            return Optional.of(new Candidate(handle, thread, new DesktopApplications.Window(title, pid)));
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IOException("Could not read the Windows foreground window.", failure);
        }
    }

    static Optional<Rectangle> windowBounds(long windowHandle) throws IOException {
        if (windowHandle == 0) {
            return Optional.empty();
        }
        try (var arena = Arena.ofConfined()) {
            var hwnd = MemorySegment.ofAddress(windowHandle);
            if ((int) IS_WINDOW.invokeExact(hwnd) == 0
                || (int) VISIBLE.invokeExact(hwnd) == 0
                || (int) MINIMIZED.invokeExact(hwnd) != 0) {
                return Optional.empty();
            }
            return readRect(hwnd, arena);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IOException("Could not read Windows window bounds.", failure);
        }
    }

    static Optional<Rectangle> foregroundWindowBounds() throws IOException {
        try (var arena = Arena.ofConfined()) {
            var hwnd = (MemorySegment) FOREGROUND.invokeExact();
            if (hwnd.equals(MemorySegment.NULL)
                || (int) VISIBLE.invokeExact(hwnd) == 0
                || (int) MINIMIZED.invokeExact(hwnd) != 0) {
                return Optional.empty();
            }
            return readRect(hwnd, arena);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IOException("Could not read Windows foreground window bounds.", failure);
        }
    }

    static Optional<Point> focusOrCaretScreenPoint() throws IOException {
        try (var arena = Arena.ofConfined()) {
            var foreground = (MemorySegment) FOREGROUND.invokeExact();
            if (foreground.equals(MemorySegment.NULL)) {
                return Optional.empty();
            }
            var owner = arena.allocate(JAVA_INT);
            int thread = (int) OWNER.invokeExact(foreground, owner);
            if (thread == 0) {
                return Optional.empty();
            }
            var info = arena.allocate(GUI_THREAD_INFO_LAYOUT);
            info.set(JAVA_INT, 0, (int) GUI_THREAD_INFO_LAYOUT.byteSize());
            if ((int) GUI_THREAD_INFO.invokeExact(thread, info) == 0) {
                return Optional.empty();
            }
            var caretHwnd = info.get(ADDRESS, GUI_THREAD_INFO_HWND_CARET_OFFSET);
            if (!caretHwnd.equals(MemorySegment.NULL) && (int) IS_WINDOW.invokeExact(caretHwnd) != 0) {
                int left = info.get(JAVA_INT, GUI_THREAD_INFO_RC_CARET_LEFT_OFFSET);
                int top = info.get(JAVA_INT, GUI_THREAD_INFO_RC_CARET_TOP_OFFSET);
                int right = info.get(JAVA_INT, GUI_THREAD_INFO_RC_CARET_RIGHT_OFFSET);
                int bottom = info.get(JAVA_INT, GUI_THREAD_INFO_RC_CARET_BOTTOM_OFFSET);
                if (right > left || bottom > top) {
                    var pt = arena.allocate(POINT_LAYOUT);
                    pt.set(JAVA_INT, 0, (left + right) / 2);
                    pt.set(JAVA_INT, Integer.BYTES, (top + bottom) / 2);
                    if ((int) CLIENT_TO_SCREEN.invokeExact(caretHwnd, pt) != 0) {
                        return Optional.of(new Point(pt.get(JAVA_INT, 0), pt.get(JAVA_INT, Integer.BYTES)));
                    }
                }
            }
            var focusHwnd = info.get(ADDRESS, GUI_THREAD_INFO_HWND_FOCUS_OFFSET);
            if (!focusHwnd.equals(MemorySegment.NULL) && (int) IS_WINDOW.invokeExact(focusHwnd) != 0) {
                Optional<Rectangle> focusRect = readWindowRectOnly(focusHwnd, arena);
                if (focusRect.isPresent()) {
                    Rectangle r = focusRect.get();
                    return Optional.of(new Point(r.x + r.width / 2, r.y + r.height / 2));
                }
            }
            return Optional.empty();
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IOException("Could not read Windows caret or focus position.", failure);
        }
    }

    private static Optional<Rectangle> readRect(MemorySegment hwnd, Arena arena) throws Throwable {
        var rect = arena.allocate(RECT_LAYOUT);
        int dwmStatus = (int) WINDOW_ATTRIBUTE.invokeExact(
            hwnd, DWMWA_EXTENDED_FRAME_BOUNDS, rect, (int) RECT_LAYOUT.byteSize());
        if (dwmStatus == 0) {
            Optional<Rectangle> parsed = toRectangle(rect);
            if (parsed.isPresent()) {
                return parsed;
            }
        }
        return readWindowRectOnly(hwnd, arena);
    }

    private static Optional<Rectangle> readWindowRectOnly(MemorySegment hwnd, Arena arena) throws Throwable {
        var rect = arena.allocate(RECT_LAYOUT);
        if ((int) WINDOW_RECT.invokeExact(hwnd, rect) == 0) {
            return Optional.empty();
        }
        return toRectangle(rect);
    }

    private static Optional<Rectangle> toRectangle(MemorySegment rect) {
        int left = rect.get(JAVA_INT, 0);
        int top = rect.get(JAVA_INT, Integer.BYTES);
        int right = rect.get(JAVA_INT, Integer.BYTES * 2L);
        int bottom = rect.get(JAVA_INT, Integer.BYTES * 3L);
        int width = right - left;
        int height = bottom - top;
        if (width <= 0 || height <= 0) {
            return Optional.empty();
        }
        return Optional.of(new Rectangle(left, top, width, height));
    }

    static Optional<Candidate> windowForHandle(long windowHandle) throws IOException {
        if (windowHandle == 0) {
            return Optional.empty();
        }
        try (var arena = Arena.ofConfined()) {
            var handle = MemorySegment.ofAddress(windowHandle);
            if ((int) IS_WINDOW.invokeExact(handle) == 0 || (int) VISIBLE.invokeExact(handle) == 0) {
                return Optional.empty();
            }
            var owner = arena.allocate(JAVA_INT);
            int thread = (int) OWNER.invokeExact(handle, owner);
            if (thread == 0) {
                return Optional.empty();
            }
            long pid = Integer.toUnsignedLong(owner.get(JAVA_INT, 0));
            if (pid == 0) {
                return Optional.empty();
            }
            String title = readTitle(handle, arena);
            return Optional.of(new Candidate(handle, thread, new DesktopApplications.Window(title, pid)));
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IOException("Could not inspect the Windows window handle.", failure);
        }
    }

    static long focusControlHandle(Candidate candidate) throws IOException {
        if (candidate.threadId() == 0) {
            return 0L;
        }
        try (var arena = Arena.ofConfined()) {
            var info = arena.allocate(GUI_THREAD_INFO_LAYOUT);
            info.set(JAVA_INT, 0, (int) GUI_THREAD_INFO_LAYOUT.byteSize());
            if ((int) GUI_THREAD_INFO.invokeExact(candidate.threadId(), info) == 0) {
                return 0L;
            }
            var hwndFocus = info.get(ADDRESS, GUI_THREAD_INFO_HWND_FOCUS_OFFSET);
            if (hwndFocus.equals(MemorySegment.NULL)) {
                return 0L;
            }
            // GUI thread focus can refer to a different top-level window of the same process.
            if (hwndFocus.equals(candidate.handle()) || (int) IS_CHILD.invokeExact(candidate.handle(), hwndFocus) != 0) {
                return hwndFocus.address();
            }
            return 0L;
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IOException("Could not read Windows GUI thread focus.", failure);
        }
    }

    static EditSelection readWin32EditSelection(long controlHandle, int timeoutMillis) throws IOException {
        if (controlHandle == 0) {
            return EditSelection.EMPTY;
        }
        try (var arena = Arena.ofConfined()) {
            var hwnd = MemorySegment.ofAddress(controlHandle);
            String className = readClassName(hwnd, arena);
            if (className.isEmpty() || !isWin32EditClass(className)) {
                return EditSelection.EMPTY;
            }

            int style = (int) WINDOW_LONG.invokeExact(hwnd, GWL_STYLE);
            if ((style & ES_PASSWORD) != 0) {
                return EditSelection.PASSWORD;
            }

            var messageResult = arena.allocate(ADDRESS);
            var dispatched = (MemorySegment) SEND_TIMEOUT.invokeExact(hwnd, EM_GETPASSWORDCHAR,
                MemorySegment.NULL, MemorySegment.NULL, SMTO_FLAGS, timeoutMillis, messageResult);
            if (dispatched.equals(MemorySegment.NULL)) {
                return EditSelection.EMPTY;
            }
            if (messageResult.get(ADDRESS, 0).address() != 0L) {
                return EditSelection.PASSWORD;
            }

            var startOut = arena.allocate(JAVA_INT);
            var endOut = arena.allocate(JAVA_INT);
            dispatched = (MemorySegment) SEND_TIMEOUT.invokeExact(hwnd, EM_GETSEL,
                startOut, endOut, SMTO_FLAGS, timeoutMillis, messageResult);
            if (dispatched.equals(MemorySegment.NULL)) {
                return EditSelection.EMPTY;
            }
            long start = Integer.toUnsignedLong(startOut.get(JAVA_INT, 0));
            long end = Integer.toUnsignedLong(endOut.get(JAVA_INT, 0));
            long selectionLength = end - start;
            if (selectionLength <= 0 || selectionLength > MAX_SELECTION_CHARS) {
                return EditSelection.EMPTY;
            }

            dispatched = (MemorySegment) SEND_TIMEOUT.invokeExact(hwnd, WM_GETTEXTLENGTH,
                MemorySegment.NULL, MemorySegment.NULL, SMTO_FLAGS, timeoutMillis, messageResult);
            if (dispatched.equals(MemorySegment.NULL)) {
                return EditSelection.EMPTY;
            }
            long textLength = messageResult.get(ADDRESS, 0).address();
            if (textLength <= 0 || end > textLength || end > MAX_PLAIN_EDIT_READ_CHARS) {
                return EditSelection.EMPTY;
            }

            // The chosen range may be large. Read through its actual end rather than truncating it.
            int maxReadChars = (int) end;
            int bufferChars = maxReadChars + 1;
            var textBuffer = arena.allocate(bufferChars * 2L, 2);
            dispatched = (MemorySegment) SEND_TIMEOUT.invokeExact(hwnd, WM_GETTEXT,
                MemorySegment.ofAddress(bufferChars), textBuffer, SMTO_FLAGS, timeoutMillis, messageResult);
            if (dispatched.equals(MemorySegment.NULL)) {
                return EditSelection.EMPTY;
            }
            long copied = Math.min(messageResult.get(ADDRESS, 0).address(), maxReadChars);
            if (copied < end) {
                return EditSelection.EMPTY;
            }

            String fullText = new String(
                textBuffer.asSlice(0, copied * 2L).toArray(JAVA_BYTE), StandardCharsets.UTF_16LE);
            int safeStart = (int) start;
            String selected = fullText.substring(safeStart, (int) end);
            return selected.isBlank() ? EditSelection.EMPTY : new EditSelection(false, selected);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IOException("Could not read Win32 Edit selection.", failure);
        }
    }

    static Optional<String> readWin32EditChildSelection(long parentHandle, int timeoutMillis) throws IOException {
        if (parentHandle == 0) {
            return Optional.empty();
        }
        var children = new ArrayList<MemorySegment>();
        try (var arena = Arena.ofConfined()) {
            var parent = MemorySegment.ofAddress(parentHandle);
            if ((int) IS_WINDOW.invokeExact(parent) == 0) {
                return Optional.empty();
            }
            var callback = LINKER.upcallStub(COLLECT.bindTo(children), ENUM_CALLBACK, arena);
            int ignored = (int) ENUM_CHILD_WINDOWS.invokeExact(parent, callback, MemorySegment.NULL);
            long deadline = System.nanoTime() + CHILD_SELECTION_BUDGET.toNanos();
            for (var child : children) {
                if (System.nanoTime() >= deadline) break;
                if ((int) VISIBLE.invokeExact(child) == 0 || !isWin32EditClass(readClassName(child, arena))) {
                    continue;
                }
                var selection = readWin32EditSelection(child.address(), timeoutMillis);
                if (selection.isPassword()) {
                    continue;
                }
                if (selection.text() != null && !selection.text().isBlank()) {
                    return Optional.of(selection.text());
                }
            }
            return Optional.empty();
        } catch (RuntimeException | Error | IOException failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IOException("Could not inspect Win32 Edit child controls.", failure);
        }
    }

    static String windowClassName(long windowHandle) throws IOException {
        if (windowHandle == 0) {
            return "";
        }
        try (var arena = Arena.ofConfined()) {
            return readClassName(MemorySegment.ofAddress(windowHandle), arena);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IOException("Could not read Windows window class name.", failure);
        }
    }

    private static String readClassName(MemorySegment hwnd, Arena arena) throws Throwable {
        if ((int) IS_WINDOW.invokeExact(hwnd) == 0) {
            return "";
        }
        var classBuffer = arena.allocate(CLASS_NAME_CAPACITY * 2L, 2);
        int classLength = (int) CLASS_NAME.invokeExact(hwnd, classBuffer, CLASS_NAME_CAPACITY);
        if (classLength <= 0) {
            return "";
        }
        return new String(
            classBuffer.asSlice(0, classLength * 2L).toArray(JAVA_BYTE), StandardCharsets.UTF_16LE);
    }

    private static boolean isWin32EditClass(String className) {
        String lower = className.toLowerCase(Locale.ROOT);
        return "edit".equals(lower)
            || lower.startsWith("richedit")
            || (lower.startsWith("windowsforms") && (lower.contains(".edit.") || lower.contains(".richedit")));
    }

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
                MemorySegment.NULL, MemorySegment.NULL, SMTO_FLAGS,
                milliseconds, arena.allocate(ADDRESS));
            return !result.equals(MemorySegment.NULL);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IOException("Could not check Windows window readiness.", failure);
        }
    }

    static boolean responsiveForSelection(Candidate target, int milliseconds) throws IOException {
        try (var arena = Arena.ofConfined()) {
            if (!currentOwner(target, arena) || (int) VISIBLE.invokeExact(target.handle()) == 0) {
                return false;
            }
            var result = (MemorySegment) SEND_TIMEOUT.invokeExact(target.handle(), WM_NULL,
                MemorySegment.NULL, MemorySegment.NULL, SMTO_FLAGS,
                milliseconds, arena.allocate(ADDRESS));
            return !result.equals(MemorySegment.NULL);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IOException("Could not check Windows window responsiveness.", failure);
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

    private static String readTitle(MemorySegment handle, Arena arena) throws Throwable {
        var title = arena.allocate(TITLE_CAPACITY * 2L, 2);
        int length = (int) TITLE.invokeExact(handle, title, TITLE_CAPACITY);
        if (length <= 0) {
            return "";
        }
        return new String(title.asSlice(0, length * 2L).toArray(JAVA_BYTE), StandardCharsets.UTF_16LE);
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
