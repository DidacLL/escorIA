package escoria.core;

import escoria.protocol.CoreClient;
import escoria.toolkit.DesktopSelection;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

@Tag("local")
class OsAndScheduleTriggersTest {

    public static final class EchoText extends Operation<String, String> {
        static final CopyOnWriteArrayList<String> RECEIVED = new CopyOnWriteArrayList<>();

        public EchoText(Core core) {
            super(core);
        }

        @Override
        protected String execute(String input, Consumer<String> publish) {
            RECEIVED.add(input == null ? "<null>" : input);
            return input;
        }
    }

    public record WindowInput(Long windowHandle, Long processId, String windowTitle, String processName) {}

    public static final class RecordWindow extends Operation<WindowInput, WindowInput> {
        static final CopyOnWriteArrayList<WindowInput> RECEIVED = new CopyOnWriteArrayList<>();

        public RecordWindow(Core core) {
            super(core);
        }

        @Override
        protected WindowInput execute(WindowInput input, Consumer<WindowInput> publish) {
            RECEIVED.add(input);
            return input;
        }
    }

    public record ConfiguredWindowInput(String area, Long windowHandle, Long processId, String windowTitle, String processName) {}

    public static final class RecordConfiguredWindow extends Operation<ConfiguredWindowInput, ConfiguredWindowInput> {
        static final CopyOnWriteArrayList<ConfiguredWindowInput> RECEIVED = new CopyOnWriteArrayList<>();

        public RecordConfiguredWindow(Core core) {
            super(core);
        }

        @Override
        protected ConfiguredWindowInput execute(ConfiguredWindowInput input, Consumer<ConfiguredWindowInput> publish) {
            RECEIVED.add(input);
            return input;
        }
    }

    public record SelectionInput(String filePath, String language) {}

    public static final class RecordSelection extends Operation<SelectionInput, SelectionInput> {
        static volatile SelectionInput received;

        public RecordSelection(Core core) {
            super(core);
        }

        @Override
        protected SelectionInput execute(SelectionInput input, Consumer<SelectionInput> publish) {
            received = input;
            return input;
        }
    }

    public static final class FlakyConstructor extends Operation<Void, Void> {
        static final AtomicInteger attempts = new AtomicInteger();
        static volatile CountDownLatch completed;

        public FlakyConstructor(Core core) {
            super(core);
            if (attempts.incrementAndGet() == 1) {
                throw new IllegalStateException("Transient constructor failure");
            }
        }

        @Override
        protected Void execute(Void input, Consumer<Void> publish) {
            completed.countDown();
            return null;
        }
    }

    public static final class BlockingRoutine extends Operation<Void, String> {
        static volatile CountDownLatch startedLatch;
        static volatile CountDownLatch stoppedLatch;

        public BlockingRoutine(Core core) {
            super(core);
        }

        @Override
        protected String execute(Void input, Consumer<String> publish) {
            if (startedLatch != null) startedLatch.countDown();
            try {
                Thread.sleep(30_000);
                return "completed";
            } catch (InterruptedException interrupted) {
                if (stoppedLatch != null) stoppedLatch.countDown();
                return "stopped";
            }
        }
    }

    @Test
    void coreDeclaresLifecycleEventsAndStartsZeroNativeThreads(@TempDir Path root) throws Exception {
        var core = new Core(root);
        core.start();
        try {
            assertFalse(Files.exists(root.resolve("configuration").resolve("escoria.properties")));
            assertFalse(core.getDesktopTriggerMonitor().isActive(),
                "Native monitor thread must NOT start when zero OS triggers are enabled");
            assertFalse(core.getTriggerRegistry().isSchedulerRunning(),
                "Scheduler thread must NOT start when zero ScheduleTriggers are enabled");

            var declaredNames = core.getDeclaredEvents().stream().map(DeclaredEvent::name).toList();
            assertTrue(declaredNames.contains(Core.EVENT_CORE_STARTUP));
            assertTrue(declaredNames.contains(Core.EVENT_CORE_SHUTDOWN));

            var types = core.getTriggerTypes().keySet();
            assertTrue(types.contains(HotkeyTrigger.class.getName()));
            assertTrue(types.contains(ContextMenuTrigger.class.getName()));
            assertTrue(types.contains(ClipboardTrigger.class.getName()));
            assertTrue(types.contains(WindowFocusTrigger.class.getName()));
            assertTrue(types.contains(ScheduleTrigger.class.getName()));
            assertTrue(types.contains(DirectoryTrigger.class.getName()));
            assertTrue(types.contains(EventTrigger.class.getName()));
        } finally {
            core.stop();
        }
    }

