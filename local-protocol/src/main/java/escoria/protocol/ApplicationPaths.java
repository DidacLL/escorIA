package escoria.protocol;

import java.nio.file.Path;

public final class ApplicationPaths {

    public static final Path ROOT =
        Path.of(System.getProperty("escoria.root"));

    public static final Path CONFIGURATION =
        ROOT.resolve("configuration");

    public static final Path INFORMATION =
        ROOT.resolve("information");

    public static final Path CLASSES =
        ROOT.resolve("classes");

    public static final Path LOGS =
        ROOT.resolve("logs");

    private ApplicationPaths() {}
}
