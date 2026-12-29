package escoria.core;

import escoria.core.HotkeyTrigger.Modifier;
import escoria.core.WindowFocusTrigger.WindowSnapshot;
import java.io.IOException;
import java.nio.file.Path;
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
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Demand-driven Win32 desktop observations using Java 25 FFM. */
final class WindowsDesktopEvents implements DesktopEvents {

    private static final Logger LOG = Logger.getLogger(WindowsDesktopEvents.class.getName());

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
    private static final int ERROR_HOTKEY_ALREADY_REGISTERED = 1409;
    private static final int MAX_CLIPBOARD_CHARS = 262_144;

    private Pump pump;
    private int nextHotkeyId = 1;
    private boolean closed;

    @Override
    public synchronized int registerHotkey(Set<Modifier> modifiers, String key, String label, Runnable onPressed)
        throws IOException {
        Objects.requireNonNull(onPressed, "onPressed");
        int virtualKey = toWin32VirtualKey(key);
        int flags = toWin32Modifiers(modifiers) | MOD_NOREPEAT;
        Pump session = ensurePump();
        try {
            return session.call(() -> {
                int id = -1;
                for (int attempt = 0; attempt < 0xBFFF; attempt++) {
                    int candidate = nextHotkeyId;
                    nextHotkeyId = nextHotkeyId == 0xBFFF ? 1 : nextHotkeyId + 1;
                    if (!session.hotkeys.containsKey(candidate)) {
                        id = candidate;
                        break;
                    }
                }
                if (id < 0) {
                    throw new IOException("Windows hotkey registration IDs exhausted");
                }
                if (Native.registerHotKey(session.hwnd, id, flags, virtualKey) == 0) {
                    int error = Native.lastCapturedError();
                    if (error == ERROR_HOTKEY_ALREADY_REGISTERED) {
                        throw new IOException("Global shortcut '" + label + "' is already in use.");
                    }
                    throw new IOException("Could not register global shortcut '" + label + "' (Win32 error " + error + ").");
                }
                session.hotkeys.put(id, new Registration<>(ignored -> onPressed.run()));
                return id;
            });
        } finally {
            stopIfIdle(session);
        }
    }

    @Override
    public synchronized void unregisterHotkey(int id) {
        remove(session -> {
            Registration<Void> registration = session.hotkeys.remove(id);
            if (registration != null) {
                registration.active = false;
                Native.unregisterHotKey(session.hwnd, id);
            }
        });
    }

    @Override
    public synchronized void addClipboardListener(Consumer<String> listener) throws IOException {
        Objects.requireNonNull(listener, "listener");
        Pump session = ensurePump();
        try {
            session.call(() -> {
                if (session.clipboardListeners.isEmpty()) {
                    if (Native.addClipboardFormatListener(session.hwnd) == 0) {
                        throw new IOException("Could not attach Windows clipboard listener.");
                    }
                    session.clipboardHook = true;
                    session.lastClipboardText = readClipboardText(session.hwnd);
                }
                session.clipboardListeners.putIfAbsent(listener, new Registration<>(listener));
                return null;
            });
        } finally {
            stopIfIdle(session);
        }
    }

    @Override
    public synchronized void removeClipboardListener(Consumer<String> listener) {
        remove(session -> {
            Registration<String> registration = session.clipboardListeners.remove(listener);
            if (registration != null) {
                registration.active = false;
                if (session.clipboardListeners.isEmpty()) {
                    Native.removeClipboardFormatListener(session.hwnd);
                    session.clipboardHook = false;
                    session.lastClipboardText = null;
                }
            }
        });
    }

    @Override
    public synchronized void addWindowFocusListener(Consumer<WindowSnapshot> listener) throws IOException {
        Objects.requireNonNull(listener, "listener");
        Pump session = ensurePump();
        try {
            session.call(() -> {
                if (session.windowListeners.isEmpty()) {
                    MemorySegment hook = Native.setWinEventHook(
                        EVENT_SYSTEM_FOREGROUND, EVENT_SYSTEM_FOREGROUND, MemorySegment.NULL,
                        session.winEventStub, 0, 0, WINEVENT_OUTOFCONTEXT
                    );
                    if (hook.equals(MemorySegment.NULL)) {
                        throw new IOException("Could not attach Windows foreground-window hook.");
                    }
                    session.winEventHook = hook;
                }
                session.windowListeners.putIfAbsent(listener, new Registration<>(listener));
                return null;
            });
        } finally {
            stopIfIdle(session);
        }
    }

