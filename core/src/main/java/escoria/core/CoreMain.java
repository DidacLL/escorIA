package escoria.core;

import escoria.protocol.CoreEndpoint;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;

import static java.nio.file.StandardOpenOption.CREATE;
import static java.nio.file.StandardOpenOption.WRITE;

/** Entry point for the resident core, including the packaged sibling launcher. */
public final class CoreMain {
    private CoreMain() {}

    public static void main(String[] args) throws IOException {
        Path applicationData = dataDirectory(args);
        Files.createDirectories(applicationData);
        try (var channel = FileChannel.open(applicationData.resolve("core.lock"), CREATE, WRITE);
             var lock = channel.tryLock()) {
            if (lock == null) return;

            // Only the lock holder publishes or removes the descriptor.
            try {
                try (var server = new CoreServer(applicationData)) {
                    CoreEndpoint.publish(applicationData, server.port());
                    server.serve();
                }
            } finally {
                Files.deleteIfExists(CoreEndpoint.descriptor(applicationData));
            }
        }
        // A Routine can create its own non-daemon Java threads.
        System.exit(0);
    }

    private static Path dataDirectory(String[] args) {
        if (args.length == 0) return CoreEndpoint.applicationData();
        if (args.length == 2 && "--data-dir".equals(args[0])) {
            return Path.of(args[1]).toAbsolutePath();
        }
        throw new IllegalArgumentException("Expected no arguments or --data-dir <directory>");
    }
}
