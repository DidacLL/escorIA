package escoria.core;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/**
 * OS-agnostic contract for managing user-scoped file manager right-click context menu entries
 * owned by {@link ContextMenuTrigger}.
 */
interface ContextMenuRegistry {

    enum Target { FILES, DIRECTORIES, DIRECTORY_BACKGROUND, FILES_AND_DIRECTORIES }

    void register(
        UUID triggerId,
        String label,
        Target target,
        List<String> normalizedExtensions,
        Path coreRoot
    ) throws IOException;

    void unregister(UUID triggerId);

    /** Removes escorIA-owned entries which this session did not register at startup. */
    void reconcile();

    /** Selects the platform-specific implementation for the current operating system. */
    static ContextMenuRegistry platformDefault() {
        if (WindowsContextMenuRegistry.isSupported()) {
            return new WindowsContextMenuRegistry();
        }
        return new Unsupported();
    }

    final class Unsupported implements ContextMenuRegistry {
        private static final String OS_NAME = System.getProperty("os.name", "this OS");

        @Override
        public void register(
            UUID triggerId,
            String label,
            Target target,
            List<String> normalizedExtensions,
            Path coreRoot
        ) throws IOException {
            throw new IOException("Context menu triggers are not yet implemented for " + OS_NAME + ".");
        }

        @Override
        public void unregister(UUID triggerId) {}

        @Override
        public void reconcile() {}
    }
}
