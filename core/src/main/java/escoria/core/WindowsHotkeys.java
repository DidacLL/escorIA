package escoria.core;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.VarHandle;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

/**
 * Instance-scoped Win32 {@code RegisterHotKey} message loop owned by {@link TriggerRegistry}.
 *
 * <p>Uses Java 25 FFM {@link StructLayout} for Win32 {@code MSG}, captures {@code GetLastError}
 * on registration failure, executes unregister synchronously on the message thread, and dispatches
 * hotkey callbacks off the Win32 message thread so Operation constructors never stall hotkey I/O.
 */
final class WindowsHotkeys implements AutoCloseable {

    private static final Logger logger = Logger.getLogger(WindowsHotkeys.class.getName());

    private static final int WM_QUIT = 0x0012;
    private static final int WM_HOTKEY = 0x0312;
    private static final int WM_APP = 0x8000;
    private static final int PM_NOREMOVE = 0x0000;

    static boolean isSupported() {
        return System.getProperty("os.name", "").startsWith("Windows");
    }

    private static final class Native {
        private static final StructLayout MSG_LAYOUT = MemoryLayout.structLayout(
            ADDRESS.withName("hwnd"),
            JAVA_INT.withName("message"),
            MemoryLayout.paddingLayout(4),
            JAVA_LONG.withName("wParam"),
            JAVA_LONG.withName("lParam"),
            JAVA_INT.withName("time"),
            JAVA_INT.withName("ptX"),
            JAVA_INT.withName("ptY"),
            MemoryLayout.paddingLayout(4)
        );
        private static final VarHandle MSG_MESSAGE =
            MSG_LAYOUT.varHandle(MemoryLayout.PathElement.groupElement("message"));
        private static final VarHandle MSG_WPARAM =
            MSG_LAYOUT.varHandle(MemoryLayout.PathElement.groupElement("wParam"));

        private static final StructLayout CALL_STATE_LAYOUT = Linker.Option.captureStateLayout();
        private static final VarHandle LAST_ERROR =
            CALL_STATE_LAYOUT.varHandle(MemoryLayout.PathElement.groupElement("GetLastError"));

        private static final Linker LINKER = Linker.nativeLinker();
        private static final SymbolLookup USER32 = SymbolLookup.libraryLookup("user32.dll", Arena.global());
        private static final SymbolLookup KERNEL32 = SymbolLookup.libraryLookup("kernel32.dll", Arena.global());

        private static final MethodHandle GET_CURRENT_THREAD_ID = LINKER.downcallHandle(
            KERNEL32.find("GetCurrentThreadId").orElseThrow(),
            FunctionDescriptor.of(JAVA_INT)
        );
        private static final MethodHandle REGISTER_HOTKEY = LINKER.downcallHandle(
            USER32.find("RegisterHotKey").orElseThrow(),
            FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT),
            Linker.Option.captureCallState("GetLastError")
        );
        private static final MethodHandle UNREGISTER_HOTKEY = bindUser32(
            "UnregisterHotKey", JAVA_INT, ADDRESS, JAVA_INT);
        private static final MethodHandle PEEK_MESSAGE = bindUser32(
            "PeekMessageW", JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT);
        private static final MethodHandle GET_MESSAGE = bindUser32(
            "GetMessageW", JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, JAVA_INT);
        private static final MethodHandle POST_THREAD_MESSAGE = bindUser32(
            "PostThreadMessageW", JAVA_INT, JAVA_INT, JAVA_INT, JAVA_LONG, JAVA_LONG);