    @Override
    public synchronized void removeWindowFocusListener(Consumer<WindowSnapshot> listener) {
        remove(session -> {
            Registration<WindowSnapshot> registration = session.windowListeners.remove(listener);
            if (registration != null) {
                registration.active = false;
                if (session.windowListeners.isEmpty()) {
                    Native.unhookWinEvent(session.winEventHook);
                    session.winEventHook = MemorySegment.NULL;
                }
            }
        });
    }

    private void remove(Consumer<Pump> action) {
        Pump session = pump;
        if (session == null) {
            return;
        }
        try {
            session.call(() -> {
                action.accept(session);
                return null;
            });
        } catch (IOException | RuntimeException failure) {
            LOG.log(Level.WARNING, "Could not remove native desktop registration", failure);
        } finally {
            stopIfIdle(session);
        }
    }

    @Override
    public synchronized boolean isActive() {
        return pump != null && pump.thread.isAlive();
    }

    @Override
    public synchronized void close() {
        closed = true;
        if (pump != null) {
            stopPump(pump);
        }
    }

    private Pump ensurePump() throws IOException {
        if (closed) {
            throw new IllegalStateException("DesktopEvents is closed");
        }
        if (pump != null && pump.thread.isAlive()) {
            return pump;
        }
        Pump session = new Pump();
        pump = session;
        session.thread.start();
        try {
            session.await(session.ready);
            return session;
        } catch (IOException | RuntimeException | Error failure) {
            stopPump(session);
            throw failure;
        }
    }

    private void stopIfIdle(Pump session) {
        try {
            if (session.call(session::isIdle)) {
                stopPump(session);
            }
        } catch (IOException | RuntimeException failure) {
            stopPump(session);
            LOG.log(Level.WARNING, "Native desktop monitor stopped", failure);
        }
    }

