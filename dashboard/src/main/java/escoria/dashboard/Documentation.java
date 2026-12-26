package escoria.dashboard;

import escoria.protocol.ApplicationPaths;

import java.awt.Desktop;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class Documentation {

    private Documentation() {}

    public static void open() throws IOException {
        openPage("index.html");
    }

    public static void openToolkit() throws IOException {
        openPage("escoria/toolkit/package-summary.html");
    }

    public static void open(String className) throws IOException {
        openPage(className.replace('.', '/').replace('$', '.') + ".html");
    }

    private static void openPage(String relativePath) throws IOException {
        Path installed = ApplicationPaths.DOCUMENTATION.resolve(relativePath);
        if (Files.isRegularFile(installed)) {
            Desktop.getDesktop().browse(installed.toUri());
            return;
        }

        // Local development fallback when running from the repository without a packaged installation.
        for (Path devRoot : new Path[] {
            Path.of("core", "target", "reports", "apidocs"),
            Path.of("..", "core", "target", "reports", "apidocs")
        }) {
            Path devPage = devRoot.resolve(relativePath);
            if (Files.isRegularFile(devPage)) {
                Desktop.getDesktop().browse(devPage.toUri());
                return;
            }
        }

        throw new IOException("Documentation not available: " + installed);
    }
}
