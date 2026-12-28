package escoria.dashboard;

import javafx.event.EventHandler;
import java.util.concurrent.atomic.AtomicReference;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.Region;

/**
 * Reusable keystroke-capture button for recording shortcut combinations (for example
 * {@code Ctrl+Alt+T} or {@code Alt+F9}) directly into any {@link TextInputControl}.
 */
final class ShortcutCapture {

    private ShortcutCapture() {}

    static Button recordButton(TextInputControl target) {
        var button = new Button("Record");
        button.setMinWidth(Region.USE_PREF_SIZE);
        button.setTooltip(new Tooltip("Click and press the desired key combination (Esc cancels)."));

        var activeFilter = new AtomicReference<EventHandler<KeyEvent>>();
        var activeScene = new AtomicReference<Scene>();

        Runnable stopRecording = () -> {
            Scene scene = activeScene.getAndSet(null);
            EventHandler<KeyEvent> filter = activeFilter.getAndSet(null);
            if (scene != null && filter != null) {
                scene.removeEventFilter(KeyEvent.KEY_PRESSED, filter);
            }
            button.setText("Record");
        };

        button.setOnAction(event -> {
            if (activeFilter.get() != null) {
                stopRecording.run();
                return;
            }
            Scene scene = findScene(button, target);
            if (scene == null) {
                return;
            }
            button.setText("Press keys…");
            activeScene.set(scene);
            EventHandler<KeyEvent> filter = keyEvent -> {
                KeyCode code = keyEvent.getCode();
                if (code == null || isModifierOnly(code)) {
                    return;
                }
                keyEvent.consume();
                if (code == KeyCode.ESCAPE
                    && !keyEvent.isControlDown()
                    && !keyEvent.isAltDown()
                    && !keyEvent.isShiftDown()
                    && !keyEvent.isMetaDown()) {
                    stopRecording.run();
                    return;
                }
                String formatted = formatKeyEvent(keyEvent);
                if (!formatted.isEmpty()) {
                    target.setText(formatted);
                }
                stopRecording.run();
            };
            activeFilter.set(filter);
            scene.addEventFilter(KeyEvent.KEY_PRESSED, filter);
        });

        button.sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (newScene == null && activeFilter.get() != null) {
                stopRecording.run();
            }
        });

        return button;
    }

    static String formatKeyEvent(KeyEvent event) {
        if (event == null || event.getCode() == null || isModifierOnly(event.getCode())) {
            return "";
        }
        var out = new StringBuilder();
        if (event.isControlDown()) out.append("Ctrl+");
        if (event.isAltDown()) out.append("Alt+");
        if (event.isShiftDown()) out.append("Shift+");
        if (event.isMetaDown()) {
            boolean windows = System.getProperty("os.name", "").startsWith("Windows");
            out.append(windows ? "Win+" : "Meta+");
        }
        out.append(keyName(event.getCode()));
        return out.toString();
    }

    private static boolean isModifierOnly(KeyCode code) {
        return code == KeyCode.CONTROL
            || code == KeyCode.ALT
            || code == KeyCode.ALT_GRAPH
            || code == KeyCode.SHIFT
            || code == KeyCode.META
            || code == KeyCode.WINDOWS
            || code == KeyCode.COMMAND;
    }

    private static String keyName(KeyCode code) {
        String name = code.name();
        if (name.startsWith("DIGIT") && name.length() == 6) {
            return name.substring(5);
        }
        return switch (code) {
            case SPACE -> "Space";
            case ENTER -> "Enter";
            case TAB -> "Tab";
            case ESCAPE -> "Esc";
            case BACK_SPACE -> "Backspace";
            case INSERT -> "Insert";
            case DELETE -> "Delete";
            case HOME -> "Home";
            case END -> "End";
            case PAGE_UP -> "PageUp";
            case PAGE_DOWN -> "PageDown";
            case UP -> "Up";
            case DOWN -> "Down";
            case LEFT -> "Left";
            case RIGHT -> "Right";
            case PRINTSCREEN -> "PrintScreen";
            case PAUSE -> "Pause";
            case PLUS, ADD -> "Plus";
            case MINUS, SUBTRACT -> "Minus";
            case COMMA -> "Comma";
            case PERIOD -> "Period";
            default -> name;
        };
    }

    private static Scene findScene(Node a, Node b) {
        if (a != null && a.getScene() != null) return a.getScene();
        return b == null ? null : b.getScene();
    }
}
