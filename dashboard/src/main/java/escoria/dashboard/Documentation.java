package escoria.dashboard;

import escoria.protocol.ApplicationPaths;

import java.awt.Desktop;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class Documentation {

    private Documentation() {}

    public static void open() throws IOException {
        openPage(ApplicationPaths.DOCUMENTATION.resolve("index.html"));
    }

    public static void open(String className) throws IOException {
        openPage(ApplicationPaths.DOCUMENTATION.resolve(
            className.replace('.', '/') + ".html"
        ));
    }

    private static void openPage(Path page) throws IOException {
        if (!Files.isRegularFile(page)) {
            throw new IOException("Documentation not available: " + page);
        }

        Desktop.getDesktop().browse(page.toUri());
    }

    // TODO: Reconcile class-page resolution with the generated
    // Javadoc layout when distribution assembly is implemented.
}
