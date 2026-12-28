package escoria.core;

import java.io.IOException;
import java.util.Locale;
import java.util.UUID;

/**
 * {@link Trigger} that fires when the foreground desktop window changes to an application or
 * window title matching optional filters.
 *
 * <p>Uses the platform's event-driven {@link DesktopTriggerMonitor} attached lazily only while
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
        @Describe("Optional process name filter (e.g. chrome, code, winword); leave blank for any app.")
        String processName,
        @Describe("Optional window title substring filter; leave blank for any title.")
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
        core.getDesktopTriggerMonitor().addWindowFocusListener(this);
    }

    @Override
    protected void onDisable() {
        core.getDesktopTriggerMonitor().removeWindowFocusListener(this);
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
        fire(snapshot);
    }
}
