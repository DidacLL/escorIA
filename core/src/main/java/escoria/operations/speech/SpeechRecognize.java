package escoria.operations.speech;

import escoria.core.Core;
import escoria.core.Describe;
import escoria.core.Operation;
import escoria.operations.support.ModelConfig;
import org.vosk.Model;
import org.vosk.Recognizer;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Offline speech recognition over a local audio file using Vosk.
 * Audio must be readable and convertible to mono 16 kHz PCM by Java Sound.
 * Reads {@code vosk.model} from {@code models.properties} when not supplied directly.
 * The loaded acoustic model is owned by this instance and released by {@link #close()}.
 */
@Describe(title = "Speech Recognize (ASR)", value = "Transcribes spoken audio files into text and timed words using a local Vosk model.")
public class SpeechRecognize extends Operation<SpeechRecognize.Input, SpeechRecognize.Result>
    implements AutoCloseable {

    private static final float SAMPLE_RATE = 16000f;
    private static final ObjectMapper JSON = JsonMapper.builder().build();

    private Path loadedModelDir;
    private Model loadedModel;
    private boolean closed;

    @Describe("Audio file path and optional Vosk model directory override.")
    public record Input(
        @Describe("Path to the spoken audio file (WAV/PCM).") String filePath,
        @Describe("Optional path to a Vosk model directory; uses configured default when blank.") String modelPath
    ) {}

    /** Times are seconds from the beginning of the audio; confidence is native Vosk output. */
    public record Word(String word, double startSeconds, double endSeconds, double confidence) {}

    public record Result(String transcript, List<Word> words) {}

    public SpeechRecognize(Core core) {
        super(core);
    }

    @Override
    protected synchronized Result execute(Input input, Consumer<Result> output) {
        if (closed) {
            throw new IllegalStateException("SpeechRecognize has already been closed.");
        }
        if (input == null || input.filePath() == null || input.filePath().isBlank()) {
            throw new IllegalArgumentException("filePath is required.");
        }
        Path audioFile = Path.of(input.filePath());
        if (!Files.isRegularFile(audioFile)) {
            throw new IllegalArgumentException("Audio file not found: " + audioFile);
        }
        Path modelDir = (input.modelPath() != null && !input.modelPath().isBlank())
            ? Path.of(input.modelPath())
            : ModelConfig.load().requirePath("vosk.model");

        Model model = ensureModel(modelDir.toAbsolutePath().normalize());
        return transcribe(audioFile, model);
    }

    /** Transcribes a file using an already opened Vosk model. The caller owns the model. */
    public static Result transcribe(Path audioFile, Model model) {
        // Convert to the mono 16-bit PCM format used by the recognizer before feeding audio.
        var pcmFormat = new AudioFormat(SAMPLE_RATE, 16, 1, true, false);
        try (AudioInputStream source = AudioSystem.getAudioInputStream(audioFile.toFile());
             AudioInputStream pcm = AudioSystem.getAudioInputStream(pcmFormat, source);
             var recognizer = new Recognizer(model, SAMPLE_RATE)) {

            recognizer.setWords(true);
            byte[] buffer = new byte[4096];
            int read;
            var transcript = new StringBuilder();
            var words = new ArrayList<Word>();
            while ((read = pcm.read(buffer)) >= 0) {
                if (read > 0 && recognizer.acceptWaveForm(buffer, read)) {
                    appendSegment(transcript, words, recognizer.getResult());
                }
            }
            // Flush the final segment even if no pause ended it before the end of the file.
            appendSegment(transcript, words, recognizer.getFinalResult());
            return new Result(transcript.toString(), List.copyOf(words));
        } catch (UnsupportedAudioFileException failure) {
            throw new IllegalArgumentException("Unsupported audio format: " + failure.getMessage(), failure);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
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
    public synchronized void close() {
        closed = true;
        releaseModel();
    }



    private static void appendSegment(StringBuilder transcript, List<Word> words, String nativeResult) {
        var segment = JSON.readTree(nativeResult);
        String text = segment.path("text").asString("").strip();
        if (!text.isEmpty()) {
            if (!transcript.isEmpty()) {
                transcript.append(' ');
            }
            transcript.append(text);
        }
        for (var entry : segment.path("result")) {
            words.add(new Word(
                entry.path("word").asString(),
                entry.path("start").asDouble(),
                entry.path("end").asDouble(),
                entry.path("conf").asDouble()
            ));
        }
    }
}
