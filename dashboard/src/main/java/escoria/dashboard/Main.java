package escoria.dashboard;

import javafx.application.Application;

/**
 * Plain entry point for launching {@link Dashboard} from an IDE or classpath without manual
 * {@code --module-path} JavaFX flags.
 */
public final class Main {

    private Main() {}

    public static void main(String[] args) {
        Application.launch(Dashboard.class, args);
    }
}
