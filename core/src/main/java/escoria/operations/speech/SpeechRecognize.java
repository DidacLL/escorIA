package escoria.operations.speech;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.protocol.InputHint;
import escoria.core.Operation;
import escoria.operations.support.ModelConfig;
import escoria.toolkit.AudioCapture;
import org.vosk.Model;
import org.vosk.Recognizer;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Consumer;

/**
 * Offline speech recognition over a local audio file using Vosk.
 * Audio must be readable and convertible to mono 16 kHz PCM by Java Sound.
 * Reads {@code vosk.model} from {@code escoria.properties} when not supplied directly.
 * The loaded acoustic model is owned by this instance and released by {@link #close()}.
 */
@Describe(title = "Speech Recognize", category = "Documents & Media", value = "Converts spoken audio (WAV) into written text with timestamps for each word.")
public class SpeechRecognize extends Operation<SpeechRecognize.Input, SpeechRecognize.Result>
    implements AutoCloseable {

    private static final float SAMPLE_RATE = AudioCapture.SPEECH_PCM.getSampleRate();
    private static final ObjectMapper JSON = JsonMapper.builder().build();

    private final ReentrantReadWriteLock lifecycleLock = new ReentrantReadWriteLock();
    private Path loadedModelDir;
    private Model loadedModel;
    private boolean closed;

    @Describe("Audio file path and optional Vosk model directory override.")
    public record Input(
        @Describe(value = "Path to the spoken audio file (WAV/PCM).", inputHint = InputHint.FILE) String filePath,
        @Describe(value = "Optional path to a Vosk model directory; uses configured default when blank.", inputHint = InputHint.DIRECTORY) String modelPath
    ) {}

    /** Times are seconds from the beginning of the audio; confidence is native Vosk output. */
    public record Word(String word, double startSeconds, double endSeconds, double confidence) {}

    public record Result(String transcript, List<Word> words) {}

    public SpeechRecognize(Core core) {
        super(core);
    }

    @Override
    protected Result execute(Input input, Consumer<Result> output) {
        if (input == null || input.filePath() == null || input.filePath().isBlank()) {
            throw new IllegalArgumentException("filePath is required.");
        }
        Path audioFile = Path.of(input.filePath());
        if (!Files.isRegularFile(audioFile)) {
            throw new IllegalArgumentException("Audio file not found: " + audioFile);
        }
        Path modelDir = (input.modelPath() != null && !input.modelPath().isBlank())
            ? Path.of(input.modelPath())
            : ModelConfig.loadFromRoot(core.getRoot()).requirePath("vosk.model");

        Model model = acquireModel(modelDir.toAbsolutePath().normalize());
        try {
            return transcribe(audioFile, model);
        } finally {
            lifecycleLock.readLock().unlock();
        }
    }

    /** Transcribes a file using an already opened Vosk model. The caller owns the model. */
    public static Result transcribe(Path audioFile, Model model) {
        try (AudioInputStream source = AudioSystem.getAudioInputStream(audioFile.toFile())) {
            var transcript = new StringBuilder();
            var words = new ArrayList<Word>();
            listen(source, model, segment -> {
                if (!segment.transcript().isEmpty()) {
                    if (!transcript.isEmpty()) transcript.append(' ');
                    transcript.append(segment.transcript());
                }
                words.addAll(segment.words());
            });
            return new Result(transcript.toString(), List.copyOf(words));
        } catch (UnsupportedAudioFileException failure) {
            throw new IllegalArgumentException("Unsupported audio format: " + failure.getMessage(), failure);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    /**
     * Recognizes completed speech segments from a file or live capture until the stream ends or the
     * calling thread is interrupted. The stream is closed on return. The caller owns the model.
     */
    public static void listen(AudioInputStream source, Model model, Consumer<Result> onSegment) throws IOException {
        try (AudioInputStream input = source;
             var pcm = AudioSystem.getAudioInputStream(AudioCapture.SPEECH_PCM, input);
             var recognizer = new Recognizer(model, SAMPLE_RATE)) {
            recognizer.setWords(true);
            byte[] buffer = new byte[4096];
            int read;
            while (!Thread.currentThread().isInterrupted() && (read = pcm.read(buffer)) >= 0) {
                if (read > 0 && recognizer.acceptWaveForm(buffer, read)) {
                    emitSegment(onSegment, recognizer.getResult());
                }
            }
            emitSegment(onSegment, recognizer.getFinalResult());
        }
    }

    /** Returns the requested model with the lifecycle read lock held. */
    private Model acquireModel(Path modelDir) {
        var readLock = lifecycleLock.readLock();
        readLock.lock();
        if (closed) {
            readLock.unlock();
            throw new IllegalStateException("SpeechRecognize has already been closed.");
        }
        if (loadedModel != null && modelDir.equals(loadedModelDir)) {
            return loadedModel;
        }
        readLock.unlock();

        var writeLock = lifecycleLock.writeLock();
        writeLock.lock();
        try {
            if (closed) {
                throw new IllegalStateException("SpeechRecognize has already been closed.");
            }
            Model active = ensureModel(modelDir);
            readLock.lock();
            return active;
        } finally {
            writeLock.unlock();
        }
    }

    private Model ensureModel(Path modelDir) {
        if (loadedModel != null && modelDir.equals(loadedModelDir)) {
            return loadedModel;
        }
        releaseModel();
        try {
            loadedModel = new Model(modelDir.toString());
            loadedModelDir = modelDir;
            return loadedModel;
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private void releaseModel() {
        if (loadedModel != null) {
            loadedModel.close();
            loadedModel = null;
            loadedModelDir = null;
        }
    }

    @Override
    public void close() {
        var writeLock = lifecycleLock.writeLock();
        writeLock.lock();
        try {
            closed = true;
            releaseModel();
        } finally {
            writeLock.unlock();
        }
    }



    private static void emitSegment(Consumer<Result> output, String nativeResult) {
        var segment = JSON.readTree(nativeResult);
        String text = segment.path("text").asString("").strip();
        var words = new ArrayList<Word>();
        for (var entry : segment.path("result")) {
            words.add(new Word(
                entry.path("word").asString(),
                entry.path("start").asDouble(),
                entry.path("end").asDouble(),
                entry.path("conf").asDouble()
            ));
        }
        if (!text.isEmpty() || !words.isEmpty()) {
            output.accept(new Result(text, List.copyOf(words)));
        }
    }
}