        private static MethodHandle bindUser32(String name, MemoryLayout result, MemoryLayout... params) {
            return LINKER.downcallHandle(USER32.find(name).orElseThrow(), FunctionDescriptor.of(result, params));
        }
    }

    private final AtomicInteger nextId = new AtomicInteger(1);
    private final Map<Integer, Runnable> callbacks = new ConcurrentHashMap<>();
    private final ConcurrentLinkedQueue<Runnable> commands = new ConcurrentLinkedQueue<>();
    private final CountDownLatch ready = new CountDownLatch(1);
    private final AtomicBoolean closed = new AtomicBoolean();
    private volatile int nativeThreadId;
    private final Thread thread;

    WindowsHotkeys() throws IOException {
        if (!isSupported()) {
            throw new UnsupportedOperationException("Global hotkeys are only supported on Windows.");
        }
        this.thread = Thread.ofPlatform().name("trigger-hotkey-loop").daemon(true).start(this::runLoop);
        try {
            if (!ready.await(5, TimeUnit.SECONDS) || nativeThreadId == 0) {
                close();
                throw new IOException("Could not initialize Windows hotkey message loop.");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            close();
            throw new IOException("Interrupted starting Windows hotkey loop.", interrupted);
        }
    }

    AutoCloseable register(HotkeyTrigger.ParsedShortcut shortcut, Runnable onPressed) throws IOException {
        int id = nextId.getAndIncrement();
        var result = new CompletableFuture<Integer>();
        enqueue(() -> {
            try (var callArena = Arena.ofConfined()) {
                MemorySegment callState = callArena.allocate(Native.CALL_STATE_LAYOUT);
                int ok = (int) Native.REGISTER_HOTKEY.invokeExact(
                    callState, MemorySegment.NULL, id, shortcut.modifiers(), shortcut.virtualKey()
                );
                if (ok != 0) {
                    callbacks.put(id, onPressed);
                    result.complete(0);
                } else {
                    int err = (int) Native.LAST_ERROR.get(callState, 0L);
                    result.complete(err != 0 ? err : -1);
                }
            } catch (Throwable failure) {
                result.completeExceptionally(failure);
            }
        });
        try {
            int winError = result.get(5, TimeUnit.SECONDS);
            if (winError != 0) {
                throw new IOException("Windows RegisterHotKey failed (GetLastError=" + winError + ") for " + shortcut);
            }
        } catch (IOException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new IOException("Failed to register global hotkey " + shortcut, failure);
        }

        var handleClosed = new AtomicBoolean();
        return () -> {
            if (handleClosed.compareAndSet(false, true)) {
                unregister(id);
            }
        };
    }

    private void unregister(int id) {
        if (closed.get() || !callbacks.containsKey(id)) {
            return;
        }
        var done = new CompletableFuture<Void>();
        enqueue(() -> {
            try {
                if (callbacks.remove(id) != null) {
                    int ignored = (int) Native.UNREGISTER_HOTKEY.invokeExact(MemorySegment.NULL, id);
                }
            } catch (Throwable ignored) {
                // Best-effort cleanup on loop thread.
            } finally {
                done.complete(null);
            }
        });
        try {
            done.get(3, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            callbacks.remove(id);
        } catch (Exception ignored) {
            callbacks.remove(id);
        }
    }

    boolean isEmpty() {
        return callbacks.isEmpty();
    }

    private void enqueue(Runnable command) {
        commands.add(command);
        int tid = nativeThreadId;
        if (tid != 0 && !closed.get()) {
            try {
                int posted = (int) Native.POST_THREAD_MESSAGE.invokeExact(tid, WM_APP, 0L, 0L);
                if (posted == 0) {
                    logger.fine("PostThreadMessageW(WM_APP) returned 0 for hotkey thread " + tid);
                }
            } catch (Throwable ignored) {
                // Loop already terminating.
            }
        }
    }

    private void runLoop() {
        try (var arena = Arena.ofConfined()) {
            MemorySegment msg = arena.allocate(Native.MSG_LAYOUT);
            int ignoredPeek = (int) Native.PEEK_MESSAGE.invokeExact(msg, MemorySegment.NULL, 0, 0, PM_NOREMOVE);
            nativeThreadId = (int) Native.GET_CURRENT_THREAD_ID.invokeExact();
            ready.countDown();

            while (!closed.get()) {
                drainCommands();
                int status = (int) Native.GET_MESSAGE.invokeExact(msg, MemorySegment.NULL, 0, 0);
                if (status <= 0) {
                    break;
                }
                int message = (int) Native.MSG_MESSAGE.get(msg, 0L);
                if (message == WM_APP) {
                    drainCommands();
                } else if (message == WM_HOTKEY) {
                    int hotkeyId = (int) (long) Native.MSG_WPARAM.get(msg, 0L);
                    Runnable callback = callbacks.get(hotkeyId);
                    if (callback != null) {
                        // Dispatch off the Win32 message thread so Operation constructors never stall hotkeys.
                        Thread.ofPlatform().daemon(true).name("hotkey-dispatch-" + hotkeyId).start(() -> {
                            try {
                                callback.run();
                            } catch (RuntimeException failure) {
                                logger.log(Level.WARNING, "Hotkey trigger callback failed", failure);
                            }
                        });
                    }
                }
            }

            for (Integer id : new ArrayList<>(callbacks.keySet())) {
                try {
                    int ignored = (int) Native.UNREGISTER_HOTKEY.invokeExact(MemorySegment.NULL, id);
                } catch (Throwable ignored) {
                    // Best-effort cleanup.
                }
            }
            callbacks.clear();
        } catch (Throwable failure) {
            ready.countDown();
            logger.log(Level.WARNING, "Windows hotkey loop terminated unexpectedly", failure);
        }
    }

    private void drainCommands() {
        Runnable cmd;
        while ((cmd = commands.poll()) != null) {
            try {
                cmd.run();
            } catch (RuntimeException failure) {
                logger.log(Level.WARNING, "Hotkey command failed", failure);
            }
        }
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        int tid = nativeThreadId;
        if (tid != 0) {
            try {
                int posted = (int) Native.POST_THREAD_MESSAGE.invokeExact(tid, WM_QUIT, 0L, 0L);
                if (posted == 0) {
                    logger.warning("PostThreadMessageW(WM_QUIT) failed for hotkey thread " + tid);
                }
            } catch (Throwable ignored) {
                // Best-effort shutdown.
            }
        }
        boolean interrupted = false;
        long deadline = System.currentTimeMillis() + 3000L;
        while (thread.isAlive() && System.currentTimeMillis() < deadline) {
            try {
                thread.join(250);
            } catch (InterruptedException caught) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
