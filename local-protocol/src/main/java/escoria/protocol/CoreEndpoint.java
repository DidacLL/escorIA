package escoria.protocol;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;

import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

/** The local descriptor published by the core after it is ready to accept requests. */
public final class CoreEndpoint {
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY);

    private CoreEndpoint() {}

    public static Path applicationData() {
        String localData = System.getenv("LOCALAPPDATA");
        if (localData != null && !localData.isBlank()) {
            return Path.of(localData, "escorIA");
        }
        return Path.of(System.getProperty("user.home"), ".local", "share", "escorIA");
    }

    public static Path descriptor(Path applicationData) {
        return applicationData.resolve("core.json");
    }

    public static int readPort(Path applicationData) throws IOException {
        var descriptor = descriptor(applicationData);
        try (var reader = Files.newBufferedReader(descriptor)) {
            var object = JSON.readTree(reader);
            var port = object == null ? null : object.get("port");
            if (port == null || !port.isIntegralNumber() || !port.canConvertToInt()
                    || port.intValue() < 1 || port.intValue() > 65535) {
                throw new IOException("Invalid core port in " + descriptor);
            }
            return port.intValue();
        }
    }

    public static void publish(Path applicationData, int port) throws IOException {
        var descriptor = descriptor(applicationData);
        var temporary = Files.createTempFile(applicationData, "core-", ".json");
        try {
            JSON.writeValue(temporary.toFile(), JSON.createObjectNode().put("port", port));
            try {
                Files.move(temporary, descriptor, ATOMIC_MOVE, REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, descriptor, REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
