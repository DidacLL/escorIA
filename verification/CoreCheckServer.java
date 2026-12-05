package escoria.core;

import escoria.callable.CheckedWork;
import escoria.callable.Operation;
import escoria.callable.files.EntryKind;
import escoria.callable.files.FileInfo;

import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Objects;

/** Reports independently checked Java outcomes to the test process on stdout. */
public class CoreCheckServer extends CoreRuntime {
    private static final PrintWriter WITNESS = new PrintWriter(System.out, true, StandardCharsets.UTF_8);

    public static void main(String[] args) throws Exception {
        try (var server = new CoreServer(new CoreCheckServer())) {
            WITNESS.println(server.port());
            server.serve();
        }
    }

    @Override
    public <I, O> O observe(Operation<I, O> operation, I input, CheckedWork<O> body) throws Exception {
        Path path = (Path) input;
        O result;
        try {
            result = super.observe(operation, input, body);
        } catch (NoSuchFileException failure) {
            if (path.toString().equals(failure.getFile()) && Files.notExists(path)) {
                WITNESS.println("MISSING " + path);
            } else {
                WITNESS.println("Unexpected missing path: " + failure);
            }
            throw failure;
        }

        var attributes = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        EntryKind kind = attributes.isRegularFile() ? EntryKind.REGULAR_FILE : EntryKind.DIRECTORY;
        Long size = attributes.isRegularFile() ? attributes.size() : null;
        if (result instanceof FileInfo info && path.equals(info.path()) && info.kind() == kind
                && Objects.equals(size, info.sizeBytes()) && attributes.creationTime().toInstant().equals(info.creationTime())
                && attributes.lastModifiedTime().toInstant().equals(info.lastModified()) && info.lastAccess() != null) {
            WITNESS.println(kind + " " + path);
        } else {
            WITNESS.println("Unexpected file properties: " + result);
        }
        return result;
    }
}
