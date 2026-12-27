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
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

/**
 * Shared lazy Win32 {@code RegisterHotKey} message loop for {@link HotkeyTrigger}.
 *
 * <p>Uses Java 25 FFM {@link StructLayout} for the Win32 {@code MSG} struct and starts its single
 * platform thread only while at least one {@code HotkeyTrigger} is enabled on Windows.
 */
final class WindowsHotkeys {

    private static final Logger logger = Logger.getLogger(WindowsHotkeys.class.getName());
    private static final Object LOCK = new Object();
    private static Loop sharedLoop;

    private WindowsHotkeys() {}

    static AutoCloseable register(HotkeyTrigger.ParsedShortcut shortcut, Runnable onPressed) throws IOException {
        if (!isWindows()) {
            logger.warning("Global hotkeys are only supported on Windows; ignoring " + shortcut);
            return () -> {};
        }
        synchronized (LOCK) {
            if (sharedLoop == null) {
                sharedLoop = new Loop();
            }
            var loop = sharedLoop;
            var handle = loop.register(shortcut, onPressed);
            return () -> {
                synchronized (LOCK) {
                    handle.close();
                    if (sharedLoop != null && sharedLoop.isEmpty()) {
                        sharedLoop.close();
                        sharedLoop = null;
                    }
                }
            };
        }
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    private static final class Loop {
        private static final int WM_QUIT = 0x0012;
        private static final int WM_HOTKEY = 0x0312;
        private static final int WM_APP = 0x8000;
        private static final int PM_NOREMOVE = 0x0000;

        // Win32 MSG struct: HWND hwnd; UINT message; (4B pad on 64-bit) WPARAM wParam; LPARAM lParam; DWORD time; POINT pt;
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

        private static final Linker LINKER = Linker.nativeLinker();
        private static final SymbolLookup USER32 = SymbolLookup.libraryLookup("user32.dll", Arena.global());
        private static final SymbolLookup KERNEL32 = SymbolLookup.libraryLookup("kernel32.dll", Arena.global());

        private static final MethodHandle GET_CURRENT_THREAD_ID = LINKER.downcallHandle(
            KERNEL32.find("GetCurrentThreadId").orElseThrow(),
            FunctionDescriptor.of(JAVA_INT)
        );
        private static final MethodHandle REGISTER_HOTKEY = bindUser32("RegisterHotKey",
            JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT);
        private static final MethodHandle UNREGISTER_HOTKEY = bindUser32("UnregisterHotKey",
            JAVA_INT, ADDRESS, JAVA_INT);
        private static final MethodHandle PEEK_MESSAGE = bindUser32("PeekMessageW",
            JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT);
        private static final MethodHandle GET_MESSAGE = bindUser32("GetMessageW",
            JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, JAVA_INT);
        private static final MethodHandle POST_THREAD_MESSAGE = bindUser32("PostThreadMessageW",
            JAVA_INT, JAVA_INT, JAVA_INT, JAVA_LONG, JAVA_LONG);

        private final AtomicInteger nextId = new AtomicInteger(1);
        private final Map<Integer, Runnable> callbacks = new ConcurrentHashMap<>();
        private final ConcurrentLinkedQueue<Runnable> commands = new ConcurrentLinkedQueue<>();
        private final CountDownLatch ready = new CountDownLatch(1);
        private volatile int nativeThreadId;
        private final Thread thread;

        Loop() throws IOException {
            this.thread = Thread.ofPlatform().name("trigger-hotkey-loop").start(this::runLoop);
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
            var result = new CompletableFuture<Boolean>();
            enqueue(() -> {
                try {
                    int ok = (int) REGISTER_HOTKEY.invokeExact(
                        MemorySegment.NULL, id, shortcut.modifiers(), shortcut.virtualKey()
                    );
                    if (ok != 0) {
                        callbacks.put(id, onPressed);
                        result.complete(true);
                    } else {
                        result.complete(false);
                    }
                } catch (Throwable failure) {
                    result.completeExceptionally(failure);
                }
            });
            try {
                if (!Boolean.TRUE.equals(result.get(5, TimeUnit.SECONDS))) {
                    throw new IOException("Windows could not register global hotkey (may already be in use): " + shortcut);
                }
            } catch (IOException failure) {
                throw failure;
            } catch (Exception failure) {
                throw new IOException("Failed to register global hotkey " + shortcut, failure);
            }
            return () -> unregister(id);
        }

        private void unregister(int id) {
            if (callbacks.remove(id) == null) {
                return;
            }
            enqueue(() -> {
                try {
                    int ignored = (int) UNREGISTER_HOTKEY.invokeExact(MemorySegment.NULL, id);
                } catch (Throwable ignored) {
                    // Best-effort cleanup.
                }
            });
        }

        boolean isEmpty() {
            return callbacks.isEmpty();
        }

        private void enqueue(Runnable command) {
            commands.add(command);
            int tid = nativeThreadId;
            if (tid != 0) {
                try {
                    int ignored = (int) POST_THREAD_MESSAGE.invokeExact(tid, WM_APP, 0L, 0L);
                } catch (Throwable ignored) {
                    // Loop already shutting down.
                }
            }
        }

        private void runLoop() {
            try (var arena = Arena.ofConfined()) {
                MemorySegment msg = arena.allocate(MSG_LAYOUT);
                int ignoredPeek = (int) PEEK_MESSAGE.invokeExact(msg, MemorySegment.NULL, 0, 0, PM_NOREMOVE);
                nativeThreadId = (int) GET_CURRENT_THREAD_ID.invokeExact();
                ready.countDown();

                while (true) {
                    drainCommands();
                    int status = (int) GET_MESSAGE.invokeExact(msg, MemorySegment.NULL, 0, 0);
                    if (status <= 0) {
                        break;
                    }
                    int message = (int) MSG_MESSAGE.get(msg, 0L);
                    if (message == WM_APP) {
                        drainCommands();
                    } else if (message == WM_HOTKEY) {
                        int hotkeyId = (int) (long) MSG_WPARAM.get(msg, 0L);
                        Runnable callback = callbacks.get(hotkeyId);
                        if (callback != null) {
                            try {
                                callback.run();
                            } catch (RuntimeException failure) {
                                logger.log(Level.WARNING, "Hotkey trigger callback failed", failure);
                            }
                        }
                    }
                }

                for (Integer id : new ArrayList<>(callbacks.keySet())) {
                    try {
                        int ignored = (int) UNREGISTER_HOTKEY.invokeExact(MemorySegment.NULL, id);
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

        void close() {
            int tid = nativeThreadId;
            if (tid != 0) {
                try {
                    int ignored = (int) POST_THREAD_MESSAGE.invokeExact(tid, WM_QUIT, 0L, 0L);
                } catch (Throwable ignored) {
                    // Best-effort shutdown.
                }
            }
            boolean interrupted = false;
            while (thread.isAlive()) {
                try {
                    thread.join(3000);
                    if (thread.isAlive()) {
                        thread.interrupt();
                        break;
                    }
                } catch (InterruptedException caught) {
                    interrupted = true;
                }
            }
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }

        private static MethodHandle bindUser32(String name, MemoryLayout result, MemoryLayout... params) {
            return LINKER.downcallHandle(USER32.find(name).orElseThrow(), FunctionDescriptor.of(result, params));
        }
    }
}
