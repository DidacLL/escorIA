package escoria.core;

import java.io.IOException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * {@link Trigger} that fires its bound {@link Operation} whenever the OS clipboard text changes
 * while this trigger is enabled.
 *
 * <p>Uses the platform's event-driven {@link DesktopTriggerMonitor} attached lazily only while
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
        @Describe("Optional case-insensitive substring that copied text must contain; leave blank for any text.")
        String containsText
    ) {}

    private final String filterLower;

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
        core.getDesktopTriggerMonitor().addClipboardListener(this);
    }

    @Override
    protected void onDisable() {
        core.getDesktopTriggerMonitor().removeClipboardListener(this);
    }

    void onClipboardText(String text) {
        if (!isEnabled() || text == null || text.isEmpty()) {
            return;
        }
        if (!filterLower.isEmpty() && !text.toLowerCase(Locale.ROOT).contains(filterLower)) {
            return;
        }
        Class<?> inputType = core.getOperations().get(getOperationClass().getName()).inputType();
        if (inputType.isRecord() && Arrays.stream(inputType.getRecordComponents())
                .anyMatch(component -> component.getName().equals("text"))) {
            fire(Map.of("text", text));
        } else {
            fire(text);
        }
    }
}
