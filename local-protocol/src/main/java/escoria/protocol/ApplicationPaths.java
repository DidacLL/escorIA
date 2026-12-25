package escoria.protocol;

import java.nio.file.Path;

/**
 * Shared writable directories for an installed escorIA instance.
 *
 * <p>The native launchers (Core and Dashboard) pass {@code -Descoria.root=<install-dir>}.
 * Both processes resolve configuration, owner information, compiled Routine classes
 * and ordinary log files from the same root without depending on each other.
 */
public final class ApplicationPaths {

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

    private ApplicationPaths() {}
}
