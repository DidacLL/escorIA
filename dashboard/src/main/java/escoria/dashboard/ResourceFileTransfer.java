package escoria.dashboard;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.ZipInputStream;

/** Ordinary file transfer helpers used by explicit owner resource setup actions. */
final class ResourceFileTransfer {
    private static final Logger LOG = Logger.getLogger(ResourceFileTransfer.class.getName());
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(15);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(90);
    private static final int BUFFER_BYTES = 64 * 1024;

    private ResourceFileTransfer() {}

    static HttpClient httpClient() {
        return HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    }

    /**
     * Streams a single file into a fresh staging path in a single pass, checking HTTP status before
     * creating the target file and computing SHA-256 inline while writing.
     */
    static void download(HttpClient client, URI source, Path target, long expectedBytes,
                         String sha256, LongConsumer progress, BooleanSupplier cancelled) throws IOException {
        checkCancelled(cancelled);
        Files.createDirectories(target.toAbsolutePath().normalize().getParent());
        var request = HttpRequest.newBuilder(source)
            .header("User-Agent", "escorIA resource setup")
            .timeout(REQUEST_TIMEOUT)
            .GET().build();
        var pending = client.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream());
        HttpResponse<InputStream> response;
        try {
            while (true) {
                checkCancelled(cancelled);
                try {
                    response = pending.get(100, TimeUnit.MILLISECONDS);
                    break;
                } catch (TimeoutException waiting) {
                    // Continue polling for cancellation while awaiting response headers.
                }
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new CancellationException("Resource setup cancelled");
        } catch (ExecutionException failed) {
            var cause = failed.getCause();
            if (cause instanceof IOException io) throw io;
            throw new IOException("Download failed from " + source.getHost(), cause);
        } finally {
            if (!pending.isDone()) pending.cancel(true);
        }

        try (InputStream body = response.body()) {
            if (response.statusCode() != 200) {
                throw new IOException("Download returned HTTP " + response.statusCode() + " for " + source.getHost());
            }
            MessageDigest digest = (sha256 != null && !sha256.isBlank()) ? sha256Digest() : null;
            long written = 0L;
            long lastReported = 0L;
            try (var output = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                byte[] buffer = new byte[BUFFER_BYTES];
                int read;
                while ((read = body.read(buffer)) != -1) {
                    checkCancelled(cancelled);
                    output.write(buffer, 0, read);
                    if (digest != null) digest.update(buffer, 0, read);
                    written += read;
                    if (written - lastReported >= 256 * 1024) {
                        lastReported = written;
                        progress.accept(written);
                    }
                }
            }
            if (written == 0L) {
                throw new IOException("File is missing or empty: " + target.getFileName());
            }
            if (expectedBytes > 0 && written != expectedBytes) {
                throw new IOException("Unexpected file size for " + target.getFileName()
                    + " (expected " + expectedBytes + ", received " + written + ")");
            }
            if (digest != null) {
                String actual = HexFormat.of().formatHex(digest.digest());
                if (!actual.equalsIgnoreCase(sha256)) {
                    throw new IOException("SHA-256 mismatch for " + target.getFileName());
                }
            }
            progress.accept(written);
        }
    }

    static void verifyFile(Path file, long expectedBytes, String sha256,
                           BooleanSupplier cancelled) throws IOException {
        checkCancelled(cancelled);
        if (!Files.isRegularFile(file) || Files.size(file) == 0) {
            throw new IOException("File is missing or empty: " + file.getFileName());
        }
        long size = Files.size(file);
        if (expectedBytes > 0 && size != expectedBytes) {
            throw new IOException("Unexpected file size for " + file.getFileName()
                + " (expected " + expectedBytes + ", received " + size + ")");
        }
        if (sha256 == null || sha256.isBlank()) {
            return;
        }
        MessageDigest digest = sha256Digest();
        try (InputStream input = Files.newInputStream(file)) {
            byte[] buffer = new byte[BUFFER_BYTES];
            int read;
            while ((read = input.read(buffer)) != -1) {
                checkCancelled(cancelled);
                digest.update(buffer, 0, read);
            }
        }
        String actual = HexFormat.of().formatHex(digest.digest());
        if (!actual.equalsIgnoreCase(sha256)) {
            throw new IOException("SHA-256 mismatch for " + file.getFileName());
        }
    }

