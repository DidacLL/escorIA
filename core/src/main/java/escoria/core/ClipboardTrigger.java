package escoria.core;

import escoria.protocol.InputHint;

import escoria.toolkit.DesktopEvents;

import java.io.IOException;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * {@link Trigger} that fires its bound {@link Operation} whenever the OS clipboard text changes
 * while this trigger is enabled.
 *
 * <p>Uses the platform's event-driven {@link DesktopEvents} attached lazily only while
 * at least one {@code ClipboardTrigger} is enabled (zero polling, zero overhead when unused).
 */
@Describe(
    title = "Clipboard Trigger",
    value = "Fires when copied clipboard text changes while enabled. Supplies the text directly, or as the named text field of a record input."
)
public class ClipboardTrigger extends Trigger {

    @Describe(
        title = "Clipboard Configuration",
        value = "Optional text substring filter; leave blank to react to all text copies."
    )
    public record Config(
        @Describe(value = "Optional case-insensitive substring that copied text must contain; leave blank for any text.", inputHint = InputHint.SHORT_TEXT)
        String containsText
    ) {}

    private final String filterLower;
    private final Consumer<String> listener = this::onClipboardText;

    public ClipboardTrigger(
        Core core,
        UUID id,
        String name,
        Class<? extends Operation<?, ?>> operationClass,
        Object input,
        boolean enabled,
        Config config
    ) {
        super(core, id, name, operationClass, input, enabled, config);
        String raw = config == null || config.containsText() == null ? "" : config.containsText().strip();
        this.filterLower = raw.toLowerCase(Locale.ROOT);
    }

    @Override
    protected void onEnable() throws IOException {
        core.getDesktopTriggerMonitor().addClipboardListener(listener);
    }

    @Override
    protected void onDisable() {
        core.getDesktopTriggerMonitor().removeClipboardListener(listener);
    }

    void onClipboardText(String text) {
        if (!isEnabled() || text == null || text.isEmpty()) {
            return;
        }
        if (!filterLower.isEmpty() && !text.toLowerCase(Locale.ROOT).contains(filterLower)) {
            return;
        }
        fireNamed("text", text);
    }
}
