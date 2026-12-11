package escoria.core.files;

import com.sun.jna.Native;
import com.sun.jna.Platform;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.win32.StdCallLibrary;
import escoria.callable.files.DiscoverFilesInput;
import escoria.callable.files.DiscoverFilesResult;
import escoria.callable.files.FileInfo;
import escoria.callable.files.FileProblem;

import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static java.nio.file.FileVisitResult.CONTINUE;
import static java.nio.file.FileVisitResult.SKIP_SUBTREE;
import static java.nio.file.FileVisitResult.TERMINATE;

public final class FileDiscovery {
    // The JDK Windows provider uses extended-length syntax above this directory-path threshold.
    private static final int WINDOWS_DIRECTORY_PATH_LIMIT = 247;
    private static final int INVALID_FILE_ATTRIBUTES = -1;
    private static final int FILE_ATTRIBUTE_REPARSE_POINT = 0x400;

    private FileDiscovery() {}

    public static DiscoverFilesResult discover(DiscoverFilesInput input) throws IOException {
        if (input.maxDepth() < 1 || input.maxEntries() < 1) {
            throw new IllegalArgumentException("File discovery depth and entry limit must be positive");
        }
        Path root = input.root();
        if (!LocalFiles.attributes(root).isDirectory() || isWindowsReparsePoint(root)) {
            throw new IllegalArgumentException("Discovery root must be a directory without a final link: " + root);
        }
        var visitor = new DiscoveryVisitor(root, input.maxEntries());
        Files.walkFileTree(root, Set.of(), input.maxDepth(), visitor);
        return new DiscoverFilesResult(visitor.entries, visitor.problems, visitor.entries.size() == input.maxEntries());
    }

    private static boolean isWindowsReparsePoint(Path path) throws IOException {
        if (!Platform.isWindows()) return false;
        int attributes = Kernel.INSTANCE.GetFileAttributesW(new WString(extendedWindowsPath(path)));
        if (attributes == INVALID_FILE_ATTRIBUTES) {
            throw new FileSystemException(path.toString(), null,
                    "GetFileAttributesW failed (Windows error " + Native.getLastError() + ")");
        }
        return (attributes & FILE_ATTRIBUTE_REPARSE_POINT) != 0;
    }

    private static String extendedWindowsPath(Path path) throws IOException {
        String original = path.toString();
        if (original.length() <= WINDOWS_DIRECTORY_PATH_LIMIT) return original;

        // Let Windows resolve the spelling before adding the prefix, as NIO does.
        // The operation still uses and returns the caller's original Java Path.
        char[] resolved = new char[original.length() + 1];
        int length = Kernel.INSTANCE.GetFullPathNameW(new WString(original), resolved.length, resolved, null);
        if (length == 0) throw nativeFailure(path, "GetFullPathNameW");
        if (length >= resolved.length) throw new FileSystemException(original, null,
                "Unrepresentable extended-length Windows path");
        String full = new String(resolved, 0, length);
        if (full.startsWith("\\\\")) return "\\\\?\\UNC\\" + full.substring(2);
        return "\\\\?\\" + full;
    }

    private static FileSystemException nativeFailure(Path path, String operation) {
        return new FileSystemException(path.toString(), null,
                operation + " failed (Windows error " + Native.getLastError() + ")");
    }

    private interface Kernel extends StdCallLibrary {
        Kernel INSTANCE = Native.load("kernel32", Kernel.class);

        int GetFileAttributesW(WString path);

        int GetFullPathNameW(WString path, int bufferLength, char[] buffer, Pointer filePart);
    }

    private static final class DiscoveryVisitor extends SimpleFileVisitor<Path> {
        private final Path root;
        private final int limit;
        private final List<FileInfo> entries = new ArrayList<>();
        private final List<FileProblem> problems = new ArrayList<>();

        DiscoveryVisitor(Path root, int limit) {
            this.root = root;
            this.limit = limit;
        }

        @Override
        public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) {
            if (directory.equals(root)) return CONTINUE;
            entries.add(LocalFiles.describe(directory, attributes));
            boolean skip = skipDirectory(directory);
            if (entries.size() == limit) return TERMINATE;
            return skip ? SKIP_SUBTREE : CONTINUE;
        }

        @Override
        public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
            if (file.equals(root)) throw new IOException("Discovery root ceased to be a directory: " + root);
            entries.add(LocalFiles.describe(file, attributes));
            // At the depth boundary NIO exposes directories through visitFile.
            if (attributes.isDirectory()) skipDirectory(file);
            return entries.size() == limit ? TERMINATE : CONTINUE;
        }

        @Override
        public FileVisitResult visitFileFailed(Path file, IOException failure) throws IOException {
            if (file.equals(root)) throw failure;
            recordProblem(file, failure);
            return CONTINUE;
        }

        @Override
        public FileVisitResult postVisitDirectory(Path directory, IOException failure) throws IOException {
            return failure == null ? CONTINUE : visitFileFailed(directory, failure);
        }

        private boolean skipDirectory(Path directory) {
            try {
                return isWindowsReparsePoint(directory);
            } catch (IOException failure) {
                recordProblem(directory, failure);
                return true;
            }
        }

        private void recordProblem(Path path, IOException failure) {
            problems.add(new FileProblem(path, failure.getMessage() == null
                    ? failure.getClass().getSimpleName() : failure.getMessage()));
        }
    }
}
