package escoria.core;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Demand-driven native Windows trigger monitor using Java 25 Panama FFM ({@code user32.dll} /
 * {@code kernel32.dll}) with zero external dependencies.
 *
 * <p>Zero threads and zero OS hooks are allocated until at least one {@link HotkeyTrigger},
 * {@link ClipboardTrigger}, or {@link WindowFocusTrigger} is enabled. Each hook type is attached
 * lazily on first registration and detached immediately when its last listener is removed; when no
 * native listeners remain, the message-pump thread exits completely.
 */
final class WindowsTriggerMonitor implements DesktopTriggerMonitor {

    private static final Logger LOG = Logger.getLogger(WindowsTriggerMonitor.class.getName());

    private static final MemorySegment HWND_MESSAGE = MemorySegment.ofAddress(-3L);
    private static final int WM_HOTKEY = 0x0312;
    private static final int WM_CLIPBOARDUPDATE = 0x031D;
    private static final int WM_APP_TASK = 0x8001;
    private static final int WM_APP_SHUTDOWN = 0x8002;
    private static final int MOD_ALT = 0x0001;
    private static final int MOD_CONTROL = 0x0002;
    private static final int MOD_SHIFT = 0x0004;
    private static final int MOD_WIN = 0x0008;
    private static final int MOD_NOREPEAT = 0x4000;
    private static final int CF_UNICODETEXT = 13;
    private static final int EVENT_SYSTEM_FOREGROUND = 0x0003;
    private static final int WINEVENT_OUTOFCONTEXT = 0x0000;
    private static final int WINEVENT_SKIPOWNPROCESS = 0x0002;
    private static final int ERROR_HOTKEY_ALREADY_REGISTERED = 1409;
    private static final int MAX_CLIPBOARD_CHARS = 262_144;
    private static final int MAX_TITLE_CHARS = 1024;

    private final Object lock = new Object();
    private final AtomicInteger nextHotkeyId = new AtomicInteger(1);
    private final Map<Integer, Runnable> hotkeys = new LinkedHashMap<>();
    private final Set<ClipboardTrigger> clipboardListeners = new LinkedHashSet<>();
    private final Set<WindowFocusTrigger> windowListeners = new LinkedHashSet<>();
    private final ConcurrentLinkedQueue<Runnable> pumpTasks = new ConcurrentLinkedQueue<>();

    private Thread pumpThread;
    private volatile MemorySegment hwnd = MemorySegment.NULL;
    private volatile boolean clipboardHookActive;
    private volatile MemorySegment winEventHook = MemorySegment.NULL;
    private volatile MemorySegment winEventStub = MemorySegment.NULL;
    private volatile String lastClipboardText;
    private boolean closed;

    static boolean isSupported() {
        return System.getProperty("os.name", "").startsWith("Windows");
    }

    @Override
    public int registerHotkey(HotkeyTrigger.KeyChord chord, Runnable onPressed) throws IOException {
        Objects.requireNonNull(chord, "chord");
        Objects.requireNonNull(onPressed, "onPressed");
        ensureSupported();
        int modifiers = toWin32Modifiers(chord.modifiers());
        int virtualKey = toWin32VirtualKey(chord.key());
        String label = chord.canonical();
        synchronized (lock) {
            ensureOpen();
            ensurePumpRunning();
            int id = nextHotkeyId.getAndIncrement();
            try {
                runOnPumpThread(() -> {
                    int ok = Native.registerHotKey(hwnd, id, modifiers | MOD_NOREPEAT, virtualKey);
                    if (ok == 0) {
                        int err = Native.lastCapturedError();
                        if (err == ERROR_HOTKEY_ALREADY_REGISTERED) {
                            throw new IOException(
                                "Global shortcut '" + label + "' is already in use by Windows or another application."
                            );
                        }
                        throw new IOException(
                            "Could not register global shortcut '" + label + "' (Win32 error " + err + ")."
                        );
                    }
                    return null;
                });
                hotkeys.put(id, onPressed);
                return id;
            } catch (IOException | RuntimeException failure) {
                stopPumpIfIdleLocked();
                throw failure;
            }
        }
    }

