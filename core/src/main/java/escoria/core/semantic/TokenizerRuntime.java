package escoria.core.semantic;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

public final class TokenizerRuntime {
    private TokenizerRuntime() {}

    public static String unavailableReason() {
        if (!System.getProperty("os.name").startsWith("Windows")) return null;
        String override = System.getenv("RUST_LIBRARY_PATH");
        if (override == null) override = System.getProperty("RUST_LIBRARY_PATH");
        if (override != null) {
            try {
                Path library = Path.of(override);
                if (library.isAbsolute() && Files.isRegularFile(library) && Files.isReadable(library)) return null;
            } catch (InvalidPathException invalid) {
                return invalid.getMessage();
            }
        }
        String launcher = System.getProperty("jpackage.app-path");
        if (override == null && launcher != null) {
            var library = Path.of(launcher).toAbsolutePath().resolveSibling("app/native/tokenizer/tokenizers.dll");
            if (Files.isRegularFile(library) && Files.isReadable(library)) {
                System.setProperty("RUST_LIBRARY_PATH", library.toString());
                return null;
            }
        }
        return "Set RUST_LIBRARY_PATH to a readable tokenizer library file";
    }
}
