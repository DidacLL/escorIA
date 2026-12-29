package escoria.dashboard;

import escoria.protocol.ApplicationPaths;

import java.awt.Desktop;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

public final class Documentation {

    private static final Path[] DEV_ROOTS = {
        Path.of("core", "target", "reports", "apidocs"),
        Path.of("..", "core", "target", "reports", "apidocs")
    };

    private Documentation() {}

    static Optional<Path> resolveDocumentationRoot() {
        if (hasJavadocIndex(ApplicationPaths.DOCUMENTATION)) {
            return Optional.of(ApplicationPaths.DOCUMENTATION);
        }
        for (Path devRoot : DEV_ROOTS) {
            if (hasJavadocIndex(devRoot)) {
                return Optional.of(devRoot);
            }
        }
        return Optional.empty();
    }

    private static boolean hasJavadocIndex(Path root) {
        return root != null && Files.isRegularFile(root.resolve("type-search-index.js"));
    }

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
            browseAsync(installed);
            return;
        }

        // Local development fallback when running from the repository without a packaged installation.
        for (Path devRoot : DEV_ROOTS) {
            Path devPage = devRoot.resolve(relativePath);
            if (Files.isRegularFile(devPage)) {
                browseAsync(devPage);
                return;
            }
        }

        throw new IOException("Documentation not available: " + installed);
    }

    private static void browseAsync(Path page) throws IOException {
        if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            throw new IOException("Desktop browser launch is unavailable for " + page);
        }
        Thread.ofPlatform().daemon().name("dashboard-open-docs").start(() -> {
            try {
                Desktop.getDesktop().browse(page.toUri());
            } catch (IOException | RuntimeException failure) {
                java.util.logging.Logger.getLogger(Documentation.class.getName())
                    .log(java.util.logging.Level.WARNING, "Could not open documentation " + page, failure);
            }
        });
    }
}
