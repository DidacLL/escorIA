package escoria.protocol;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Shared writable directories for an installed escorIA instance.
 *
 * <p>The native launchers (Core and Dashboard) pass {@code -Descoria.root=<install-dir>}.
 * Both processes resolve configuration, owner information, compiled Routine classes
 * and ordinary log files from the same root without depending on each other.
 */
public final class ApplicationPaths {

    public static final String APPLICATION_LAUNCHER = "escorIA";
    public static final String CORE_LAUNCHER = "escorIA-core";
    public static final String DASHBOARD_LAUNCHER = "escorIA-dashboard";
    public static final String COMPANION_LAUNCHER = "escorIA-companion";
    public static final String CORE_ONLY_ARGUMENT = "--core-only";
    public static final String COMPANION_ARGUMENT = "--companion";
    public static final String TRAY_ARGUMENT = "--tray";
    public static final String SETUP_ARGUMENT = "--setup";
    public static final String EXIT_ARGUMENT = "--exit";
    public static final String ONNX_CUDA_PROBE_ARGUMENT = "--probe-onnx-cuda";
    public static final String FIRE_TRIGGER_ARGUMENT = "--fire-trigger";
    public static final String DASHBOARD_ACTIVATION_DIRECTORY = ".dashboard";
    public static final String COMPANION_ACTIVATION_DIRECTORY = ".companion";

    /**
     * Installation root supplied by the launcher via the {@code escoria.root} JVM property
     * (falling back to {@code ./.escoria} when launched outside an installed image).
     */
    public static final Path ROOT = Path.of(
        System.getProperty(
            "escoria.root",
            Path.of(System.getProperty("user.dir"), ".escoria").toString()
        )
    );

    /** Editable configuration files (settings, prompts, defaults). */
    public static final Path CONFIGURATION =
        ROOT.resolve("configuration");

    /** Owner-editable settings shared by Core functionality and the desktop toolkit. */
    public static final Path ESCORIA_PROPERTIES = CONFIGURATION.resolve("escoria.properties");

    /** Owner-accessible retained information used and updated by Operations. */
    public static final Path INFORMATION =
        ROOT.resolve("information");

    /** Output directory for owner-authored compiled Routine {@code .class} files; included on Core's classpath. */
    public static final Path CLASSES =
        ROOT.resolve("classes");

    /** Ordinary {@code java.util.logging} text log files written by Core and readable directly by frontends. */
    public static final Path LOGS =
        ROOT.resolve("logs");

    /** Installed static Javadoc documentation. */
    public static final Path DOCUMENTATION =
        ROOT.resolve("documentation");

    /**
     * Resolves the directory containing packaged executables ({@code jpackage.app-path} parent when
     * running from an installed image, falling back to {@link #ROOT}).
     */
    public static Path launcherDirectory() {
        String appPath = System.getProperty("jpackage.app-path");
        if (appPath != null && !appPath.isBlank()) {
            Path parent = Path.of(appPath).toAbsolutePath().getParent();
            if (parent != null && Files.isDirectory(parent)) {
                return parent;
            }
        }
        return ROOT;
    }

    /**
     * Locates a packaged launcher executable by base name across Windows ({@code .exe}), Linux
     * ({@code bin/<name>} or direct), and macOS ({@code ../MacOS/<name>} or direct).
     */
    public static Path findExecutable(Path appDir, String baseName) {
        if (appDir == null || baseName == null || baseName.isBlank()) {
            return null;
        }
        Path windows = appDir.resolve(baseName + ".exe");
        if (Files.isRegularFile(windows)) {
            return windows;
        }
        Path direct = appDir.resolve(baseName);
        if (Files.isRegularFile(direct)) {
            return direct;
        }
        Path unixBin = appDir.resolve("bin").resolve(baseName);
        if (Files.isRegularFile(unixBin)) {
            return unixBin;
        }
        Path macSibling = appDir.resolve("..").resolve("MacOS").resolve(baseName).normalize();
        return Files.isRegularFile(macSibling) ? macSibling : null;
    }

    private ApplicationPaths() {}
}
