package escoria.operations;

import escoria.core.Core;
import escoria.core.Operation;
import escoria.toolkit.ModelConfig;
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
 * Offline speech recognition over a local WAV audio file using Vosk.
 * Reads {@code vosk.model} from {@link ModelConfig} when not supplied directly.
 * The loaded acoustic model is owned by this instance and released by {@link #close()}.
 */
public class SpeechRecognize extends Operation<SpeechRecognize.Input, SpeechRecognize.Result>
    implements AutoCloseable {

    private static final ObjectMapper JSON = JsonMapper.builder().build();

    private Path loadedModelDir;
    private Model loadedModel;

    public record Input(String audioPath, String modelPath) {}

    public record Word(String text, double startSeconds, double endSeconds, double confidence) {}

    public record Result(String text, List<Word> words) {}

    public SpeechRecognize(Core core) {
        super(core);
    }

    @Override
    public synchronized Result execute(Input input, Consumer<Result> output) {
        if (input == null || input.audioPath() == null || input.audioPath().isBlank()) {
            throw new IllegalArgumentException("audioPath is required.");
        }
        Path audioFile = Path.of(input.audioPath());
        if (!Files.isRegularFile(audioFile)) {
            throw new IllegalArgumentException("Audio file not found: " + audioFile);
        }
        Path modelDir = (input.modelPath() != null && !input.modelPath().isBlank())
            ? Path.of(input.modelPath())
            : ModelConfig.getPath("vosk.model").orElseThrow(() ->
                new IllegalStateException("Configure vosk.model in " + ModelConfig.FILE));

        Path normalizedModel = modelDir.toAbsolutePath().normalize();
        Model model = ensureModel(normalizedModel);

        var pcm16k = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, 16000f, 16, 1, 2, 16000f, false);
        try (AudioInputStream source = AudioSystem.getAudioInputStream(audioFile.toFile());
             AudioInputStream pcm = AudioSystem.getAudioInputStream(pcm16k, source);
             var recognizer = new Recognizer(model, 16000f)) {

            recognizer.setWords(true);
            byte[] buffer = new byte[4096];
            int read;
            var transcript = new StringBuilder();
            var words = new ArrayList<Word>();
            while ((read = pcm.read(buffer)) >= 0) {
                if (recognizer.acceptWaveForm(buffer, read)) {
                    appendSegment(transcript, words, recognizer.getResult());
                }
            }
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
        close();
        try {
            loadedModel = new Model(modelDir.toString());
            loadedModelDir = modelDir;
            return loadedModel;
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    @Override
    public synchronized void close() {
        if (loadedModel != null) {
            loadedModel.close();
            loadedModel = null;
            loadedModelDir = null;
        }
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