    private static MessageDigest sha256Digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError("SHA-256 unavailable", impossible);
        }
    }

    /** Extracts one complete ZIP into a fresh staging tree, keeping entries inside that tree. */
    static void extractZip(Path archive, Path destination, LongConsumer unpackedBytes,
                           BooleanSupplier cancelled) throws IOException {
        checkCancelled(cancelled);
        Files.createDirectories(destination);
        long total = 0;
        int entries = 0;
        try (var zip = new ZipInputStream(Files.newInputStream(archive))) {
            byte[] buffer = new byte[BUFFER_BYTES];
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                checkCancelled(cancelled);
                entries++;
                Path target = safeChild(destination, entry.getName());
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                } else {
                    if (target.equals(destination.toAbsolutePath().normalize())) {
                        throw new IOException("Invalid ZIP file entry: " + entry.getName());
                    }
                    Files.createDirectories(target.getParent());
                    try (var output = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW)) {
                        int read;
                        while ((read = zip.read(buffer)) != -1) {
                            checkCancelled(cancelled);
                            output.write(buffer, 0, read);
                            total += read;
                            unpackedBytes.accept(total);
                        }
                    }
                    // ZipInputStream does not preserve Unix external attributes; ensure extracted
                    // extensionless native launchers remain executable on Unix hosts.
                    if (File.separatorChar != '\\') {
                        String leaf = target.getFileName().toString();
                        if (leaf.equals("llama") || leaf.equals("llama-cli")) {
                            target.toFile().setExecutable(true, false);
                        }
                    }
                }
                zip.closeEntry();
            }
        }
        if (entries == 0) {
            throw new IOException("ZIP archive contains no entries: " + archive.getFileName());
        }
    }

    static Path safeChild(Path root, String relative) throws IOException {
        if (relative == null || relative.isBlank()) {
            throw new IOException("Missing relative resource path");
        }
        Path base = root.toAbsolutePath().normalize();
        Path child;
        try {
            Path name = Path.of(relative.replace('\\', '/'));
            child = base.resolve(name).normalize();
            if (name.isAbsolute() || !child.startsWith(base)) {
                throw new IOException("Resource path leaves its staging directory: " + relative);
            }
        } catch (java.nio.file.InvalidPathException invalid) {
            throw new IOException("Invalid resource path: " + relative, invalid);
        }
        return child;
    }

    /** Deletes only a temporary tree created and owned by the setup action. */
    static void deleteTree(Path ownedTemporary) throws IOException {
        if (ownedTemporary == null || Files.notExists(ownedTemporary)) {
            return;
        }
        Files.walkFileTree(ownedTemporary, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path directory, IOException failure) throws IOException {
                if (failure != null) {
                    throw failure;
                }
                Files.delete(directory);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    /** Cleans up a temporary tree without masking an existing failure or cancellation. */
    static void cleanupTree(Path ownedTemporary, Throwable primary) {
        try {
            deleteTree(ownedTemporary);
        } catch (IOException cleanup) {
            if (primary != null) primary.addSuppressed(cleanup);
            else LOG.log(Level.WARNING, "Could not clean up temporary setup directory " + ownedTemporary, cleanup);
        }
    }

    static void checkCancelled(BooleanSupplier cancelled) {
        if (Thread.currentThread().isInterrupted() || cancelled.getAsBoolean()) {
            throw new CancellationException("Resource setup cancelled");
        }
    }

    static void moveDirectory(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException unsupported) {
            Files.move(source, target);
        }
    }

    static boolean versionAtLeast(String actual, String minimum) {
        if (actual == null || actual.isBlank() || minimum == null || minimum.isBlank()) return false;
        try {
            String[] a = actual.strip().split("\\.");
            String[] b = minimum.strip().split("\\.");
            for (int i = 0; i < Math.max(a.length, b.length); i++) {
                int left = i < a.length ? Integer.parseInt(a[i]) : 0;
                int right = i < b.length ? Integer.parseInt(b[i]) : 0;
                if (left != right) return left > right;
            }
            return true;
        } catch (NumberFormatException invalid) {
            return false;
        }
    }

    static void destroyProcessTree(Process process) {
        if (process != null && process.isAlive()) {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
            process.destroyForcibly();
        }
    }

    static String formatBytes(long bytes) {
        if (bytes < 0) return "not reported";
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024L * 1024L) return String.format(Locale.ROOT, "%.0f KiB", bytes / 1024.0);
        if (bytes < 1024L * 1024L * 1024L) {
            return String.format(Locale.ROOT, "%.0f MiB", bytes / (1024.0 * 1024));
        }
        return String.format(Locale.ROOT, "%.1f GiB", bytes / (1024.0 * 1024 * 1024));
    }

    record CommandResult(int exitCode, String output) {}

    /** Runs a short-lived native verification command with cooperative cancellation and bounded wait. */
    static CommandResult runCommand(ProcessBuilder builder, long timeoutSeconds,
                                    AtomicReference<Process> activeProcess, BooleanSupplier cancelled,
                                    String timeoutMessage, String cancelMessage) throws IOException {
        checkCancelled(cancelled);
        Path log = Files.createTempFile("escoria-setup-check-", ".log");
        Process process = null;
        try {
            builder.redirectErrorStream(true).redirectOutput(log.toFile());
            process = builder.start();
            if (activeProcess != null) activeProcess.set(process);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds);
            while (!process.waitFor(100, TimeUnit.MILLISECONDS)) {
                checkCancelled(cancelled);
                if (System.nanoTime() >= deadline) throw new IOException(timeoutMessage);
            }
            checkCancelled(cancelled);
            String output = new String(Files.readAllBytes(log), StandardCharsets.UTF_8);
            return new CommandResult(process.exitValue(), output);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new CancellationException(cancelMessage);
        } finally {
            if (process != null) {
                if (activeProcess != null) activeProcess.compareAndSet(process, null);
                destroyProcessTree(process);
            }
            Files.deleteIfExists(log);
        }
    }
}