    private static int toWin32Modifiers(Set<HotkeyTrigger.Modifier> modifiers) {
        int flags = 0;
        for (HotkeyTrigger.Modifier mod : modifiers) {
            flags |= switch (mod) {
                case CTRL -> MOD_CONTROL;
                case ALT -> MOD_ALT;
                case SHIFT -> MOD_SHIFT;
                case META -> MOD_WIN;
            };
        }
        return flags;
    }

    private static int toWin32VirtualKey(String canonicalKey) throws IOException {
        if (canonicalKey.length() == 1) {
            char c = canonicalKey.charAt(0);
            if ((c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')) {
                return c;
            }
        }
        if (canonicalKey.startsWith("F") && canonicalKey.length() >= 2 && canonicalKey.length() <= 3) {
            try {
                int num = Integer.parseInt(canonicalKey.substring(1));
                if (num >= 1 && num <= 24) {
                    return 0x6F + num;
                }
            } catch (NumberFormatException ignored) {}
        }
        return switch (canonicalKey) {
            case "Backspace" -> 0x08;
            case "Tab" -> 0x09;
            case "Enter" -> 0x0D;
            case "Pause" -> 0x13;
            case "Esc" -> 0x1B;
            case "Space" -> 0x20;
            case "PageUp" -> 0x21;
            case "PageDown" -> 0x22;
            case "End" -> 0x23;
            case "Home" -> 0x24;
            case "Left" -> 0x25;
            case "Up" -> 0x26;
            case "Right" -> 0x27;
            case "Down" -> 0x28;
            case "PrintScreen" -> 0x2C;
            case "Insert" -> 0x2D;
            case "Delete" -> 0x2E;
            case "Plus" -> 0xBB;
            case "Comma" -> 0xBC;
            case "Minus" -> 0xBD;
            case "Period" -> 0xBE;
            default -> throw new IOException("Unsupported Windows virtual key: " + canonicalKey);
        };
    }

    @Override
    public void unregisterHotkey(int id) {
        synchronized (lock) {
            if (hotkeys.remove(id) == null) {
                return;
            }
            if (pumpThread != null && !hwnd.equals(MemorySegment.NULL)) {
                try {
                    runOnPumpThread(() -> {
                        Native.unregisterHotKey(hwnd, id);
                        return null;
                    });
                } catch (IOException | RuntimeException failure) {
                    LOG.log(Level.FINE, "Ignoring hotkey unregister failure for id " + id, failure);
                }
            }
            stopPumpIfIdleLocked();
        }
    }

    @Override
    public void addClipboardListener(ClipboardTrigger listener) throws IOException {
        Objects.requireNonNull(listener, "listener");
        ensureSupported();
        synchronized (lock) {
            ensureOpen();
            ensurePumpRunning();
            boolean attach = clipboardListeners.isEmpty();
            clipboardListeners.add(listener);
            if (attach) {
                try {
                    runOnPumpThread(() -> {
                        if (Native.addClipboardFormatListener(hwnd) == 0) {
                            throw new IOException("Could not attach Windows clipboard listener.");
                        }
                        clipboardHookActive = true;
                        lastClipboardText = readClipboardText(hwnd);
                        return null;
                    });
                } catch (IOException | RuntimeException failure) {
                    clipboardListeners.remove(listener);
                    stopPumpIfIdleLocked();
                    throw failure;
                }
            }
        }
    }

    @Override
    public void removeClipboardListener(ClipboardTrigger listener) {
        synchronized (lock) {
            if (!clipboardListeners.remove(listener)) {
                return;
            }
            if (clipboardListeners.isEmpty() && clipboardHookActive && pumpThread != null && !hwnd.equals(MemorySegment.NULL)) {
                try {
                    runOnPumpThread(() -> {
                        Native.removeClipboardFormatListener(hwnd);
                        clipboardHookActive = false;
                        lastClipboardText = null;
                        return null;
                    });
                } catch (IOException | RuntimeException failure) {
                    LOG.log(Level.FINE, "Ignoring clipboard listener detach failure", failure);
                }
            }
            stopPumpIfIdleLocked();
        }
    }

    @Override
    public void addWindowFocusListener(WindowFocusTrigger listener) throws IOException {
        Objects.requireNonNull(listener, "listener");
        ensureSupported();
        synchronized (lock) {
            ensureOpen();
            ensurePumpRunning();
            boolean attach = windowListeners.isEmpty();
            windowListeners.add(listener);
            if (attach) {
                try {
                    runOnPumpThread(() -> {
                        MemorySegment hook = Native.setWinEventHook(
                            EVENT_SYSTEM_FOREGROUND,
                            EVENT_SYSTEM_FOREGROUND,
                            MemorySegment.NULL,
                            winEventStub,
                            0,
                            0,
                            WINEVENT_OUTOFCONTEXT | WINEVENT_SKIPOWNPROCESS
                        );
                        if (hook.equals(MemorySegment.NULL)) {
                            throw new IOException("Could not attach Windows foreground-window hook.");
                        }
                        winEventHook = hook;
                        return null;
                    });
                } catch (IOException | RuntimeException failure) {
                    windowListeners.remove(listener);
                    stopPumpIfIdleLocked();
                    throw failure;
                }
            }
        }
    }

    @Override
    public void removeWindowFocusListener(WindowFocusTrigger listener) {
        synchronized (lock) {
            if (!windowListeners.remove(listener)) {
                return;
            }
            if (windowListeners.isEmpty() && !winEventHook.equals(MemorySegment.NULL) && pumpThread != null) {
                try {
                    runOnPumpThread(() -> {
                        Native.unhookWinEvent(winEventHook);
                        winEventHook = MemorySegment.NULL;
                        return null;
                    });
                } catch (IOException | RuntimeException failure) {
                    LOG.log(Level.FINE, "Ignoring window-focus hook detach failure", failure);
                }
            }
            stopPumpIfIdleLocked();
        }
    }

    @Override
    public boolean isActive() {
        synchronized (lock) {
            return pumpThread != null && pumpThread.isAlive();
        }
    }

    @Override
    public void close() {
        Thread threadToJoin;
        synchronized (lock) {
            closed = true;
            hotkeys.clear();
            clipboardListeners.clear();
            windowListeners.clear();
            threadToJoin = requestPumpStopLocked();
        }
        joinQuietly(threadToJoin);
    }

    private void ensureSupported() throws IOException {
        if (!isSupported()) {
            throw new IOException("Native desktop triggers are currently supported on Windows.");
        }
    }

    private void ensureOpen() {
        if (closed) {
            throw new IllegalStateException("WindowsTriggerMonitor is closed");
        }
    }

    private void ensurePumpRunning() throws IOException {
        if (pumpThread != null && pumpThread.isAlive()) {
            return;
        }
        var ready = new CountDownLatch(1);
        var startupFailure = new CompletableFuture<Throwable>();
        Thread thread = new Thread(() -> runMessagePump(ready, startupFailure), "escoria-os-triggers");
        thread.setDaemon(true);
        thread.start();
        try {
            if (!ready.await(5, TimeUnit.SECONDS)) {
                throw new IOException("Timed out starting Windows OS trigger monitor.");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted starting Windows OS trigger monitor.", interrupted);
        }
        if (startupFailure.isDone()) {
            Throwable cause = startupFailure.join();
            throw new IOException("Could not start Windows OS trigger monitor: " + cause.getMessage(), cause);
        }
        pumpThread = thread;
    }

    private void stopPumpIfIdleLocked() {
        if (!hotkeys.isEmpty() || !clipboardListeners.isEmpty() || !windowListeners.isEmpty()) {
            return;
        }
        Thread toJoin = requestPumpStopLocked();
        // Join outside native pump thread only (never self-join).
        if (toJoin != null && toJoin != Thread.currentThread()) {
            joinQuietly(toJoin);
        }
    }

    private Thread requestPumpStopLocked() {
        Thread thread = pumpThread;
        MemorySegment window = hwnd;
        if (thread == null) {
            return null;
        }
        pumpThread = null;
        if (!window.equals(MemorySegment.NULL)) {
            Native.postMessage(window, WM_APP_SHUTDOWN, 0L, 0L);
        }
        return thread;
    }

    private <T> T runOnPumpThread(Callable<T> task) throws IOException {
        if (Thread.currentThread() == pumpThread) {
            try {
                return task.call();
            } catch (IOException | RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new IOException(e);
            }
        }
        var future = new CompletableFuture<T>();
        pumpTasks.add(() -> {
            try {
                future.complete(task.call());
            } catch (Throwable failure) {
                future.completeExceptionally(failure);
            }
        });
        Native.postMessage(hwnd, WM_APP_TASK, 0L, 0L);
        try {
            return future.get(5, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted waiting for Windows OS trigger monitor.", interrupted);
        } catch (ExecutionException failed) {
            Throwable cause = failed.getCause();
            if (cause instanceof IOException io) {
                throw io;
            }
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IOException(cause.getMessage(), cause);
        } catch (java.util.concurrent.TimeoutException timeout) {
            throw new IOException("Timed out communicating with Windows OS trigger monitor.", timeout);
        }
    }

    private void runMessagePump(CountDownLatch ready, CompletableFuture<Throwable> startupFailure) {
        try (var arena = Arena.ofConfined()) {
            MemorySegment className = allocUtf16(arena, "STATIC");
            MemorySegment windowTitle = allocUtf16(arena, "escorIA-os-triggers");
            MemorySegment window = Native.createMessageWindow(className, windowTitle);
            if (window.equals(MemorySegment.NULL)) {
                startupFailure.complete(new IOException("CreateWindowExW returned NULL"));
                ready.countDown();
                return;
            }
            this.hwnd = window;
            this.winEventStub = Native.createWinEventStub(arena, this);
            ready.countDown();

            MemorySegment msg = arena.allocate(Native.MSG_LAYOUT);
            while (true) {
                int result = Native.getMessage(msg);
                if (result <= 0) {
                    break;
                }
                int message = msg.get(ValueLayout.JAVA_INT, Native.MSG_OFFSET_MESSAGE);
                if (message == WM_APP_TASK) {
                    drainPumpTasks();
                } else if (message == WM_APP_SHUTDOWN) {
                    cleanupHooksOnPumpThread(window);
                    Native.destroyWindow(window);
                    Native.postQuitMessage(0);
                    break;
                } else if (message == WM_HOTKEY) {
                    int hotkeyId = (int) msg.get(ValueLayout.JAVA_LONG, Native.MSG_OFFSET_WPARAM);
                    dispatchHotkey(hotkeyId);
                } else if (message == WM_CLIPBOARDUPDATE) {
                    dispatchClipboardUpdate(window);
                } else {
                    Native.dispatchMessage(msg);
                }
            }
        } catch (Throwable failure) {
            if (!startupFailure.isDone()) {
                startupFailure.complete(failure);
                ready.countDown();
            } else {
                LOG.log(Level.WARNING, "Windows OS trigger monitor stopped unexpectedly", failure);
            }
        } finally {
            drainPumpTasks();
            this.winEventHook = MemorySegment.NULL;
            this.winEventStub = MemorySegment.NULL;
            this.clipboardHookActive = false;
            this.hwnd = MemorySegment.NULL;
        }
    }

    private void cleanupHooksOnPumpThread(MemorySegment window) {
        if (!winEventHook.equals(MemorySegment.NULL)) {
            Native.unhookWinEvent(winEventHook);
            winEventHook = MemorySegment.NULL;
        }
        if (clipboardHookActive) {
            Native.removeClipboardFormatListener(window);
            clipboardHookActive = false;
        }
        List<Integer> ids;
        synchronized (lock) {
            ids = new ArrayList<>(hotkeys.keySet());
        }
        for (int id : ids) {
            Native.unregisterHotKey(window, id);
        }
    }

    private void drainPumpTasks() {
        Runnable task;
        while ((task = pumpTasks.poll()) != null) {
            task.run();
        }
    }

    private void dispatchHotkey(int hotkeyId) {
        Runnable callback;
        synchronized (lock) {
            callback = hotkeys.get(hotkeyId);
        }
        if (callback != null) {
            try {
                callback.run();
            } catch (RuntimeException failure) {
                LOG.log(Level.WARNING, "HotkeyTrigger callback failed for id " + hotkeyId, failure);
            }
        }
    }

    private void dispatchClipboardUpdate(MemorySegment window) {
        String text = readClipboardText(window);
        if (text == null || text.isEmpty() || text.equals(lastClipboardText)) {
            return;
        }
        lastClipboardText = text;
        List<ClipboardTrigger> snapshot;
        synchronized (lock) {
            snapshot = List.copyOf(clipboardListeners);
        }
        for (ClipboardTrigger listener : snapshot) {
            try {
                listener.onClipboardText(text);
            } catch (RuntimeException failure) {
                LOG.log(Level.WARNING, "ClipboardTrigger failed: " + listener.getName(), failure);
            }
        }
    }

    // Invoked natively via FFM upcall from SetWinEventHook on the pump thread.
    @SuppressWarnings("unused")
    private void onWinEvent(
        MemorySegment hWinEventHook,
        int event,
        MemorySegment targetHwnd,
        int idObject,
        int idChild,
        int idEventThread,
        int dwmsEventTime
    ) {
        if (event != EVENT_SYSTEM_FOREGROUND || targetHwnd == null || targetHwnd.equals(MemorySegment.NULL)) {
            return;
        }
        List<WindowFocusTrigger> snapshot;
        synchronized (lock) {
            if (windowListeners.isEmpty()) {
                return;
            }
            snapshot = List.copyOf(windowListeners);
        }
        WindowFocusTrigger.WindowSnapshot window = inspectWindow(targetHwnd);
        if (window == null) {
            return;
        }
        for (WindowFocusTrigger listener : snapshot) {
            try {
                listener.onWindowFocused(window);
            } catch (RuntimeException failure) {
                LOG.log(Level.WARNING, "WindowFocusTrigger failed: " + listener.getName(), failure);
            }
        }
    }

    private static String readClipboardText(MemorySegment ownerWindow) {
        if (Native.openClipboard(ownerWindow) == 0) {
            return null;
        }
        try {
            MemorySegment handle = Native.getClipboardData(CF_UNICODETEXT);
            if (handle.equals(MemorySegment.NULL)) {
                return null;
            }
            MemorySegment locked = Native.globalLock(handle);
            if (locked.equals(MemorySegment.NULL)) {
                return null;
            }
            try {
                return readNullTerminatedUtf16(locked, MAX_CLIPBOARD_CHARS);
            } finally {
                Native.globalUnlock(handle);
            }
        } finally {
            Native.closeClipboard();
        }
    }

    private static WindowFocusTrigger.WindowSnapshot inspectWindow(MemorySegment targetHwnd) {
        try (var arena = Arena.ofConfined()) {
            var pidCell = arena.allocate(ValueLayout.JAVA_INT);
            int thread = Native.getWindowThreadProcessId(targetHwnd, pidCell);
            if (thread == 0) {
                return null;
            }
            long pid = Integer.toUnsignedLong(pidCell.get(ValueLayout.JAVA_INT, 0));
            if (pid == 0L) {
                return null;
            }
            var titleBuf = arena.allocate((long) MAX_TITLE_CHARS * Character.BYTES, Character.BYTES);
            int len = Native.getWindowText(targetHwnd, titleBuf, MAX_TITLE_CHARS);
            String title = len > 0 ? readUtf16(titleBuf, len) : "";
            String processName = resolveProcessName(pid);
            return new WindowFocusTrigger.WindowSnapshot(targetHwnd.address(), pid, title, processName);
        }
    }

    private static String resolveProcessName(long pid) {
        return ProcessHandle.of(pid)
            .flatMap(handle -> handle.info().command())
            .map(cmd -> {
                try {
                    Path file = Path.of(cmd).getFileName();
                    return file == null ? cmd : file.toString();
                } catch (RuntimeException ignored) {
                    return cmd;
                }
            })
            .orElse("");
    }

    private static MemorySegment allocUtf16(Arena arena, String value) {
        char[] chars = value.toCharArray();
        MemorySegment segment = arena.allocate((long) (chars.length + 1) * Character.BYTES, Character.BYTES);
        MemorySegment.copy(chars, 0, segment, ValueLayout.JAVA_CHAR, 0, chars.length);
        segment.setAtIndex(ValueLayout.JAVA_CHAR, chars.length, (char) 0);
        return segment;
    }

    private static String readUtf16(MemorySegment buffer, int length) {
        char[] chars = new char[length];
        MemorySegment.copy(buffer, ValueLayout.JAVA_CHAR, 0, chars, 0, length);
        return new String(chars);
    }

    private static String readNullTerminatedUtf16(MemorySegment rawPointer, int maxChars) {
        MemorySegment bounded = rawPointer.reinterpret((long) maxChars * Character.BYTES);
        int len = 0;
        while (len < maxChars && bounded.getAtIndex(ValueLayout.JAVA_CHAR, len) != 0) {
            len++;
        }
        return readUtf16(bounded, len);
    }

    private static void joinQuietly(Thread thread) {
        if (thread == null) {
            return;
        }
        try {
            thread.join(3000);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class Native {
        private static final Linker LINKER = Linker.nativeLinker();
        private static final SymbolLookup USER32 = SymbolLookup.libraryLookup("user32.dll", Arena.global());
        private static final SymbolLookup KERNEL32 = SymbolLookup.libraryLookup("kernel32.dll", Arena.global());

        private static final StructLayout CALL_STATE_LAYOUT = Linker.Option.captureStateLayout();
        private static final long LAST_ERROR_OFFSET =
            CALL_STATE_LAYOUT.byteOffset(java.lang.foreign.MemoryLayout.PathElement.groupElement("GetLastError"));
        private static final ThreadLocal<Integer> LAST_ERROR = ThreadLocal.withInitial(() -> 0);

        // Win64 MSG struct: HWND(0), UINT message(8), pad(12), WPARAM(16), LPARAM(24), DWORD time(32), POINT(36), lPrivate(44)
        private static final StructLayout MSG_LAYOUT = java.lang.foreign.MemoryLayout.structLayout(
            ValueLayout.ADDRESS.withName("hwnd"),
            ValueLayout.JAVA_INT.withName("message"),
            java.lang.foreign.MemoryLayout.paddingLayout(4),
            ValueLayout.JAVA_LONG.withName("wParam"),
            ValueLayout.JAVA_LONG.withName("lParam"),
            ValueLayout.JAVA_INT.withName("time"),
            ValueLayout.JAVA_INT.withName("ptX"),
            ValueLayout.JAVA_INT.withName("ptY"),
            ValueLayout.JAVA_INT.withName("lPrivate")
        );
        private static final long MSG_OFFSET_MESSAGE = 8L;
        private static final long MSG_OFFSET_WPARAM = 16L;

        private static final FunctionDescriptor WINEVENT_PROC_DESC = FunctionDescriptor.ofVoid(
            ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS,
            ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT
        );

        private static final MethodHandle CREATE_WINDOW_EX_W = downcall(USER32, "CreateWindowExW",
            FunctionDescriptor.of(
                ValueLayout.ADDRESS,
                ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT,
                ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS
            ));
        private static final MethodHandle DESTROY_WINDOW = downcall(USER32, "DestroyWindow",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
        private static final MethodHandle GET_MESSAGE_W = downcall(USER32, "GetMessageW",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT));
        private static final MethodHandle DISPATCH_MESSAGE_W = downcall(USER32, "DispatchMessageW",
            FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));
        private static final MethodHandle POST_MESSAGE_W = downcall(USER32, "PostMessageW",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG));
        private static final MethodHandle POST_QUIT_MESSAGE = downcall(USER32, "PostQuitMessage",
            FunctionDescriptor.ofVoid(ValueLayout.JAVA_INT));
        private static final MethodHandle REGISTER_HOT_KEY = LINKER.downcallHandle(
            USER32.find("RegisterHotKey").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT),
            Linker.Option.captureCallState("GetLastError")
        );
        private static final MethodHandle UNREGISTER_HOT_KEY = downcall(USER32, "UnregisterHotKey",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
        private static final MethodHandle ADD_CLIPBOARD_LISTENER = downcall(USER32, "AddClipboardFormatListener",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
        private static final MethodHandle REMOVE_CLIPBOARD_LISTENER = downcall(USER32, "RemoveClipboardFormatListener",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
        private static final MethodHandle OPEN_CLIPBOARD = downcall(USER32, "OpenClipboard",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
        private static final MethodHandle GET_CLIPBOARD_DATA = downcall(USER32, "GetClipboardData",
            FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
        private static final MethodHandle CLOSE_CLIPBOARD = downcall(USER32, "CloseClipboard",
            FunctionDescriptor.of(ValueLayout.JAVA_INT));
        private static final MethodHandle SET_WIN_EVENT_HOOK = downcall(USER32, "SetWinEventHook",
            FunctionDescriptor.of(
                ValueLayout.ADDRESS,
                ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT
            ));
        private static final MethodHandle UNHOOK_WIN_EVENT = downcall(USER32, "UnhookWinEvent",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
        private static final MethodHandle GET_WINDOW_TEXT_W = downcall(USER32, "GetWindowTextW",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
        private static final MethodHandle GET_WINDOW_THREAD_PROCESS_ID = downcall(USER32, "GetWindowThreadProcessId",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        private static final MethodHandle GLOBAL_LOCK = downcall(KERNEL32, "GlobalLock",
            FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        private static final MethodHandle GLOBAL_UNLOCK = downcall(KERNEL32, "GlobalUnlock",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));

        private static MethodHandle downcall(SymbolLookup lib, String name, FunctionDescriptor desc) {
            return LINKER.downcallHandle(lib.find(name).orElseThrow(), desc);
        }

        private static MemorySegment createWinEventStub(Arena arena, WindowsTriggerMonitor monitor) {
            try {
                MethodHandle target = MethodHandles.lookup().findVirtual(
                    WindowsTriggerMonitor.class,
                    "onWinEvent",
                    MethodType.methodType(
                        void.class,
                        MemorySegment.class, int.class, MemorySegment.class,
                        int.class, int.class, int.class, int.class
                    )
                ).bindTo(monitor);
                return LINKER.upcallStub(target, WINEVENT_PROC_DESC, arena);
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("Cannot bind WinEventProc upcall", failure);
            }
        }

        private static MemorySegment createMessageWindow(MemorySegment className, MemorySegment title) {
            try {
                return (MemorySegment) CREATE_WINDOW_EX_W.invokeExact(
                    0, className, title, 0, 0, 0, 0, 0,
                    HWND_MESSAGE, MemorySegment.NULL, MemorySegment.NULL, MemorySegment.NULL
                );
            } catch (Throwable failure) {
                throw new IllegalStateException("CreateWindowExW failed", failure);
            }
        }

        private static void destroyWindow(MemorySegment window) {
            try {
                int ignored = (int) DESTROY_WINDOW.invokeExact(window);
            } catch (Throwable ignored) {}
        }

        private static int getMessage(MemorySegment msg) {
            try {
                return (int) GET_MESSAGE_W.invokeExact(msg, MemorySegment.NULL, 0, 0);
            } catch (Throwable failure) {
                throw new IllegalStateException("GetMessageW failed", failure);
            }
        }

        private static void dispatchMessage(MemorySegment msg) {
            try {
                long ignored = (long) DISPATCH_MESSAGE_W.invokeExact(msg);
            } catch (Throwable ignored) {}
        }

        private static void postMessage(MemorySegment window, int msg, long wParam, long lParam) {
            try {
                int ignored = (int) POST_MESSAGE_W.invokeExact(window, msg, wParam, lParam);
            } catch (Throwable ignored) {}
        }

        private static void postQuitMessage(int code) {
            try {
                POST_QUIT_MESSAGE.invokeExact(code);
            } catch (Throwable ignored) {}
        }

        private static int registerHotKey(MemorySegment window, int id, int modifiers, int vk) {
            try (var stateArena = Arena.ofConfined()) {
                MemorySegment callState = stateArena.allocate(CALL_STATE_LAYOUT);
                int result = (int) REGISTER_HOT_KEY.invokeExact(callState, window, id, modifiers, vk);
                LAST_ERROR.set(callState.get(ValueLayout.JAVA_INT, LAST_ERROR_OFFSET));
                return result;
            } catch (Throwable failure) {
                throw new IllegalStateException("RegisterHotKey failed", failure);
            }
        }

        private static int lastCapturedError() {
            return LAST_ERROR.get();
        }

        private static void unregisterHotKey(MemorySegment window, int id) {
            try {
                int ignored = (int) UNREGISTER_HOT_KEY.invokeExact(window, id);
            } catch (Throwable ignored) {}
        }

        private static int addClipboardFormatListener(MemorySegment window) {
            try {
                return (int) ADD_CLIPBOARD_LISTENER.invokeExact(window);
            } catch (Throwable failure) {
                throw new IllegalStateException("AddClipboardFormatListener failed", failure);
            }
        }

        private static void removeClipboardFormatListener(MemorySegment window) {
            try {
                int ignored = (int) REMOVE_CLIPBOARD_LISTENER.invokeExact(window);
            } catch (Throwable ignored) {}
        }

        private static int openClipboard(MemorySegment window) {
            try {
                return (int) OPEN_CLIPBOARD.invokeExact(window);
            } catch (Throwable failure) {
                return 0;
            }
        }

        private static MemorySegment getClipboardData(int format) {
            try {
                return (MemorySegment) GET_CLIPBOARD_DATA.invokeExact(format);
            } catch (Throwable failure) {
                return MemorySegment.NULL;
            }
        }

        private static void closeClipboard() {
            try {
                int ignored = (int) CLOSE_CLIPBOARD.invokeExact();
            } catch (Throwable ignored) {}
        }

        private static MemorySegment setWinEventHook(
            int eventMin, int eventMax, MemorySegment hmod, MemorySegment callback,
            int pid, int tid, int flags
        ) {
            try {
                return (MemorySegment) SET_WIN_EVENT_HOOK.invokeExact(
                    eventMin, eventMax, hmod, callback, pid, tid, flags
                );
            } catch (Throwable failure) {
                throw new IllegalStateException("SetWinEventHook failed", failure);
            }
        }

        private static void unhookWinEvent(MemorySegment hook) {
            try {
                int ignored = (int) UNHOOK_WIN_EVENT.invokeExact(hook);
            } catch (Throwable ignored) {}
        }

        private static int getWindowText(MemorySegment window, MemorySegment buffer, int maxChars) {
            try {
                return (int) GET_WINDOW_TEXT_W.invokeExact(window, buffer, maxChars);
            } catch (Throwable failure) {
                return 0;
            }
        }

        private static int getWindowThreadProcessId(MemorySegment window, MemorySegment pidOut) {
            try {
                return (int) GET_WINDOW_THREAD_PROCESS_ID.invokeExact(window, pidOut);
            } catch (Throwable failure) {
                return 0;
            }
        }

        private static MemorySegment globalLock(MemorySegment handle) {
            try {
                return (MemorySegment) GLOBAL_LOCK.invokeExact(handle);
            } catch (Throwable failure) {
                return MemorySegment.NULL;
            }
        }

        private static void globalUnlock(MemorySegment handle) {
            try {
                int ignored = (int) GLOBAL_UNLOCK.invokeExact(handle);
            } catch (Throwable ignored) {}
        }
    }
}
