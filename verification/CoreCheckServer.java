package escoria.core;

import escoria.callable.files.EntryKind;
import escoria.callable.files.FileInfo;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Objects;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

/** Starts the production endpoint and checks the actual values it logs at the call boundary. */
public class CoreCheckServer {
    private static final PrintWriter WITNESS = new PrintWriter(System.out, true, StandardCharsets.UTF_8);

    public static void main(String[] args) throws IOException {
        var logger = Logger.getLogger(CoreRuntime.class.getName());
        logger.setUseParentHandlers(false);
        logger.setLevel(Level.FINER);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getParameters() != null && record.getParameters()[0] instanceof FileInfo info) {
                    verifyProperties(info);
                } else if (record.getThrown() instanceof NoSuchFileException failure) {
                    WITNESS.println("MISSING " + failure.getFile());
                } else if (record.getThrown() != null) {
                    WITNESS.println("Unexpected failure: " + record.getThrown());
                }
            }

            @Override public void flush() {}
            @Override public void close() {}
        });

        try (var server = new CoreServer()) {
            WITNESS.println(server.port());
            server.serve();
        }
    }

    private static void verifyProperties(FileInfo info) {
        try {
            var attributes = Files.readAttributes(info.path(), BasicFileAttributes.class,
                    LinkOption.NOFOLLOW_LINKS);
            EntryKind kind = attributes.isRegularFile() ? EntryKind.REGULAR_FILE : EntryKind.DIRECTORY;
            Long size = attributes.isRegularFile() ? attributes.size() : null;
            if (info.kind() == kind && Objects.equals(size, info.sizeBytes())
                    && attributes.creationTime().toInstant().equals(info.creationTime())
                    && attributes.lastModifiedTime().toInstant().equals(info.lastModified())
                    && info.lastAccess() != null) {
                WITNESS.println(kind + " " + info.path());
                return;
            }
        } catch (IOException e) {
            WITNESS.println("Could not check the actual file properties: " + e);
            return;
        }
        WITNESS.println("Unexpected file properties: " + info);
    }
}
