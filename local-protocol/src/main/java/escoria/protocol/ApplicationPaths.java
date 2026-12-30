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
 * to the OS per-user local application data directory for packaged installs (and {@code ./.escoria}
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
    public static final String OPERATION_ARGUMENT = "--show-operation";
    public static final String SETUP_ARGUMENT = "--setup";
    public static final String EXIT_ARGUMENT = "--exit";
    public static final String ONNX_CUDA_PROBE_ARGUMENT = "--probe-onnx-cuda";
    public static final String ROOT_ARGUMENT = "--root";
    public static final String FIRE_TRIGGER_ARGUMENT = "--fire-trigger";
    public static final String DASHBOARD_ACTIVATION_DIRECTORY = ".dashboard";
    public static final String COMPANION_ACTIVATION_DIRECTORY = ".companion";

    record Environment(
        String propertyRoot,
        String envRoot,
        String jpackageAppPath,
        String osName,
        String userHome,
        String userDir,
        String appData,
        String xdgDataHome
    ) {
        static Environment current() {
            return new Environment(
                System.getProperty("escoria.root"),
                System.getenv("ESCORIA_ROOT"),
                System.getProperty("jpackage.app-path"),
                System.getProperty("os.name", ""),
                System.getProperty("user.home", ""),
                System.getProperty("user.dir", "."),
                System.getenv("APPDATA"),
                System.getenv("XDG_DATA_HOME")
            );
        }
    }

    /**
     * Owner data root: explicit {@code -Descoria.root} property, {@code ESCORIA_ROOT} environment
     * variable, standard OS per-user local data directory when launched from a packaged install,
     * or {@code ./.escoria} during development runs.
     */
    public static final Path ROOT = resolveRoot(Environment.current());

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
        resolveDocumentationDirectory(launcherDirectory());

    static Path resolveRoot(Environment env) {
        Path resolved;
        if (env.propertyRoot() != null && !env.propertyRoot().isBlank()) {
            resolved = Path.of(env.propertyRoot().strip());
        } else if (env.envRoot() != null && !env.envRoot().isBlank()) {
            resolved = Path.of(env.envRoot().strip());
        } else if (env.jpackageAppPath() != null && !env.jpackageAppPath().isBlank()) {
            resolved = defaultUserDataDirectory(env);
        } else {
            resolved = Path.of(env.userDir(), ".escoria");
        }
        return resolved.toAbsolutePath().normalize();
    }

    private static Path defaultUserDataDirectory(Environment env) {
        String os = env.osName() == null ? "" : env.osName().toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            if (env.appData() != null && !env.appData().isBlank()) {
                return Path.of(env.appData().strip(), "escorIA");
            }
            return Path.of(env.userHome(), "AppData", "Roaming", "escorIA");
        }
        if (os.contains("mac")) {
            return Path.of(env.userHome(), "Library", "Application Support", "escorIA");
        }
        if (env.xdgDataHome() != null && !env.xdgDataHome().isBlank()) {
            return Path.of(env.xdgDataHome().strip(), "escorIA");
        }
        return Path.of(env.userHome(), ".local", "share", "escorIA");
    }

    /**
     * Resolves the directory containing packaged executables ({@code jpackage.app-path} parent when
     * running from an installed image, falling back to {@link #ROOT}).
     */
    public static Path launcherDirectory() {
        String appPath = System.getProperty("jpackage.app-path");
        if (appPath != null && !appPath.isBlank()) {
            Path parent = Path.of(appPath).toAbsolutePath().normalize().getParent();
            if (parent != null) {
                Path normalized = parent.toAbsolutePath().normalize();
                if (Files.isDirectory(normalized)) {
                    return normalized;
                }
            }
        }
        return ROOT;
    }

    /**
     * Locates the installed immutable {@code documentation/} directory across Windows
     * ({@code <app>/documentation}), Linux {@code jpackage} ({@code <app>/bin/../lib/documentation}),
     * and macOS {@code .app} bundles ({@code Contents/MacOS/../documentation}).
     */
    static Path resolveDocumentationDirectory(Path launcherDir) {
        Path direct = launcherDir.resolve("documentation");
        if (Files.isDirectory(direct)) {
            return direct;
        }
        Path linuxLib = launcherDir.resolve("..").resolve("lib").resolve("documentation").normalize();
        if (Files.isDirectory(linuxLib)) {
            return linuxLib;
        }
        Path macContents = launcherDir.resolve("..").resolve("documentation").normalize();
        if (Files.isDirectory(macContents)) {
            return macContents;
        }
        return direct;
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
