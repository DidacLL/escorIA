package escoria.core.files;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Platform;
import com.sun.jna.WString;
import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.files.*;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Objects;

import static java.nio.file.FileVisitResult.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;
import static java.nio.file.StandardOpenOption.*;

public final class FileOperations {
    private FileOperations() {}

    static Path absolute(Path path) {
        if (path == null || path.getFileSystem() != FileSystems.getDefault() || !path.isAbsolute()) {
            throw new IllegalArgumentException("Expected an absolute path on the default filesystem");
        }
        return path;
    }

    static BasicFileAttributes attributes(Path path) throws IOException {
        return Files.readAttributes(absolute(path), BasicFileAttributes.class, NOFOLLOW_LINKS);
    }

    static Path regular(Path path) throws IOException {
        if (!attributes(path).isRegularFile()) throw new IOException("Not a regular file: " + path);
        return path;
    }

    private static Path destination(Path path, Path source) throws IOException {
        absolute(path);
        try {
            if (!attributes(path).isRegularFile()) throw new IOException("Not a regular destination: " + path);
            if (source != null && Files.isSameFile(source, path)) {
                throw new IOException("Source and destination are the same file: " + path);
            }
        } catch (NoSuchFileException absent) {
            // An absent destination is valid. The actual operation checks the parent.
        }
        return path;
    }

    static String readText(Path path, String charset) throws IOException {
        return Charset.forName(charset).newDecoder()
                .decode(ByteBuffer.wrap(Files.readAllBytes(regular(path)))).toString();
    }

    public interface WindowsAttributes extends Library {
        int GetFileAttributesW(WString path);
    }

    private static final class Windows {
        private static final WindowsAttributes ATTRIBUTES = Native.load("kernel32", WindowsAttributes.class);
    }

    private static boolean reparsePoint(Path path) throws IOException {
        if (!Platform.isWindows()) return false;
        int flags = Windows.ATTRIBUTES.GetFileAttributesW(new WString(path.toString()));
        if (flags == -1) throw new IOException("GetFileAttributesW failed for " + path + " (Windows error "
                + Native.getLastError() + ")");
        return (flags & 0x400) != 0;
    }

    public static final class Discover extends Operation<DiscoverFilesInput, DiscoverFilesResult> {
        public Discover(RuntimeBindings bindings) { super(bindings); }

        @Override
        protected DiscoverFilesResult execute(DiscoverFilesInput input) throws IOException {
            Path root = input.root();
            if (input.maxDepth() < 1 || input.maxEntries() < 1) {
                throw new IllegalArgumentException("Discovery depth and entry count must be positive");
            }
            if (!attributes(root).isDirectory() || reparsePoint(root)) {
                throw new IllegalArgumentException("Discovery requires an ordinary directory: " + root);
            }
            var entries = new ArrayList<FileInfo>();
            var problems = new ArrayList<FileProblem>();
            Files.walkFileTree(root, java.util.Set.of(), input.maxDepth(), new SimpleFileVisitor<>() {
                private FileVisitResult entry(Path path, BasicFileAttributes attrs) {
                    entries.add(FileProperties.describe(path, attrs));
                    return entries.size() >= input.maxEntries() ? TERMINATE : CONTINUE;
                }

                private void problem(Path path, IOException failure) {
                    problems.add(new FileProblem(path, failure.toString()));
                }

                @Override
                public FileVisitResult preVisitDirectory(Path path, BasicFileAttributes attrs) throws IOException {
                    if (path.equals(root)) return CONTINUE;
                    FileVisitResult visited = entry(path, attrs);
                    if (visited == TERMINATE) return visited;
                    try {
                        return reparsePoint(path) ? SKIP_SUBTREE : CONTINUE;
                    } catch (IOException failure) {
                        problem(path, failure);
                        return SKIP_SUBTREE;
                    }
                }

                @Override
                public FileVisitResult visitFile(Path path, BasicFileAttributes attrs) throws IOException {
                    if (path.equals(root)) throw new IOException("Discovery root changed: " + root);
                    if (attrs.isDirectory()) {
                        try {
                            reparsePoint(path);
                        } catch (IOException failure) {
                            problem(path, failure);
                        }
                    }
                    return entry(path, attrs);
                }

                @Override
                public FileVisitResult visitFileFailed(Path path, IOException failure) throws IOException {
                    if (path.equals(root)) throw failure;
                    problem(path, failure);
                    return CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path path, IOException failure) throws IOException {
                    if (failure != null) return visitFileFailed(path, failure);
                    return CONTINUE;
                }
            });
            return new DiscoverFilesResult(entries, problems, entries.size() == input.maxEntries());
        }
    }

