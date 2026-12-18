package escoria.protocol;

import java.nio.file.Path;

public final class ApplicationPaths {

    public static final Path HOME =
        Path.of(System.getProperty("user.home"), "escoria");

    public static final Path CONFIGURATION =
        HOME.resolve("configuration");

    public static final Path INFORMATION =
        HOME.resolve("information");

    public static final Path CLASSES =
        HOME.resolve("classes");

    public static final Path LOGS =
        HOME.resolve("logs");

    private ApplicationPaths() {}
}
