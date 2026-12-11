package escoria.core.files;

import escoria.callable.files.EntryKind;
import escoria.callable.files.FileInfo;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;

public final class LocalFiles {
    private LocalFiles() {}

    public static Path requireAbsolute(Path path) {
        if (path == null || path.getFileSystem() != FileSystems.getDefault() || !path.isAbsolute()) {
            throw new IllegalArgumentException("Expected an absolute path on the default filesystem: " + path);
        }
        return path;
    }

    /** Resolve explicit paths with the ordinary filesystem semantics. */
    public static Path requireRegularFile(Path path) throws IOException {
        if (!Files.readAttributes(requireAbsolute(path), BasicFileAttributes.class).isRegularFile()) {
            throw new IllegalArgumentException("Expected a regular file: " + path);
        }
        return path;
    }

    static BasicFileAttributes attributes(Path path) throws IOException {
        return Files.readAttributes(requireAbsolute(path), BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
    }

    static FileInfo describe(Path path, BasicFileAttributes attributes) {
        return new FileInfo(path, kind(attributes), attributes.isRegularFile() ? attributes.size() : null,
                attributes.lastModifiedTime().toInstant(), attributes.lastAccessTime().toInstant(),
                attributes.creationTime().toInstant());
    }

    private static EntryKind kind(BasicFileAttributes attributes) {
        if (attributes.isRegularFile()) return EntryKind.REGULAR_FILE;
        if (attributes.isDirectory()) return EntryKind.DIRECTORY;
        if (attributes.isSymbolicLink()) return EntryKind.SYMBOLIC_LINK;
        return EntryKind.OTHER;
    }
}
