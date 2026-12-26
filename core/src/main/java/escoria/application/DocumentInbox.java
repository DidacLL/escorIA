package escoria.application;

import escoria.core.Core;
import escoria.operations.document.DocumentTextExtract;
import escoria.protocol.ApplicationPaths;

import java.io.IOException;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchService;
import java.util.Locale;
import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Starts native-text extraction when a completed document is dropped into the owner's inbox. */
final class DocumentInbox implements AutoCloseable {

    private static final Logger logger = Logger.getLogger(DocumentInbox.class.getName());
    private static final String DIRECTORY = "document.inbox.directory";

    private final WatchService watch;
    private final Thread listener;

    private DocumentInbox(Core core, Path directory, WatchService watch) {
        this.watch = watch;
        listener = Thread.ofPlatform().name("document-inbox").start(() -> listen(core, directory));
    }

    static DocumentInbox start(Core core) {
        try {
            if (!Files.exists(ApplicationPaths.ESCORIA_PROPERTIES)) return null;
            var settings = new Properties();
            try (var reader = Files.newBufferedReader(ApplicationPaths.ESCORIA_PROPERTIES)) {
                settings.load(reader);
            }
            String configured = settings.getProperty(DIRECTORY);
            if (configured == null || configured.isBlank()) return null;

            Path directory = ApplicationPaths.ROOT.resolve(configured.strip()).toAbsolutePath().normalize();
            var watch = directory.getFileSystem().newWatchService();
            try {
                directory.register(watch, StandardWatchEventKinds.ENTRY_CREATE);
                return new DocumentInbox(core, directory, watch);
            } catch (IOException | RuntimeException | Error failure) {
                try {
                    watch.close();
                } catch (IOException cleanup) {
                    failure.addSuppressed(cleanup);
                }
                throw failure;
            }
        } catch (IOException | IllegalArgumentException failure) {
            logger.log(Level.WARNING, "Cannot start the document inbox. Check " + DIRECTORY, failure);
            return null;
        }
    }

    private void listen(Core core, Path directory) {
        try {
            while (!Thread.currentThread().isInterrupted()) {
                var key = watch.take();
                for (var event : key.pollEvents()) {
                    if (Thread.currentThread().isInterrupted()) return;
                    if (event.kind() == StandardWatchEventKinds.OVERFLOW) {
                        logger.warning("The document inbox could not observe every arrival in " + directory);
                    } else if (event.context() instanceof Path name) {
                        var file = directory.resolve(name);
                        var lower = name.toString().toLowerCase(Locale.ROOT);
                        if ((lower.endsWith(".pdf") || lower.endsWith(".docx")) && Files.isRegularFile(file)) {
                            core.run(DocumentTextExtract.class, new DocumentTextExtract.Input(file.toString()));
                        }
                    }
                }
                if (!key.reset()) return;
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } catch (ClosedWatchServiceException stopped) {
            // Core closed the inbox before draining its Runs.
        }
    }

    @Override
    public void close() throws IOException {
        listener.interrupt();
        try {
            watch.close();
        } finally {
            boolean interrupted = false;
            while (listener.isAlive()) {
                try {
                    listener.join();
                } catch (InterruptedException caught) {
                    interrupted = true;
                }
            }
            if (interrupted) Thread.currentThread().interrupt();
        }
    }
}
