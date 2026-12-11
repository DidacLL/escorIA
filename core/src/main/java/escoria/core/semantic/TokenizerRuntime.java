package escoria.core.semantic;

import ai.djl.util.Utils;

import java.io.IOException;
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
        return "Set RUST_LIBRARY_PATH to the installed tokenizers.dll file";
    }

    public static void ensureOffline() throws IOException {
        System.setProperty("ai.djl.offline", "true");
        if (!Utils.isOfflineMode()) throw new IOException("DJL_OFFLINE must allow offline tokenizer loading");
    }
}
