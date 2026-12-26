package escoria.dashboard;

import java.awt.image.BufferedImage;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.image.Image;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.PixelReader;
import javafx.scene.input.Clipboard;
import javafx.scene.input.Dragboard;
import javafx.scene.input.TransferMode;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import javax.imageio.ImageIO;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.TargetDataLine;

/**
 * Media, file-chooser, clipboard image, UTF-8 text loading, and WAV audio recording helpers
 * for {@link OperationInput}.
 *
 * <p>Manages temp-file retention so PNG/WAV files created for an input stay on disk across
 * asynchronous Core submissions (cleaned by a single JVM shutdown hook), while superseded
 * unsubmitted temp files are cleaned up on re-paste, re-record, clear, or {@link #dispose()}.
 */
final class InputMediaSupport {

    static final AudioFormat SPEECH_PCM = new AudioFormat(16_000f, 16, 1, true, false);

    private static final Set<String> IMAGE_EXTENSIONS = Set.of(
        ".png", ".jpg", ".jpeg", ".gif", ".bmp", ".webp", ".tif", ".tiff"
    );

    private static final Set<Path> SHUTDOWN_TEMP_FILES = ConcurrentHashMap.newKeySet();

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            for (Path path : SHUTDOWN_TEMP_FILES) {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // Best-effort cleanup on JVM exit.
                }
            }
            SHUTDOWN_TEMP_FILES.clear();
        }, "escoria-temp-cleanup"));
    }

    private static Path trackForShutdown(Path path) {
        Path normalized = path.toAbsolutePath().normalize();
        SHUTDOWN_TEMP_FILES.add(normalized);
        return normalized;
    }

    private final Set<Path> unsubmittedTempFiles = ConcurrentHashMap.newKeySet();
    private final Map<Object, Path> fieldTempFiles = new ConcurrentHashMap<>();
    private final Object tempFileLock = new Object();
    private final AtomicLong invalidationEpoch = new AtomicLong(0);

    private volatile RecordingSession activeSession;

    static final class RecordingSession {
        final Object fieldKey;
        final long epoch;
        final Runnable onReset;
        final AtomicBoolean recording = new AtomicBoolean(true);
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        volatile TargetDataLine line;
        volatile Thread thread;

        RecordingSession(Object fieldKey, long epoch, Runnable onReset) {
            this.fieldKey = fieldKey;
            this.epoch = epoch;
            this.onReset = onReset;
        }
    }

    /** Registers a temp file for a field, deleting any previous unsubmitted temp file for that field. */
    Path registerTempFile(Object fieldKey, Path tempFile) {
        Path normalized = trackForShutdown(tempFile);
        synchronized (tempFileLock) {
            if (fieldKey != null) {
                Path previous = fieldTempFiles.put(fieldKey, normalized);
                if (previous != null && !previous.equals(normalized) && unsubmittedTempFiles.remove(previous)) {
                    deleteQuietly(previous);
                }
            }
            unsubmittedTempFiles.add(normalized);
        }
        return normalized;
    }

    /** Marks a single path as submitted so Core can read it asynchronously after submit. */
    void markSubmitted(Path file) {
        if (file == null) {
            return;
        }
        synchronized (tempFileLock) {
            unsubmittedTempFiles.remove(file.toAbsolutePath().normalize());
        }
    }

    /** Marks any temp files referenced in an extracted value tree (String/Map/List) as submitted. */
    void markSubmittedValues(Object value) {
        if (value == null || unsubmittedTempFiles.isEmpty()) {
            return;
        }
        if (value instanceof Path path) {
            markSubmitted(path);
        } else if (value instanceof String text) {
            if (!text.isBlank()) {
                try {
                    markSubmitted(Path.of(text));
                } catch (InvalidPathException ignored) {
                    // Not a filesystem path.
                }
            }
        } else if (value instanceof Map<?, ?> map) {
            for (Object entryValue : map.values()) {
                markSubmittedValues(entryValue);
            }
        } else if (value instanceof Collection<?> items) {
            for (Object item : items) {
                markSubmittedValues(item);
            }
        }
    }

    /** Returns an unmodifiable snapshot of currently tracked unsubmitted temp files. */
    Set<Path> unsubmittedTempFiles() {
        return Set.copyOf(unsubmittedTempFiles);
    }

    /** Deletes all unsubmitted temp files while leaving submitted temp files intact for Core. */
    void clearUnsubmittedTempFiles() {
        invalidationEpoch.incrementAndGet();
        synchronized (tempFileLock) {
            var iterator = unsubmittedTempFiles.iterator();
            while (iterator.hasNext()) {
                Path path = iterator.next();
                iterator.remove();
                deleteQuietly(path);
            }
            fieldTempFiles.clear();
        }
    }

    /** Cancels any active audio recording and deletes all unsubmitted temp files. */
    void dispose() {
        cancelRecording();
        clearUnsubmittedTempFiles();
    }

    long invalidationEpoch() {
        return invalidationEpoch.get();
    }

    RecordingSession createSession(Object fieldKey, Runnable onReset) {
        return new RecordingSession(fieldKey, invalidationEpoch.get(), onReset);
    }

    boolean isRecording() {
        RecordingSession session = activeSession;
        return session != null && session.recording.get();
    }

    boolean isRecordingFor(Object fieldKey) {
        RecordingSession session = activeSession;
        return session != null && session.recording.get() && Objects.equals(session.fieldKey, fieldKey);
    }

    /** Encodes a JavaFX {@link Image} to a temporary PNG file without requiring {@code javafx-swing}. */
    static Path encodeImageToTempPng(Image image) throws IOException {
        if (image == null || image.isError() || image.getWidth() < 1 || image.getHeight() < 1) {
            throw new IllegalArgumentException("Image is empty or unreadable.");
        }
        PixelReader reader = image.getPixelReader();
        if (reader == null) {
            throw new IOException("Image pixel data is not available.");
        }
        int width = (int) image.getWidth();
        int height = (int) image.getHeight();
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Image dimensions must be positive.");
        }
        int[] argb = new int[Math.multiplyExact(width, height)];
        reader.getPixels(0, 0, width, height, PixelFormat.getIntArgbInstance(), argb, 0, width);

        BufferedImage buffered = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        buffered.setRGB(0, 0, width, height, argb, 0, width);

        Path temp = trackForShutdown(Files.createTempFile("escoria-image-", ".png"));
        if (!ImageIO.write(buffered, "png", temp.toFile())) {
            deleteQuietly(temp);
            throw new IOException("No PNG writer is available.");
        }
        return temp;
    }

    Path saveImageToTempPng(Object fieldKey, Image image) throws IOException {
        return registerTempFile(fieldKey, encodeImageToTempPng(image));
    }

    /**
     * Reads an image or local file from the system clipboard.
     *
     * @return path to the chosen file or newly written PNG temp file, or {@code null} when clipboard has neither.
     */
    Path pasteImageOrFileFromClipboard(Object fieldKey) throws IOException {
        Clipboard clipboard = Clipboard.getSystemClipboard();
        if (clipboard.hasImage() && clipboard.getImage() != null) {
            return saveImageToTempPng(fieldKey, clipboard.getImage());
        }
        if (clipboard.hasFiles() && !clipboard.getFiles().isEmpty()) {
            List<File> files = clipboard.getFiles();
            for (File candidate : files) {
                Path path = candidate.toPath();
                if (Files.isRegularFile(path) && isLikelyImageFile(path)) {
                    return path;
                }
            }
            for (File candidate : files) {
                Path path = candidate.toPath();
                if (Files.isRegularFile(path)) {
                    return path;
                }
            }
        }
        return null;
    }

    void attachDropTarget(
        Node target,
        Object fieldKey,
        boolean acceptImages,
        boolean directoriesOnly,
        Consumer<Path> onPath,
        Consumer<String> onError
    ) {
        target.setOnDragOver(event -> {
            Dragboard db = event.getDragboard();
            boolean hasFiles = db.hasFiles() && !db.getFiles().isEmpty();
            boolean hasImage = acceptImages && db.hasImage();
            if (hasFiles || hasImage) {
                event.acceptTransferModes(TransferMode.COPY_OR_MOVE);
                event.consume();
            }
        });
        target.setOnDragDropped(event -> {
            Dragboard db = event.getDragboard();
            boolean completed = false;
            if (db.hasFiles() && !db.getFiles().isEmpty()) {
                Path dropped = db.getFiles().get(0).toPath();
                if (directoriesOnly && !Files.isDirectory(dropped)) {
                    if (onError != null) {
                        onError.accept("Drop a folder rather than a file.");
                    }
                } else {
                    onPath.accept(dropped);
                    completed = true;
                }
            } else if (acceptImages && db.hasImage() && db.getImage() != null) {
                try {
                    Path saved = saveImageToTempPng(fieldKey, db.getImage());
                    onPath.accept(saved);
                    completed = true;
                } catch (IOException | IllegalArgumentException failure) {
                    if (onError != null) {
                        onError.accept("Could not read dropped image: " + failure.getMessage());
                    }
                }
            }
            event.setDropCompleted(completed);
            event.consume();
        });
    }

    static boolean isLikelyImageFile(Path path) {
        if (path == null || path.getFileName() == null) {
            return false;
        }
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        int dot = name.lastIndexOf('.');
        return dot >= 0 && IMAGE_EXTENSIONS.contains(name.substring(dot));
    }

    /** Loads a bounded asynchronous preview image so large files never freeze the FX thread. */
    static Image loadBoundedPreview(
        Path path,
        double maxWidth,
        double maxHeight,
        Consumer<Image> onReady,
        Consumer<String> onInfo
    ) {
        Image image = new Image(path.toUri().toString(), maxWidth, maxHeight, true, true, true);
        Runnable sync = () -> {
            if (image.isError()) {
                if (onReady != null) onReady.accept(null);
                if (onInfo != null) onInfo.accept("Preview unavailable");
            } else if (image.getProgress() >= 1.0 && image.getWidth() > 0 && image.getHeight() > 0) {
                if (onReady != null) onReady.accept(image);
                if (onInfo != null) {
                    onInfo.accept(String.format("%s (%d × %d preview)",
                        path.getFileName(), (int) image.getWidth(), (int) image.getHeight()));
                }
            }
        };
        if (image.isError() || image.getProgress() >= 1.0) {
            sync.run();
        } else {
            image.progressProperty().addListener((obs, oldVal, newVal) -> sync.run());
            image.errorProperty().addListener((obs, oldVal, newVal) -> sync.run());
        }
        return image;
    }

    static Window ownerWindow(Node node) {
        return node == null || node.getScene() == null ? null : node.getScene().getWindow();
    }

    static Path chooseOpenFile(Node owner, String title, FileChooser.ExtensionFilter... filters) {
        FileChooser chooser = new FileChooser();
        if (title != null && !title.isBlank()) {
            chooser.setTitle(title);
        }
        if (filters != null && filters.length > 0) {
            chooser.getExtensionFilters().addAll(filters);
        }
        File chosen = chooser.showOpenDialog(ownerWindow(owner));
        return chosen == null ? null : chosen.toPath();
    }

    static Path chooseDirectory(Node owner, String title) {
        DirectoryChooser chooser = new DirectoryChooser();
        if (title != null && !title.isBlank()) {
            chooser.setTitle(title);
        }
        File chosen = chooser.showDialog(ownerWindow(owner));
        return chosen == null ? null : chosen.toPath();
    }

    static String readUtf8Text(Path file) throws IOException {
        if (file == null || !Files.isRegularFile(file)) {
            throw new IOException("File not found: " + file);
        }
        return Files.readString(file, StandardCharsets.UTF_8);
    }

    /** Writes raw 16 kHz 16-bit mono PCM bytes to a WAV file. */
    static Path writePcmToWav(byte[] pcmBytes, Path target) throws IOException {
        int frameSize = SPEECH_PCM.getFrameSize();
        long frameLength = frameSize > 0 ? pcmBytes.length / frameSize : 0;
        try (var in = new ByteArrayInputStream(pcmBytes);
             var ais = new AudioInputStream(in, SPEECH_PCM, frameLength)) {
            AudioSystem.write(ais, AudioFileFormat.Type.WAVE, target.toFile());
        }
        return target;
    }

    static Path writePcmFileToWav(Path rawPcmFile, long totalBytes, Path target) throws IOException {
        int frameSize = SPEECH_PCM.getFrameSize();
        long frameLength = frameSize > 0 ? totalBytes / frameSize : 0;
        try (var in = new BufferedInputStream(Files.newInputStream(rawPcmFile));
             var ais = new AudioInputStream(in, SPEECH_PCM, frameLength)) {
            AudioSystem.write(ais, AudioFileFormat.Type.WAVE, target.toFile());
        }
        return target;
    }

    /** Starts 16 kHz 16-bit mono PCM WAV capture on a daemon thread. */
    void startRecording(
        Object fieldKey,
        Consumer<Duration> onTick,
        Consumer<Path> onCompleted,
        Consumer<String> onError,
        Runnable onReset
    ) {
        cancelRecording();
        RecordingSession session = createSession(fieldKey, onReset);
        activeSession = session;

        Thread thread = new Thread(() -> {
            TargetDataLine line = null;
            Path rawPcm = null;
            long totalBytes = 0;
            boolean writePhase = false;
            try {
                if (!isSessionValid(session)) {
                    return;
                }
                line = AudioSystem.getTargetDataLine(SPEECH_PCM);
                session.line = line;
                if (!isSessionValid(session)) {
                    return;
                }
                line.open(SPEECH_PCM);
                line.start();

                rawPcm = trackForShutdown(Files.createTempFile("escoria-recording-", ".pcm"));
                byte[] buffer = new byte[4096];
                int frameSize = SPEECH_PCM.getFrameSize();
                long startNanos = System.nanoTime();
                long lastTickNanos = startNanos;

                try (var out = new BufferedOutputStream(Files.newOutputStream(rawPcm))) {
                    while (session.recording.get() && isSessionValid(session) && !Thread.currentThread().isInterrupted()) {
                        int avail = line.available();
                        int toRead = Math.min(avail, buffer.length);
                        if (frameSize > 0) {
                            toRead -= toRead % frameSize;
                        }
                        if (toRead > 0) {
                            int read = line.read(buffer, 0, toRead);
                            if (read > 0) {
                                out.write(buffer, 0, read);
                                totalBytes += read;
                            }
                        } else {
                            Thread.sleep(15);
                        }
                        long now = System.nanoTime();
                        if (onTick != null && now - lastTickNanos >= 150_000_000L) {
                            lastTickNanos = now;
                            Duration elapsed = Duration.ofNanos(now - startNanos);
                            runOnFx(() -> {
                                if (isSessionValid(session)) {
                                    onTick.accept(elapsed);
                                }
                            });
                        }
                    }
                }
                writePhase = true;
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                writePhase = true;
            } catch (LineUnavailableException | IllegalArgumentException unavailable) {
                finishRecordingFailure(session, rawPcm, onError, "No compatible microphone input is available.");
                return;
            } catch (IOException | RuntimeException failure) {
                String msg = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
                finishRecordingFailure(session, rawPcm, onError, "Audio recording failed: " + msg);
                return;
            } finally {
                session.line = null;
                if (line != null) {
                    try {
                        if (line.isOpen()) {
                            line.stop();
                            line.close();
                        }
                    } catch (RuntimeException ignored) {
                        // Ignore mixer close quirks during teardown.
                    }
                }
                if (!writePhase || !isSessionValid(session)) {
                    deleteQuietly(rawPcm);
                }
            }

            try {
                if (!isSessionValid(session) || rawPcm == null) {
                    return;
                }
                int frameSize = SPEECH_PCM.getFrameSize();
                long totalFrames = frameSize > 0 ? totalBytes / frameSize : 0;
                if (totalFrames <= 0) {
                    if (onError != null) {
                        runOnFx(() -> {
                            if (isSessionValid(session)) {
                                onError.accept("No audio captured.");
                            }
                        });
                    }
                    return;
                }
                Path wav = Files.createTempFile("escoria-speech-", ".wav");
                writePcmFileToWav(rawPcm, totalBytes, wav);
                queueCompletedRecording(session, wav, onCompleted);
            } catch (IOException failure) {
                if (isSessionValid(session) && onError != null) {
                    runOnFx(() -> {
                        if (isSessionValid(session)) {
                            onError.accept("Could not save WAV recording: " + failure.getMessage());
                        }
                    });
                }
            } finally {
                deleteQuietly(rawPcm);
                session.recording.set(false);
                if (activeSession == session) {
                    activeSession = null;
                }
                if (isSessionValid(session) && session.onReset != null) {
                    runOnFx(() -> {
                        if (isSessionValid(session)) {
                            session.onReset.run();
                        }
                    });
                }
            }
        }, "escoria-audio-record");
        session.thread = thread;
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * Registers a completed WAV file and queues {@code onCompleted} onto the FX thread only while
     * {@code session} remains valid across {@link #invalidationEpoch}.
     */
    void queueCompletedRecording(RecordingSession session, Path wav, Consumer<Path> onCompleted) {
        if (session == null || wav == null) {
            return;
        }
        Path registered;
        synchronized (tempFileLock) {
            if (!isSessionValid(session)) {
                deleteQuietly(wav);
                return;
            }
            registered = registerTempFile(session.fieldKey, wav);
        }
        Platform.runLater(() -> {
            if (!isSessionValid(session)) {
                synchronized (tempFileLock) {
                    unsubmittedTempFiles.remove(registered);
                }
                deleteQuietly(registered);
                return;
            }
            if (onCompleted != null) {
                onCompleted.accept(registered);
            }
        });
    }

    private boolean isSessionValid(RecordingSession session) {
        return session != null
            && !session.cancelled.get()
            && invalidationEpoch.get() == session.epoch;
    }

    private void finishRecordingFailure(
        RecordingSession session,
        Path rawPcm,
        Consumer<String> onError,
        String message
    ) {
        deleteQuietly(rawPcm);
        session.recording.set(false);
        if (activeSession == session) {
            activeSession = null;
        }
        if (isSessionValid(session) && onError != null) {
            runOnFx(() -> {
                if (isSessionValid(session)) {
                    onError.accept(message);
                }
            });
        }
        if (isSessionValid(session) && session.onReset != null) {
            runOnFx(() -> {
                if (isSessionValid(session)) {
                    session.onReset.run();
                }
            });
        }
    }

    /** Stops an active recording normally so captured audio is written to a WAV file. */
    void stopRecording() {
        RecordingSession session = activeSession;
        if (session != null) {
            session.recording.set(false);
        }
    }

    /** Aborts any active recording immediately without emitting a completed WAV file. */
    void cancelRecording() {
        invalidationEpoch.incrementAndGet();
        RecordingSession session = activeSession;
        activeSession = null;
        if (session == null) {
            return;
        }
        session.cancelled.set(true);
        session.recording.set(false);
        TargetDataLine line = session.line;
        session.line = null;
        if (line != null) {
            try {
                if (line.isOpen()) {
                    line.stop();
                    line.close();
                }
            } catch (RuntimeException ignored) {
                // Ignore mixer close quirks during cancellation.
            }
        }
        Thread thread = session.thread;
        if (thread != null) {
            thread.interrupt();
        }
        if (session.onReset != null) {
            runOnFx(session.onReset);
        }
    }

    private static void runOnFx(Runnable action) {
        if (Platform.isFxApplicationThread()) {
            action.run();
        } else {
            Platform.runLater(action);
        }
    }

    private static void deleteQuietly(Path path) {
        if (path != null) {
            Path normalized = path.toAbsolutePath().normalize();
            try {
                Files.deleteIfExists(normalized);
                SHUTDOWN_TEMP_FILES.remove(normalized);
            } catch (IOException ignored) {
                // Keep tracked in SHUTDOWN_TEMP_FILES for JVM exit cleanup.
            }
        }
    }
}
