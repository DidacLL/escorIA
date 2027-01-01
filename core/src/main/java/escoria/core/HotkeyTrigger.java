package escoria.core;

import escoria.protocol.InputHint;

import escoria.toolkit.DesktopEvents;
import escoria.toolkit.DesktopSelection;

import java.io.IOException;
import java.lang.reflect.RecordComponent;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * OS-agnostic {@link Trigger} that fires its bound {@link Operation} or {@link Routine} from a
 * global OS keystroke combination (for example {@code Ctrl+Alt+T} or {@code Meta+Shift+S}), even
 * when both frontends are closed.
 *
 * <p>Key chords are parsed into platform-independent {@link KeyChord} values and registered
 * through {@link DesktopEvents}. When {@link Config#toggle()} is {@code true}, pressing
 * the shortcut starts a Run on the first press and stops that active Run on the next press.
 */
@Describe(
    title = "Global Hotkey Trigger",
    value = "Fires an Operation or Routine from a global OS keystroke combination anywhere on the desktop, even when Dashboard and Companion are closed. Enable toggle mode to start/stop an ongoing Routine with the same shortcut. Supplies the active window origin when bound to DesktopSelection.Origin or a record declaring windowHandle, processId, windowTitle or processName."
)
public class HotkeyTrigger extends Trigger {

    public enum Modifier {
        CTRL,
        ALT,
        SHIFT,
        META
    }

    /** OS-agnostic representation of a global keystroke combination. */
    public record KeyChord(Set<Modifier> modifiers, String key, String canonical) {
        public KeyChord {
            modifiers = Set.copyOf(modifiers);
        }
    }

    /**
     * Configuration for a {@link HotkeyTrigger}.
     *
     * @param shortcut global keystroke combination (e.g. {@code Ctrl+Alt+T}, {@code Meta+Shift+S}, {@code F9})
     * @param toggle   when true, pressing while the previous Run from this trigger is still active stops it
     */
    @Describe(
        title = "Global Hotkey Configuration",
        value = "Global keystroke combination and optional toggle mode."
    )
    public record Config(
        @Describe(value = "Global keystroke combination (e.g. Ctrl+Alt+T, Meta+Shift+S, Alt+F9).", inputHint = InputHint.SHORTCUT)
        String shortcut,
        @Describe("Toggle mode: first press starts the Routine, second press stops it while still running.")
        boolean toggle
    ) {}

    private static final Set<String> SUPPORTED_NAMED_KEYS = Set.of(
        "Backspace", "Tab", "Enter", "Pause", "Esc", "Space",
        "PageUp", "PageDown", "End", "Home",
        "Left", "Up", "Right", "Down",
        "PrintScreen", "Insert", "Delete",
        "Plus", "Minus", "Comma", "Period"
    );

    private final KeyChord chord;
    private final boolean toggleMode;
    private int registrationId = -1;
    private UUID activeToggleRunId;

    public HotkeyTrigger(
        Core core,
        UUID id,
        String name,
        Class<? extends Operation<?, ?>> operationClass,
        Object input,
        boolean enabled,
        Config config
    ) {
        super(core, id, name, operationClass, input, enabled, config);
        if (config == null || config.shortcut() == null || config.shortcut().isBlank()) {
            throw new IllegalArgumentException("HotkeyTrigger requires a non-blank shortcut (e.g. Ctrl+Alt+T)");
        }
        this.chord = parseShortcut(config.shortcut());
        this.toggleMode = config.toggle();
    }

    public String getShortcut() {
        return chord.canonical();
    }

    public KeyChord getKeyChord() {
        return chord;
    }

    public boolean isToggle() {
        return toggleMode;
    }

    @Override
    protected void onEnable() throws IOException {
        if (registrationId >= 0) {
            return;
        }
        var modifiers = EnumSet.noneOf(DesktopEvents.Modifier.class);
        for (Modifier modifier : chord.modifiers()) {
            modifiers.add(DesktopEvents.Modifier.valueOf(modifier.name()));
        }
        var monitor = core.getDesktopTriggerMonitor();
        var inputType = core.getOperations().get(getOperationClass().getName()).inputType();
        if (shouldObserveOrigin(inputType)) {
            registrationId = monitor.registerHotkeyWithOrigin(modifiers, chord.key(), chord.canonical(), this::onPressed);
        } else {
            registrationId = monitor.registerHotkey(modifiers, chord.key(), chord.canonical(), () -> onPressed(null));
        }
    }

    @Override
    protected void onDisable() {
        int id = registrationId;
        registrationId = -1;
        if (id >= 0) {
            core.getDesktopTriggerMonitor().unregisterHotkey(id);
        }
    }

    void onPressed(DesktopSelection.Origin origin) {
        if (!isEnabled()) {
            return;
        }
        activate(adaptOrigin(origin));
    }

    boolean shouldObserveOrigin(Class<?> inputType) {
        if (inputType == null) {
            return false;
        }
        if (inputType == DesktopSelection.Origin.class) {
            return getInput() == null;
        }
        if (!inputType.isRecord()) {
            return false;
        }
        Object configured = getInput();
        boolean hasOriginField = false;
        for (RecordComponent component : inputType.getRecordComponents()) {
            if (!isOriginField(component)) {
                continue;
            }
            if ("windowHandle".equals(component.getName()) && !isUnconfigured(component, configured)) {
                return false;
            }
            if (isUnconfigured(component, configured)) {
                hasOriginField = true;
            }
        }
        return hasOriginField;
    }

    private Object adaptOrigin(DesktopSelection.Origin origin) {
        if (origin == null) {
            return null;
        }
        Class<?> inputType = core.getOperations().get(getOperationClass().getName()).inputType();
        if (!shouldObserveOrigin(inputType)) {
            return null;
        }
        if (inputType == DesktopSelection.Origin.class) {
            return origin;
        }
        Object configured = getInput();
        var fields = new LinkedHashMap<String, Object>();
        for (RecordComponent component : inputType.getRecordComponents()) {
            if (!isOriginField(component) || !isUnconfigured(component, configured)) {
                continue;
            }
            switch (component.getName()) {
                case "windowHandle" -> {
                    if (origin.windowHandle() != 0L) fields.put("windowHandle", origin.windowHandle());
                }
                case "processId" -> {
                    if (origin.processId() > 0L) fields.put("processId", origin.processId());
                }
                case "windowTitle" -> {
                    if (!origin.windowTitle().isBlank()) fields.put("windowTitle", origin.windowTitle());
                }
                case "processName" -> {
                    if (!origin.processName().isBlank()) fields.put("processName", origin.processName());
                }
                default -> {}
            }
        }
        return fields.isEmpty() ? null : fields;
    }

    private static boolean isOriginField(RecordComponent component) {
        Class<?> type = component.getType();
        return switch (component.getName()) {
            case "windowHandle", "processId" -> type == Long.class || type == long.class;
            case "windowTitle", "processName" -> type == String.class;
            default -> false;
        };
    }

    private static boolean isUnconfigured(RecordComponent component, Object configured) {
        if (configured == null || !component.getDeclaringRecord().isInstance(configured)) {
            return true;
        }
        try {
            Object value = component.getAccessor().invoke(configured);
            if (value == null) return true;
            if (value instanceof Number number) return number.longValue() == 0L;
            if (value instanceof String text) return text.isBlank();
            return false;
        } catch (ReflectiveOperationException failure) {
            return false;
        }
    }

    @Override
    Run onManualActivation(Object eventData) {
        return activate(eventData);
    }

    private synchronized Run activate(Object eventData) {
        if (toggleMode && activeToggleRunId != null) {
            UUID previousId = activeToggleRunId;
            activeToggleRunId = null;
            if (core.stopRun(previousId)) {
                return null;
            }
        }
        Run started = fireAndReturnRun(eventData);
        if (toggleMode) {
            activeToggleRunId = started == null ? null : started.getId();
        }
        return started;
    }

    static KeyChord parseShortcut(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Shortcut must not be blank");
        }
        String[] tokens = raw.split("\\+", -1);
        var modifiers = EnumSet.noneOf(Modifier.class);
        String keyLabel = null;
        for (String token : tokens) {
            String part = token.strip();
            if (part.isEmpty()) {
                throw new IllegalArgumentException("Invalid shortcut syntax: '" + raw + "'");
            }
            String upper = part.toUpperCase(Locale.ROOT);
            switch (upper) {
                case "CTRL", "CONTROL" -> modifiers.add(Modifier.CTRL);
                case "ALT", "OPTION" -> modifiers.add(Modifier.ALT);
                case "SHIFT" -> modifiers.add(Modifier.SHIFT);
                case "WIN", "WINDOWS", "META", "SUPER", "CMD", "COMMAND" -> modifiers.add(Modifier.META);
                default -> {
                    if (keyLabel != null) {
                        throw new IllegalArgumentException(
                            "Shortcut must specify exactly one primary key (got '" + raw + "')"
                        );
                    }
                    String normalized = normalizeKey(upper);
                    if (normalized == null) {
                        throw new IllegalArgumentException("Unsupported shortcut key '" + part + "' in '" + raw + "'");
                    }
                    keyLabel = normalized;
                }
            }
        }
        if (keyLabel == null) {
            throw new IllegalArgumentException("Shortcut must include a primary key (e.g. Ctrl+Alt+T): '" + raw + "'");
        }
        if (modifiers.isEmpty() && !isFunctionKey(keyLabel)) {
            throw new IllegalArgumentException(
                "Global shortcut '" + raw + "' must include at least one modifier (Ctrl, Alt, Shift, or Win/Meta) or use a function key (F1–F24)"
            );
        }
        var canonical = new StringBuilder();
        if (modifiers.contains(Modifier.CTRL)) canonical.append("Ctrl+");
        if (modifiers.contains(Modifier.ALT)) canonical.append("Alt+");
        if (modifiers.contains(Modifier.SHIFT)) canonical.append("Shift+");
        if (modifiers.contains(Modifier.META)) canonical.append("Meta+");
        canonical.append(keyLabel);
        return new KeyChord(modifiers, keyLabel, canonical.toString());
    }

    private static boolean isFunctionKey(String canonicalKey) {
        if (!canonicalKey.startsWith("F") || canonicalKey.length() < 2 || canonicalKey.length() > 3) {
            return false;
        }
        try {
            int n = Integer.parseInt(canonicalKey.substring(1));
            return n >= 1 && n <= 24;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private static String normalizeKey(String upper) {
        if (upper.length() == 1) {
            char c = upper.charAt(0);
            if ((c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')) {
                return upper;
            }
        }
        if (isFunctionKey(upper)) {
            return upper;
        }
        String mapped = switch (upper) {
            case "SPACE", "SPACEBAR" -> "Space";
            case "ENTER", "RETURN" -> "Enter";
            case "TAB" -> "Tab";
            case "ESC", "ESCAPE" -> "Esc";
            case "BACKSPACE", "BACK SPACE", "BS" -> "Backspace";
            case "INS", "INSERT" -> "Insert";
            case "DEL", "DELETE" -> "Delete";
            case "HOME" -> "Home";
            case "END" -> "End";
            case "PGUP", "PAGEUP", "PAGE_UP", "PAGE UP" -> "PageUp";
            case "PGDN", "PAGEDOWN", "PAGE_DOWN", "PAGE DOWN" -> "PageDown";
            case "UP", "ARROW_UP", "ARROW UP" -> "Up";
            case "DOWN", "ARROW_DOWN", "ARROW DOWN" -> "Down";
            case "LEFT", "ARROW_LEFT", "ARROW LEFT" -> "Left";
            case "RIGHT", "ARROW_RIGHT", "ARROW RIGHT" -> "Right";
            case "PRINTSCREEN", "PRINT SCREEN", "PRTSC" -> "PrintScreen";
            case "PAUSE" -> "Pause";
            case "PLUS" -> "Plus";
            case "MINUS" -> "Minus";
            case "COMMA" -> "Comma";
            case "PERIOD" -> "Period";
            default -> null;
        };
        return mapped != null && SUPPORTED_NAMED_KEYS.contains(mapped) ? mapped : null;
    }
}