    @Test
    void coreStartupEventTriggerFiresAutomaticallyOnRestart(@TempDir Path root) throws Exception {
        EchoText.RECEIVED.clear();
        var first = new Core(root);
        first.start();
        try {
            first.createTrigger(
                EventTrigger.class.getName(),
                "On startup",
                EchoText.class.getName(),
                "booted!",
                new EventTrigger.Config(Core.EVENT_CORE_STARTUP),
                true
            );
        } finally {
            first.stop();
        }

        var second = new Core(root);
        second.start();
        try {
            long deadline = System.currentTimeMillis() + 5000;
            while (!EchoText.RECEIVED.contains("booted!") && System.currentTimeMillis() < deadline) {
                Thread.sleep(25);
            }
            assertTrue(EchoText.RECEIVED.contains("booted!"));
        } finally {
            second.stop();
        }
    }

    @Test
    void hotkeyParsingAndToggleModeStartAndStopActiveRun(@TempDir Path root) throws Exception {
        var parsed = HotkeyTrigger.parseShortcut("ctrl + alt + shift + f12");
        assertEquals("Ctrl+Alt+Shift+F12", parsed.canonical());
        assertEquals("Meta+PageUp", HotkeyTrigger.parseShortcut("Win+Page Up").canonical());
        assertEquals("Meta+PrintScreen", HotkeyTrigger.parseShortcut("Meta+Print Screen").canonical());
        assertEquals("Meta+A", HotkeyTrigger.parseShortcut("Cmd+A").canonical());
        assertThrows(IllegalArgumentException.class, () -> HotkeyTrigger.parseShortcut("a"));
        assertThrows(IllegalArgumentException.class, () -> HotkeyTrigger.parseShortcut("Ctrl+"));

        BlockingRoutine.startedLatch = new CountDownLatch(1);
        BlockingRoutine.stoppedLatch = new CountDownLatch(1);

        var core = new Core(root);
        core.start();
        try {
            // Create disabled first to verify toggle behavior via manual activation even on headless runners.
            Trigger trig = core.createTrigger(
                HotkeyTrigger.class.getName(),
                "Toggle blocker",
                BlockingRoutine.class.getName(),
                null,
                new HotkeyTrigger.Config("Ctrl+Alt+Shift+F12", true),
                false
            );
            // Manually toggle via onManualActivation (simulates pressing the hotkey twice while enabled)
            trig.setEnabled(true);
            Run firstRun = trig.onManualActivation(null);
            assertNotNull(firstRun);
            assertTrue(BlockingRoutine.startedLatch.await(5, TimeUnit.SECONDS));

            Run secondToggle = trig.onManualActivation(null);
            assertNull(secondToggle, "Second toggle press should stop the active Run instead of starting a new one");
            assertTrue(BlockingRoutine.stoppedLatch.await(5, TimeUnit.SECONDS));
            firstRun.await();
            trig.setEnabled(false);
        } finally {
            core.stop();
        }
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void windowsNativeMonitorStartsLazilyAndShutsDownWhenLastTriggerDisables(@TempDir Path root) throws Exception {
        var core = new Core(root);
        core.start();
        try {
            assertFalse(core.getDesktopTriggerMonitor().isActive());

            Trigger hotkey = core.createTrigger(
                HotkeyTrigger.class.getName(),
                "Global hotkey",
                EchoText.class.getName(),
                "ping",
                new HotkeyTrigger.Config("Ctrl+Alt+Shift+F12", false),
                true
            );
            assertTrue(core.getDesktopTriggerMonitor().isActive());

            // Duplicate OS hotkey must fail cleanly and roll back without leaving broken rows.
            assertThrows(RuntimeException.class, () -> core.createTrigger(
                HotkeyTrigger.class.getName(),
                "Duplicate hotkey",
                EchoText.class.getName(),
                "dup",
                new HotkeyTrigger.Config("Ctrl+Alt+Shift+F12", false),
                true
            ));

            Trigger clip = core.createTrigger(
                ClipboardTrigger.class.getName(),
                "Clip watch",
                EchoText.class.getName(),
                null,
                new ClipboardTrigger.Config("escoria-token"),
                true
            );
            Trigger win = core.createTrigger(
                WindowFocusTrigger.class.getName(),
                "Win watch",
                RecordWindow.class.getName(),
                null,
                new WindowFocusTrigger.Config("notepad", null),
                true
            );
            assertTrue(core.getDesktopTriggerMonitor().isActive());

            // Disabling all 3 must stop the native monitor thread completely.
            core.setTriggerEnabled(hotkey.getId(), false);
            core.setTriggerEnabled(clip.getId(), false);
            assertTrue(core.getDesktopTriggerMonitor().isActive());
            assertTimeout(Duration.ofSeconds(2), () -> core.setTriggerEnabled(win.getId(), false));
            assertFalse(core.getDesktopTriggerMonitor().isActive(),
                "Native monitor thread must exit once zero native triggers are enabled");
            for (int i = 0; i < 3; i++) {
                core.setTriggerEnabled(hotkey.getId(), true);
                assertTrue(core.getDesktopTriggerMonitor().isActive());
                assertTimeout(Duration.ofSeconds(2), () -> core.setTriggerEnabled(hotkey.getId(), false));
                assertFalse(core.getDesktopTriggerMonitor().isActive());
            }
        } finally {
            core.stop();
        }
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void contextMenuRegistryRegistersFiresOverUnixSocketAndCleansUp(@TempDir Path root) throws Exception {
        EchoText.RECEIVED.clear();
        String testPrefix = "Software\\escorIA-Test\\" + UUID.randomUUID();
        var testRegistry = new WindowsContextMenuRegistry(testPrefix);

        var core = new Core(root);
        core.start();
        core.getTriggerRegistry().setContextMenuRegistryForTests(testRegistry);
        try {
            Trigger menu = core.createTrigger(
                ContextMenuTrigger.class.getName(),
                "Summarize file",
                EchoText.class.getName(),
                null,
                new ContextMenuTrigger.Config("Summarize with escorIA", ContextMenuTrigger.Target.FILES, List.of("pdf", ".txt")),
                true
            );

            List<String> keys = testRegistry.listSubkeys(testRegistry.filesShellBase());
            assertTrue(keys.contains(WindowsContextMenuRegistry.KEY_PREFIX + menu.getId()));

            // Fire via real AF_UNIX CoreClient (exact path used by `escorIA.exe --fire-trigger`)
            var client = new CoreClient();
            client.connect(core.getSocketPath());
            try {
                UUID runId = client.fireTrigger(menu.getId(), "C:\\Temp\\invoice.pdf");
                assertNotNull(runId);
            } finally {
                client.disconnect();
            }

            long deadline = System.currentTimeMillis() + 5000;
            while (!EchoText.RECEIVED.contains("C:\\Temp\\invoice.pdf") && System.currentTimeMillis() < deadline) {
                Thread.sleep(25);
            }
            assertTrue(EchoText.RECEIVED.contains("C:\\Temp\\invoice.pdf"));

            // Disabling removes the registry key cleanly.
            core.setTriggerEnabled(menu.getId(), false);
            assertFalse(testRegistry.listSubkeys(testRegistry.filesShellBase())
                .contains(WindowsContextMenuRegistry.KEY_PREFIX + menu.getId()));

            // Re-enable then verify reconcile removes stale entries safely.
            core.setTriggerEnabled(menu.getId(), true);
            assertTrue(testRegistry.listSubkeys(testRegistry.filesShellBase())
                .contains(WindowsContextMenuRegistry.KEY_PREFIX + menu.getId()));
            new WindowsContextMenuRegistry(testPrefix).reconcile();
            assertTrue(testRegistry.listSubkeys(testRegistry.filesShellBase()).isEmpty());
        } finally {
            core.stop();
            // Clean up the isolated test registry root completely.
            try {
                new ProcessBuilder("reg", "delete", "HKCU\\" + testPrefix, "/f").start().waitFor();
            } catch (Exception ignored) {}
        }
    }

    @Test
    void scheduleTriggerRunsLazilyAndValidatesConfig(@TempDir Path root) throws Exception {
        EchoText.RECEIVED.clear();
        var core = new Core(root);
        core.start();
        try {
            assertThrows(IllegalArgumentException.class, () -> core.createTrigger(
                ScheduleTrigger.class.getName(), "Both", EchoText.class.getName(), null,
                new ScheduleTrigger.Config(5, "09:00"), false
            ));
            assertThrows(IllegalArgumentException.class, () -> core.createTrigger(
                ScheduleTrigger.class.getName(), "Neither", EchoText.class.getName(), null,
                new ScheduleTrigger.Config(null, ""), false
            ));
            assertThrows(IllegalArgumentException.class, () -> core.createTrigger(
                ScheduleTrigger.class.getName(), "Bad time", EchoText.class.getName(), null,
                new ScheduleTrigger.Config(null, "25:99"), false
            ));

            var now = ZonedDateTime.of(2026, 12, 28, 12, 0, 0, 0, ZoneId.systemDefault());
            assertEquals(3_600_000L, ScheduleTrigger.millisUntilNext(LocalTime.of(13, 0), now));
            assertEquals(23L * 3_600_000L, ScheduleTrigger.millisUntilNext(LocalTime.of(11, 0), now));

            assertFalse(core.getTriggerRegistry().isSchedulerRunning());
            Trigger sched = core.createTrigger(
                ScheduleTrigger.class.getName(),
                "Every second",
                EchoText.class.getName(),
                "tick",
                new ScheduleTrigger.Config(1, null),
                true
            );
            assertTrue(core.getTriggerRegistry().isSchedulerRunning());

            long deadline = System.currentTimeMillis() + 4000;
            while (!EchoText.RECEIVED.contains("tick") && System.currentTimeMillis() < deadline) {
                Thread.sleep(30);
            }
            assertTrue(EchoText.RECEIVED.contains("tick"));

            core.setTriggerEnabled(sched.getId(), false);
            assertFalse(core.getTriggerRegistry().isSchedulerRunning(),
                "Lazy scheduler must shut down once zero ScheduleTriggers remain enabled");
        } finally {
            core.stop();
        }
    }
    @Test
    void intervalContinuesAfterTransientOccurrenceFailure(@TempDir Path root) throws Exception {
        FlakyConstructor.attempts.set(0);
        FlakyConstructor.completed = new CountDownLatch(1);
        var core = new Core(root);
        core.start();
        try {
            Trigger schedule = core.createTrigger(
                ScheduleTrigger.class.getName(), "Retry next interval", FlakyConstructor.class.getName(), null,
                new ScheduleTrigger.Config(1, null), true
            );
            assertTrue(FlakyConstructor.completed.await(5, TimeUnit.SECONDS));
            assertTrue(schedule.isEnabled());
            assertTrue(FlakyConstructor.attempts.get() >= 2);
            core.setTriggerEnabled(schedule.getId(), false);
            assertFalse(core.getTriggerRegistry().isSchedulerRunning());
        } finally {
            core.stop();
        }
    }
    @Test
    void desktopOccurrencesSupplyNamedRecordInputs(@TempDir Path root) throws Exception {
        RecordWindow.RECEIVED.clear();
        RecordSelection.received = null;
        var core = new Core(root);
        core.start();
        try {
            // Exercise the configured filters and the actual callback-to-Operation path.
            var focus = (WindowFocusTrigger) core.createTrigger(
                WindowFocusTrigger.class.getName(), "Window observation", RecordWindow.class.getName(), null,
                new WindowFocusTrigger.Config("notepad", "document"), false);
            focus.setEnabled(true);
            focus.onWindowFocused(new WindowFocusTrigger.WindowSnapshot(10L, 20L, "Other", "notepad.exe"));
            focus.onWindowFocused(new WindowFocusTrigger.WindowSnapshot(11L, 21L, "Document", "notepad.exe"));

            var menu = core.createTrigger(
                ContextMenuTrigger.class.getName(), "File selection", RecordSelection.class.getName(),
                new SelectionInput(null, null), new ContextMenuTrigger.Config("Inspect", ContextMenuTrigger.Target.FILES,
                    List.of()), false);
            // Simulate the shell's CoreClient call without writing to the owner's Explorer registry.
            menu.setEnabled(true);
            var client = new CoreClient();
            client.connect(core.getSocketPath());
            try {
                assertNotNull(client.fireTrigger(menu.getId(), "C:\\Temp\\selected.txt"));
            } finally {
                client.disconnect();
            }

            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while ((RecordSelection.received == null || RecordWindow.RECEIVED.isEmpty())
                    && System.nanoTime() < deadline) {
                Thread.sleep(25);
            }
            assertEquals(List.of(new WindowInput(11L, 21L, "Document", "notepad.exe")), RecordWindow.RECEIVED);
            assertEquals(new SelectionInput("C:\\Temp\\selected.txt", null), RecordSelection.received);
        } finally {
            core.stop();
        }
    }

    @Test
    void hotkeySuppliesOriginFieldsToMatchingRecordInputsWithoutOverridingExplicitWindow(@TempDir Path root) throws Exception {
        RecordConfiguredWindow.RECEIVED.clear();
        var core = new Core(root);
        core.start();
        try {
            var dynamic = (HotkeyTrigger) core.createTrigger(
                HotkeyTrigger.class.getName(), "Capture with area", RecordConfiguredWindow.class.getName(),
                new ConfiguredWindowInput("work", null, null, null, null),
                new HotkeyTrigger.Config("Ctrl+Alt+F10", false), false);
            assertTrue(dynamic.shouldObserveOrigin(ConfiguredWindowInput.class));
            dynamic.setEnabled(true);
            dynamic.onPressed(new DesktopSelection.Origin(77L, 88L, "Notes - Notepad", "notepad.exe"));

            var pinned = (HotkeyTrigger) core.createTrigger(
                HotkeyTrigger.class.getName(), "Capture fixed window", RecordConfiguredWindow.class.getName(),
                new ConfiguredWindowInput("pinned", 999L, null, null, null),
                new HotkeyTrigger.Config("Ctrl+Alt+F11", false), false);
            assertFalse(pinned.shouldObserveOrigin(ConfiguredWindowInput.class));
            pinned.setEnabled(true);
            pinned.onPressed(new DesktopSelection.Origin(77L, 88L, "Notes - Notepad", "notepad.exe"));

            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (RecordConfiguredWindow.RECEIVED.size() < 2 && System.nanoTime() < deadline) {
                Thread.sleep(25);
            }
            assertEquals(2, RecordConfiguredWindow.RECEIVED.size());
            assertTrue(RecordConfiguredWindow.RECEIVED.contains(
                new ConfiguredWindowInput("work", 77L, 88L, "Notes - Notepad", "notepad.exe")));
            assertTrue(RecordConfiguredWindow.RECEIVED.contains(
                new ConfiguredWindowInput("pinned", 999L, null, null, null)));
        } finally {
            core.stop();
        }
    }
}
