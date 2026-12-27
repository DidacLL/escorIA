package escoria.core;

import java.util.Locale;
import java.util.Objects;

/**
 * Trigger fired by a system-wide keyboard shortcut (Windows {@code RegisterHotKey}).
 * Shares Core's instance-scoped lazy Win32 hotkey loop in {@link TriggerRegistry}.
 */
@Describe(
    title = "Global Hotkey Trigger",
    value = "Fires when a system-wide keyboard shortcut (e.g. Ctrl+Alt+E) is pressed on Windows."
)
public final class HotkeyTrigger extends Trigger<HotkeyTrigger.Config> {

    @Describe("System-wide shortcut string such as Ctrl+Alt+E or Alt+Shift+F5.")
    public record Config(@Describe("Shortcut with modifier(s) + key (e.g. Ctrl+Alt+E).") String shortcut) {
        public Config {
            if (shortcut == null || shortcut.isBlank()) {
                throw new IllegalArgumentException("HotkeyTrigger requires a non-blank shortcut.");
            }
            shortcut = shortcut.strip();
            parseShortcut(shortcut);
        }
    }

    /** Parsed Win32 modifier mask and virtual key code. */
    record ParsedShortcut(int modifiers, int virtualKey) {}

    private static final int MOD_ALT = 0x0001;
    private static final int MOD_CONTROL = 0x0002;
    private static final int MOD_SHIFT = 0x0004;
    private static final int MOD_WIN = 0x0008;
    private static final int MOD_NOREPEAT = 0x4000;
    private static final int MODIFIER_MASK = MOD_ALT | MOD_CONTROL | MOD_SHIFT | MOD_WIN;

    private final ParsedShortcut parsed;
    private volatile AutoCloseable registration;

    public HotkeyTrigger(Core core, Binding binding, Config config) {
        super(core, binding, Objects.requireNonNull(config, "HotkeyTrigger requires a Config."));
        this.parsed = parseShortcut(config.shortcut());
    }

    ParsedShortcut getParsed() {
        return parsed;
    }

    @Override
    protected void start(TriggerRegistry registry) throws Exception {
        close();
        registration = registry.registerHotkey(parsed, () -> fire(null));
    }

    @Override
    public void close() throws Exception {
        AutoCloseable current = registration;
        registration = null;
        if (current != null) {
            current.close();
        }
    }

    static ParsedShortcut parseShortcut(String raw) {
        String[] parts = raw.split("\\+");
        int modifiers = MOD_NOREPEAT;
        int keyCode = -1;
        for (String part : parts) {
            String token = part.strip().toUpperCase(Locale.ROOT);
            if (token.isEmpty()) {
                continue;
            }
            switch (token) {
                case "CTRL", "CONTROL" -> modifiers |= MOD_CONTROL;
                case "ALT" -> modifiers |= MOD_ALT;
                case "SHIFT" -> modifiers |= MOD_SHIFT;
                case "WIN", "META", "SUPER" -> modifiers |= MOD_WIN;
                default -> {
                    if (keyCode != -1) {
                        throw new IllegalArgumentException("Shortcut has multiple keys: " + raw);
                    }
                    keyCode = parseVirtualKey(token, raw);
                }
            }
        }
        if (keyCode == -1) {
            throw new IllegalArgumentException("Shortcut is missing a key: " + raw);
        }
        boolean isFunctionKey = keyCode >= 0x70 && keyCode <= 0x87;
        if ((modifiers & MODIFIER_MASK) == 0 && !isFunctionKey) {
            throw new IllegalArgumentException(
                "Global shortcut must include at least one modifier (Ctrl, Alt, Shift, or Win): " + raw
            );
        }
        return new ParsedShortcut(modifiers, keyCode);
    }

    private static int parseVirtualKey(String token, String raw) {
        if (token.length() == 1) {
            char c = token.charAt(0);
            if ((c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')) {
                return c;
            }
        }
        if (token.startsWith("F") && token.length() <= 3) {
            try {
                int fn = Integer.parseInt(token.substring(1));
                if (fn >= 1 && fn <= 24) {
                    return 0x70 + (fn - 1); // VK_F1..VK_F24
                }
            } catch (NumberFormatException ignored) {
                // Fall through to named keys.
            }
        }
        return switch (token) {
            case "SPACE" -> 0x20;
            case "ENTER", "RETURN" -> 0x0D;
            case "TAB" -> 0x09;
            case "ESC", "ESCAPE" -> 0x1B;
            case "UP" -> 0x26;
            case "DOWN" -> 0x28;
            case "LEFT" -> 0x25;
            case "RIGHT" -> 0x27;
            case "HOME" -> 0x24;
            case "END" -> 0x23;
            case "PAGEUP" -> 0x21;
            case "PAGEDOWN" -> 0x22;
            case "INSERT" -> 0x2D;
            case "DELETE" -> 0x2E;
            default -> throw new IllegalArgumentException("Unsupported shortcut key '" + token + "' in: " + raw);
        };
    }
}
