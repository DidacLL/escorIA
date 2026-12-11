package escoria.core.files;

import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.files.FileInfo;

import java.io.IOException;
import java.nio.file.Path;

public final class FileProperties extends Operation<Path, FileInfo> {
    public FileProperties(RuntimeBindings bindings) {
        super(bindings);
    }

    @Override
    protected FileInfo execute(Path path) throws IOException {
        return LocalFiles.describe(path, LocalFiles.attributes(path));
    }
}