    public static final class ReadText extends Operation<ReadTextInput, String> {
        public ReadText(RuntimeBindings bindings) { super(bindings); }

        @Override
        protected String execute(ReadTextInput input) throws IOException {
            return readText(input.path(), input.charset());
        }
    }

    public static final class ReadBytes extends Operation<Path, byte[]> {
        public ReadBytes(RuntimeBindings bindings) { super(bindings); }

        @Override
        protected byte[] execute(Path path) throws IOException {
            return Files.readAllBytes(regular(path));
        }
    }

    private abstract static class Write<I> extends Operation<I, Path> {
        Write(RuntimeBindings bindings) { super(bindings); }

        Path write(Path path, byte[] bytes, Collision collision) throws IOException {
            destination(path, null);
            Objects.requireNonNull(collision, "collision");
            try {
                switch (collision) {
                    case FAIL_IF_EXISTS -> Files.write(path, bytes, CREATE_NEW, WRITE);
                    case REPLACE -> Files.write(path, bytes, CREATE, TRUNCATE_EXISTING, WRITE);
                }
            } catch (FileAlreadyExistsException collisionFailure) {
                throw collisionFailure;
            } catch (IOException failure) {
                reportEffect("Write failed, with possible partial changes to " + path);
                throw failure;
            }
            reportEffect("Wrote " + bytes.length + " bytes to " + path + " (" + collision + ")");
            return path;
        }
    }

    public static final class WriteText extends Write<WriteTextInput> {
        public WriteText(RuntimeBindings bindings) { super(bindings); }

        @Override
        protected Path execute(WriteTextInput input) throws IOException {
            var encoded = Charset.forName(input.charset()).newEncoder().encode(CharBuffer.wrap(input.text()));
            byte[] bytes = new byte[encoded.remaining()];
            encoded.get(bytes);
            return write(input.path(), bytes, input.collision());
        }
    }

    public static final class WriteBytes extends Write<WriteBytesInput> {
        public WriteBytes(RuntimeBindings bindings) { super(bindings); }

        @Override
        protected Path execute(WriteBytesInput input) throws IOException {
            return write(input.path(), input.bytes(), input.collision());
        }
    }

    private abstract static class Transfer extends Operation<TransferFileInput, Path> {
        private final boolean moving;

        Transfer(RuntimeBindings bindings, boolean moving) {
            super(bindings);
            this.moving = moving;
        }

        @Override
        protected Path execute(TransferFileInput input) throws IOException {
            Path source = regular(input.source());
            Path target = destination(input.destination(), source);
            CopyOption[] options = switch (input.collision()) {
                case FAIL_IF_EXISTS -> new CopyOption[0];
                case REPLACE -> new CopyOption[]{REPLACE_EXISTING};
            };
            String effect = (moving ? "Move " : "Copy ") + source + " to " + target + " (" + input.collision() + ")";
            try {
                if (moving) Files.move(source, target, options);
                else Files.copy(source, target, options);
            } catch (FileAlreadyExistsException collisionFailure) {
                throw collisionFailure;
            } catch (IOException failure) {
                reportEffect(effect + " failed, with possible partial changes");
                throw failure;
            }
            reportEffect(effect + " completed");
            return target;
        }
    }

    public static final class Copy extends Transfer {
        public Copy(RuntimeBindings bindings) { super(bindings, false); }
    }

    public static final class Move extends Transfer {
        public Move(RuntimeBindings bindings) { super(bindings, true); }
    }
}