    private void stopPump(Pump session) {
        session.stopRequested = true;
        MemorySegment window = session.hwnd;
        if (!window.equals(MemorySegment.NULL)) {
            Native.postMessage(window, WM_APP_SHUTDOWN, 0L, 0L);
        }

        // The pump never acquires the owning monitor's lock or runs listener code.
        // Wait for this window's hooks to be released before starting another pump.
        boolean interrupted = false;
        while (session.thread.isAlive()) {
            try {
                session.thread.join();
            } catch (InterruptedException caught) {
                interrupted = true;
            }
        }
        if (pump == session) {
            pump = null;
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class Registration<T> {
        final Consumer<T> callback;
        volatile boolean active = true;

        Registration(Consumer<T> callback) {
            this.callback = callback;
        }

        void dispatch(T value, ExecutorService executor) {
            executor.execute(() -> {
                if (active) {
                    try {
                        callback.accept(value);
                    } catch (RuntimeException failure) {
                        LOG.log(Level.WARNING, "Native desktop listener failed", failure);
                    }
                }
            });
        }
    }

    private static final class Pump {
        final Thread thread = Thread.ofPlatform().daemon().name("escoria-os-triggers").unstarted(this::run);
        final CompletableFuture<Void> ready = new CompletableFuture<>();
        final CompletableFuture<Void> terminated = new CompletableFuture<>();
        final ConcurrentLinkedQueue<Runnable> tasks = new ConcurrentLinkedQueue<>();
        final ExecutorService events = Executors.newSingleThreadExecutor(
            runnable -> Thread.ofPlatform().daemon().name("escoria-os-trigger-events").unstarted(runnable));
        final Map<Integer, Registration<Void>> hotkeys = new LinkedHashMap<>();
        final Map<Consumer<String>, Registration<String>> clipboardListeners = new LinkedHashMap<>();
        final Map<Consumer<WindowSnapshot>, Registration<WindowSnapshot>> windowListeners = new LinkedHashMap<>();

        volatile MemorySegment hwnd = MemorySegment.NULL;
        volatile boolean stopRequested;
        boolean clipboardHook;
        MemorySegment winEventHook = MemorySegment.NULL;
        MemorySegment winEventStub = MemorySegment.NULL;
        String lastClipboardText;

        boolean isIdle() {
            return hotkeys.isEmpty() && clipboardListeners.isEmpty() && windowListeners.isEmpty();
        }

        <T> T call(Callable<T> action) throws IOException {
            if (!thread.isAlive() || hwnd.equals(MemorySegment.NULL)) {
                throw new IOException("Native desktop monitor has stopped.");
            }
            var future = new CompletableFuture<T>();
            Runnable task = () -> {
                try {
                    future.complete(action.call());
                } catch (Throwable failure) {
                    future.completeExceptionally(failure);
                }
            };
            tasks.add(task);
            if (!Native.postMessage(hwnd, WM_APP_TASK, 0L, 0L) && tasks.remove(task)) {
                throw new IOException("Could not post a task to the native desktop monitor.");
            }
            return await(future);
        }

        <T> T await(CompletableFuture<T> future) throws IOException {
            boolean interrupted = false;
            CompletableFuture<Object> completion = CompletableFuture.anyOf(future, terminated);
            try {
                while (true) {
                    try {
                        completion.get();
                        return future.get();
                    } catch (InterruptedException caught) {
                        // An admitted native registration must finish before the caller can roll back.
                        interrupted = true;
                    } catch (ExecutionException failed) {
                        Throwable cause = failed.getCause();
                        if (cause instanceof IOException io) throw io;
                        if (cause instanceof RuntimeException runtime) throw runtime;
                        if (cause instanceof LinkageError linkage) throw new IOException("Windows native interface is unavailable.", linkage);
                        if (cause instanceof Error error) throw error;
                        throw new IOException(cause.getMessage(), cause);
                    }
                }
            } finally {
                if (interrupted) Thread.currentThread().interrupt();
            }
        }

        void run() {
            try (var arena = Arena.ofConfined()) {
                MemorySegment window = Native.createMessageWindow(
                    allocUtf16(arena, "STATIC"), allocUtf16(arena, "escorIA-os-triggers"));
                if (window.equals(MemorySegment.NULL)) {
                    throw new IOException("CreateWindowExW returned NULL");
                }
                hwnd = window;
                try {
                    winEventStub = Native.createWinEventStub(arena, this);
                    MemorySegment msg = arena.allocate(Native.MSG_LAYOUT);
                    ready.complete(null);
                    while (!stopRequested) {
                        int result = Native.getMessage(msg);
                        if (result <= 0) break;
                        int message = msg.get(ValueLayout.JAVA_INT, Native.MSG_OFFSET_MESSAGE);
                        if (message == WM_APP_TASK) {
                            Runnable task;
                            while ((task = tasks.poll()) != null) task.run();
                        } else if (message == WM_APP_SHUTDOWN) {
                            break;
                        } else if (message == WM_HOTKEY) {
                            int hotkeyId = (int) msg.get(ValueLayout.JAVA_LONG, Native.MSG_OFFSET_WPARAM);
                            Registration<Void> registration = hotkeys.get(hotkeyId);
                            if (registration != null) registration.dispatch(null, events);
                        } else if (message == WM_CLIPBOARDUPDATE) {
                            dispatchClipboardUpdate(window);
                        } else {
                            Native.dispatchMessage(msg);
                        }
                    }
                } finally {
                    if (!winEventHook.equals(MemorySegment.NULL)) Native.unhookWinEvent(winEventHook);
                    if (clipboardHook) Native.removeClipboardFormatListener(window);
                    hotkeys.forEach((id, registration) -> {
                        registration.active = false;
                        Native.unregisterHotKey(window, id);
                    });
                    clipboardListeners.values().forEach(registration -> registration.active = false);
                    windowListeners.values().forEach(registration -> registration.active = false);
                    Native.destroyWindow(window);
                }
            } catch (Throwable failure) {
                if (!ready.completeExceptionally(failure)) {
                    LOG.log(Level.WARNING, "Native desktop monitor stopped unexpectedly", failure);
                }
            } finally {
                hwnd = MemorySegment.NULL;
                events.shutdown();
                terminated.completeExceptionally(new IOException("Native desktop monitor stopped."));
            }
        }

        void dispatchClipboardUpdate(MemorySegment window) {
            String text = readClipboardText(window);
            if (Objects.equals(text, lastClipboardText)) {
                return;
            }
            lastClipboardText = text;
            if (text != null && !text.isEmpty()) {
                clipboardListeners.values().forEach(registration -> registration.dispatch(text, events));
            }
        }

        // Invoked through the FFM upcall on the pump thread. No exception may cross the upcall.
        @SuppressWarnings("unused")
        private void onWinEvent(MemorySegment hook, int event, MemorySegment targetHwnd,
                                int idObject, int idChild, int idEventThread, int dwmsEventTime) {
            if (event != EVENT_SYSTEM_FOREGROUND || targetHwnd.equals(MemorySegment.NULL) || windowListeners.isEmpty()) {
                return;
            }
            try {
                WindowSnapshot snapshot = inspectWindow(targetHwnd);
                if (snapshot != null) {
                    windowListeners.values().forEach(registration -> registration.dispatch(snapshot, events));
                }
            } catch (Throwable failure) {
                LOG.log(Level.WARNING, "Could not observe the Windows foreground window", failure);
            }
        }
    }

    private static int toWin32Modifiers(Set<Modifier> modifiers) {
        int flags = 0;
        for (Modifier mod : modifiers) {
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
                int length = (int) Math.min(Native.globalSize(handle) / Character.BYTES, MAX_CLIPBOARD_CHARS);
                return readNullTerminatedUtf16(locked, length);
            } finally {
                Native.globalUnlock(handle);
            }
        } finally {
            Native.closeClipboard();
        }
    }

    private static WindowSnapshot inspectWindow(MemorySegment targetHwnd) {
        if (targetHwnd == null || targetHwnd.equals(MemorySegment.NULL)) {
            return null;
        }
        try (var arena = Arena.ofConfined()) {
            if (Native.isWindow(targetHwnd) == 0 || Native.isWindowVisible(targetHwnd) == 0) {
                return null;
            }
            MemorySegment ownerPid = arena.allocate(ValueLayout.JAVA_INT);
            if (Native.getWindowThreadProcessId(targetHwnd, ownerPid) == 0) {
                return null;
            }
            long pid = Integer.toUnsignedLong(ownerPid.get(ValueLayout.JAVA_INT, 0));
            if (pid == 0) {
                return null;
            }
            MemorySegment titleBuf = arena.allocate(2048L * Character.BYTES, Character.BYTES);
            int len = Native.getWindowText(targetHwnd, titleBuf, 2048);
            String title = len > 0 ? readUtf16(titleBuf, len) : "";
            String proc = ProcessHandle.of(pid)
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
            return new WindowSnapshot(targetHwnd.address(), pid, title, proc);
        }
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
        private static final long MSG_OFFSET_MESSAGE =
            MSG_LAYOUT.byteOffset(java.lang.foreign.MemoryLayout.PathElement.groupElement("message"));
        private static final long MSG_OFFSET_WPARAM =
            MSG_LAYOUT.byteOffset(java.lang.foreign.MemoryLayout.PathElement.groupElement("wParam"));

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
        private static final MethodHandle IS_WINDOW = downcall(USER32, "IsWindow",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
        private static final MethodHandle IS_WINDOW_VISIBLE = downcall(USER32, "IsWindowVisible",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
        private static final MethodHandle GET_WINDOW_THREAD_PROCESS_ID = downcall(USER32, "GetWindowThreadProcessId",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        private static final MethodHandle GET_WINDOW_TEXT_W = downcall(USER32, "GetWindowTextW",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
        private static final MethodHandle GLOBAL_LOCK = downcall(KERNEL32, "GlobalLock",
            FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        private static final MethodHandle GLOBAL_SIZE = downcall(KERNEL32, "GlobalSize",
            FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));
        private static final MethodHandle GLOBAL_UNLOCK = downcall(KERNEL32, "GlobalUnlock",
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));

        private static MethodHandle downcall(SymbolLookup lib, String name, FunctionDescriptor desc) {
            return LINKER.downcallHandle(lib.find(name).orElseThrow(), desc);
        }

        private static MemorySegment createWinEventStub(Arena arena, Pump monitor) {
            try {
                MethodHandle target = MethodHandles.lookup().findVirtual(
                    Pump.class,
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

        private static boolean postMessage(MemorySegment window, int msg, long wParam, long lParam) {
            try {
                return (int) POST_MESSAGE_W.invokeExact(window, msg, wParam, lParam) != 0;
            } catch (Throwable ignored) { return false; }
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

        private static MemorySegment globalLock(MemorySegment handle) {
            try {
                return (MemorySegment) GLOBAL_LOCK.invokeExact(handle);
            } catch (Throwable failure) {
                return MemorySegment.NULL;
            }
        }

        private static long globalSize(MemorySegment handle) {
            try {
                return (long) GLOBAL_SIZE.invokeExact(handle);
            } catch (Throwable failure) {
                return 0L;
            }
        }

        private static void globalUnlock(MemorySegment handle) {
            try {
                int ignored = (int) GLOBAL_UNLOCK.invokeExact(handle);
            } catch (Throwable ignored) {}
        }

        private static int isWindow(MemorySegment hwnd) {
            try {
                return (int) IS_WINDOW.invokeExact(hwnd);
            } catch (Throwable failure) {
                return 0;
            }
        }

        private static int isWindowVisible(MemorySegment hwnd) {
            try {
                return (int) IS_WINDOW_VISIBLE.invokeExact(hwnd);
            } catch (Throwable failure) {
                return 0;
            }
        }

        private static int getWindowThreadProcessId(MemorySegment hwnd, MemorySegment pidOut) {
            try {
                return (int) GET_WINDOW_THREAD_PROCESS_ID.invokeExact(hwnd, pidOut);
            } catch (Throwable failure) {
                return 0;
            }
        }

        private static int getWindowText(MemorySegment hwnd, MemorySegment buffer, int capacity) {
            try {
                return (int) GET_WINDOW_TEXT_W.invokeExact(hwnd, buffer, capacity);
            } catch (Throwable failure) {
                return 0;
            }
        }
    }
}
