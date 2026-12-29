package escoria.protocol;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Shared writable directories for an escorIA instance.
 *
 * <p>Installed binaries and immutable documentation live in the installation directory
 * ({@link #launcherDirectory()}). Owner-editable configuration, retained information, compiled
 * Routine classes, models, logs and SQLite data live separately under {@link #ROOT}, defaulting
 * to the OS per-user application data directory for packaged installs (and {@code ./.escoria}
 * during development runs), overridable via {@code -Descoria.root} or {@code ESCORIA_ROOT}.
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
     * Owner data root: explicit {@code -Descoria.root} property, {@code ESCORIA_ROOT} environment
     * variable, standard OS user-data directory when launched from a packaged install, or
     * {@code ./.escoria} during development runs.
     */
    public static final Path ROOT = resolveRoot(
        System.getProperty("escoria.root"),
        System.getenv("ESCORIA_ROOT"),
        System.getProperty("jpackage.app-path"),
        System.getProperty("os.name", ""),
        System.getProperty("user.home", ""),
        System.getProperty("user.dir", "."),
        System.getenv("APPDATA"),
        System.getenv("XDG_DATA_HOME")
    );

    /** Editable configuration files (settings, prompts, defaults). */
    public static final Path CONFIGURATION =
        ROOT.resolve("configuration");

    /** Owner-editable settings shared by Core functionality and the desktop toolkit. */
    public static final Path ESCORIA_PROPERTIES = CONFIGURATION.resolve("escoria.properties");

    /** Owner-accessible retained information used and updated by Operations. */
    public static final Path INFORMATION =
        ROOT.resolve("information");

    /** Output directory for owner-authored compiled Routine {@code .class} files. */
    public static final Path CLASSES =
        ROOT.resolve("classes");

    /** Ordinary {@code java.util.logging} text log files written by Core and readable directly by frontends. */
    public static final Path LOGS =
        ROOT.resolve("logs");

    /** Installed static Javadoc documentation (immutable asset under the installation directory). */
    public static final Path DOCUMENTATION =
        launcherDirectory().resolve("documentation");

    static Path resolveRoot(
        String propertyRoot,
        String envRoot,
        String jpackageAppPath,
        String osName,
        String userHome,
        String userDir,
        String appData,
        String xdgDataHome
    ) {
        if (propertyRoot != null && !propertyRoot.isBlank()) {
            return Path.of(propertyRoot.strip());
        }
        if (envRoot != null && !envRoot.isBlank()) {
            return Path.of(envRoot.strip());
        }
        if (jpackageAppPath != null && !jpackageAppPath.isBlank()) {
            return defaultUserDataDirectory(osName, userHome, appData, xdgDataHome);
        }
        return Path.of(userDir, ".escoria");
    }

    private static Path defaultUserDataDirectory(String osName, String userHome, String appData, String xdgDataHome) {
        String os = osName == null ? "" : osName.toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            if (appData != null && !appData.isBlank()) {
                return Path.of(appData.strip(), "escorIA");
            }
            return Path.of(userHome, "AppData", "Roaming", "escorIA");
        }
        if (os.contains("mac")) {
            return Path.of(userHome, "Library", "Application Support", "escorIA");
        }
        if (xdgDataHome != null && !xdgDataHome.isBlank()) {
            return Path.of(xdgDataHome.strip(), "escorIA");
        }
        return Path.of(userHome, ".local", "share", "escorIA");
    }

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
