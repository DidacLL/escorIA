package escoria.core.files;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.files.EntryKind;
import escoria.callable.files.FileInfo;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;

public final class FileProperties extends Operation<Path, FileInfo> {
    public FileProperties(RuntimeBindings bindings) {
        super(bindings);
    }

    @Override
    protected FileInfo execute(Path path) throws IOException {
        return describe(path, FileOperations.attributes(path));
    }

    static FileInfo describe(Path path, BasicFileAttributes attrs) {
        return new FileInfo(path, kind(attrs), attrs.isRegularFile() ? attrs.size() : null,
                attrs.lastModifiedTime().toInstant(), attrs.lastAccessTime().toInstant(),
                attrs.creationTime().toInstant());
    }

    private static EntryKind kind(BasicFileAttributes attrs) {
        if (attrs.isRegularFile()) return EntryKind.REGULAR_FILE;
        if (attrs.isDirectory()) return EntryKind.DIRECTORY;
        if (attrs.isSymbolicLink()) return EntryKind.SYMBOLIC_LINK;
        return EntryKind.OTHER;
    }
}
