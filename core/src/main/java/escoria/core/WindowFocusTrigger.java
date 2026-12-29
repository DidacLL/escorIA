package escoria.core;

import escoria.protocol.InputHint;

import escoria.toolkit.DesktopEvents;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * {@link Trigger} that fires when the foreground desktop window changes to an application or
 * window title matching optional filters.
 *
 * <p>Uses the platform's event-driven {@link DesktopEvents} attached lazily only while
 * at least one {@code WindowFocusTrigger} is enabled (zero polling, zero overhead when unused).
 */
@Describe(
    title = "Active Window Trigger",
    value = "Fires when the foreground desktop window changes to a matching process or title while enabled. Supplies windowHandle, processId, windowTitle and processName to matching record inputs."
)
public class WindowFocusTrigger extends Trigger {

    @Describe(
        title = "Active Window Configuration",
        value = "Optional process name and/or window title filters (case-insensitive substring)."
    )
    public record Config(
        @Describe(value = "Optional process name filter (e.g. chrome, code, winword); leave blank for any app.", inputHint = InputHint.SHORT_TEXT)
        String processName,
        @Describe(value = "Optional window title substring filter; leave blank for any title.", inputHint = InputHint.SHORT_TEXT)
        String titleContains
    ) {}

    /** Snapshot passed as event data when a matching desktop window gains foreground focus. */
    public record WindowSnapshot(
        Long windowHandle,
        Long processId,
        String windowTitle,
        String processName
    ) {}

    private final String processFilterLower;
    private final String titleFilterLower;
    private final Consumer<DesktopEvents.WindowSnapshot> listener = snapshot -> onWindowFocused(
        new WindowSnapshot(snapshot.windowHandle(), snapshot.processId(), snapshot.windowTitle(), snapshot.processName()));

    public WindowFocusTrigger(
        Core core,
        UUID id,
        String name,
        Class<? extends Operation<?, ?>> operationClass,
        Object input,
        boolean enabled,
        Config config
    ) {
        super(core, id, name, operationClass, input, enabled, config);
        this.processFilterLower = config == null || config.processName() == null
            ? "" : config.processName().strip().toLowerCase(Locale.ROOT);
        this.titleFilterLower = config == null || config.titleContains() == null
            ? "" : config.titleContains().strip().toLowerCase(Locale.ROOT);
    }

    @Override
    protected void onEnable() throws IOException {
        core.getDesktopTriggerMonitor().addWindowFocusListener(listener);
    }

    @Override
    protected void onDisable() {
        core.getDesktopTriggerMonitor().removeWindowFocusListener(listener);
    }

    void onWindowFocused(WindowSnapshot snapshot) {
        if (!isEnabled() || snapshot == null) {
            return;
        }
        String proc = snapshot.processName() == null ? "" : snapshot.processName().toLowerCase(Locale.ROOT);
        String title = snapshot.windowTitle() == null ? "" : snapshot.windowTitle().toLowerCase(Locale.ROOT);
        if (!processFilterLower.isEmpty() && !proc.contains(processFilterLower)) {
            return;
        }
        if (!titleFilterLower.isEmpty() && !title.contains(titleFilterLower)) {
            return;
        }
        Class<?> inputType = core.getOperations().get(getOperationClass().getName()).inputType();
        if (inputType.isRecord() && !inputType.isInstance(snapshot)) {
            var fields = new LinkedHashMap<String, Object>();
            fields.put("windowHandle", snapshot.windowHandle());
            fields.put("processId", snapshot.processId());
            fields.put("windowTitle", snapshot.windowTitle());
            fields.put("processName", snapshot.processName());
            fire(fields);
        } else {
            fire(snapshot);
        }
    }
}
