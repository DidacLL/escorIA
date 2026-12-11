package escoria.core.recognition;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Platform;
import com.sun.jna.Pointer;
import escoria.callable.Operation;
import escoria.callable.RuntimeBindings;
import escoria.callable.recognition.SpeechWord;
import escoria.callable.recognition.TranscribeInput;
import escoria.callable.recognition.TranscribeSpeech;
import escoria.callable.recognition.Transcript;
import escoria.core.Settings;

import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Map;
import java.util.StringJoiner;

import static escoria.core.files.LocalFiles.requireRegularFile;
import static java.nio.charset.StandardCharsets.UTF_8;

public final class VoskSpeech extends Operation<TranscribeInput, Transcript> implements TranscribeSpeech {
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY, DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final int LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR = 0x100;
    private static final int LOAD_LIBRARY_SEARCH_SYSTEM32 = 0x800;
    private static final double TIMESTAMP_ROUNDING_SECONDS = 0.1;

    private final JsonNode settings;

    public VoskSpeech(RuntimeBindings bindings, Settings settings) {
        super(bindings);
        this.settings = RecognitionSettings.vosk(settings);
    }

    public String unavailableReason() {
        if (!settings.hasNonNull("nativeLibrary")) {
            return "Set the installed Vosk library or configure nativeLibrary in vosk.json.";
        }
        return settings.path("models").isEmpty()
                ? "Configure at least one Vosk model directory in vosk.json." : null;
    }

    @Override
    protected Transcript execute(TranscribeInput input) throws IOException {
        if (input == null) throw new IllegalArgumentException("Expected a recording and language tag");
        String tag = RecognitionSettings.languageTag(input.languageTag());
        Path model = Path.of(RecognitionSettings.model(settings.path("models"), tag, "Vosk"));
        if (!RecognitionSettings.voskModelExists(model)) {
            throw new IOException("Vosk model directory is unavailable for " + tag + ": " + model);
        }
        if (!settings.hasNonNull("nativeLibrary")) throw new IOException("Vosk native library is unavailable");
        Path library = Path.of(settings.get("nativeLibrary").textValue());
        String nativeProblem = RecognitionSettings.nativeLibraryProblem(library);
        if (nativeProblem != null) throw new IOException(nativeProblem);
        Path recording = requireRegularFile(input.recording());
        try (var source = AudioSystem.getAudioInputStream(recording.toFile())) {
            var wave = new WaveRecording(recording, source);
            try (var pcm = wave.pcm()) {
                return recognize(library, model, wave, pcm, recording);
            }
        } catch (UnsupportedAudioFileException invalid) {
            throw new IOException("Unsupported or malformed WAVE recording: " + recording, invalid);
        } catch (LinkageError failure) {
            throw new IOException("Unable to load or call the Vosk native library: " + library, failure);
        }
    }

    private static Transcript recognize(Path library, Path modelPath, WaveRecording wave,
                                        AudioInputStream pcm, Path recording) throws IOException {
        var options = Platform.isWindows()
                ? Map.of(Library.OPTION_STRING_ENCODING, UTF_8.name(), Library.OPTION_OPEN_FLAGS,
                        LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR | LOAD_LIBRARY_SEARCH_SYSTEM32)
                : Map.of(Library.OPTION_STRING_ENCODING, UTF_8.name());
        var api = Native.load(library.toString(), VoskApi.class, options);
        var model = api.vosk_model_new(modelPath.toString());
        if (model == null) throw new IOException("Vosk could not load model: " + modelPath);
        try {
            var recognizer = api.vosk_recognizer_new(model, WaveRecording.RATE);
            if (recognizer == null) throw new IOException("Vosk could not create a recognizer for " + modelPath);
            try {
                api.vosk_recognizer_set_words(recognizer, 1);
                return decode(api, recognizer, wave, pcm, recording);
            } finally {
                api.vosk_recognizer_free(recognizer);
            }
        } finally {
            api.vosk_model_free(model);
        }
    }

    private static Transcript decode(VoskApi api, Pointer recognizer, WaveRecording wave,
                                     AudioInputStream pcm, Path recording) throws IOException {
        double durationSeconds = wave.frames / (double) wave.sourceRate;
        long frames = wave.expectedDecodedFrames();
        long maximumFrames = wave.sourceRate == WaveRecording.RATE ? frames : frames + 1;
        var transcript = new Utterances();
        byte[] buffer = new byte[8_000];
        long received = 0;
        int length;
        while ((length = pcm.read(buffer)) != -1) {
            if (length % WaveRecording.FRAME_BYTES != 0) throw new IOException("Incomplete Vosk PCM frame");
            long chunkFrames = length / WaveRecording.FRAME_BYTES;
            int usable = (int) Math.min(chunkFrames, Math.max(0, frames - received)) * WaveRecording.FRAME_BYTES;
            received += chunkFrames;
            if (received > maximumFrames) throw new IOException("WAVE conversion exceeded the recording duration");
            if (usable == 0) continue;
            int status = api.vosk_recognizer_accept_waveform(recognizer, buffer, usable);
            if (status == 1) {
                transcript.append(api.vosk_recognizer_result(recognizer),
                        Math.min(received / (double) WaveRecording.RATE, durationSeconds));
            } else if (status != 0) {
                throw new IOException("Vosk waveform decoding failed with status " + status);
            }
        }
        wave.checkConsumed(recording);
        if (received < frames) throw new IOException("WAVE conversion ended before the recording duration");
        transcript.append(api.vosk_recognizer_final_result(recognizer), durationSeconds);
        return new Transcript(transcript.text.toString(), transcript.words);
    }

    private static final class Utterances {
        private final StringJoiner text = new StringJoiner(" ");
        private final ArrayList<SpeechWord> words = new ArrayList<>();

        void append(Pointer nativeResult, double decodedSeconds) throws IOException {
            if (nativeResult == null) throw new IOException("Vosk returned no result");
            JsonNode result = JSON.readTree(nativeResult.getString(0, UTF_8.name()));
            if (result == null || !result.isObject() || !result.path("text").isTextual()) {
                throw new IOException("Invalid Vosk result: expected a text field");
            }
            String utterance = result.get("text").textValue().strip();
            var positions = result.path("result");
            if (!positions.isMissingNode() && !positions.isNull()) {
                if (!positions.isArray() || (utterance.isEmpty() && !positions.isEmpty())) {
                    throw new IOException("Invalid Vosk result: unexpected word positions");
                }
                for (JsonNode word : positions) appendWord(word, decodedSeconds);
            }
            if (!utterance.isEmpty()) text.add(utterance);
        }

        private void appendWord(JsonNode word, double decodedSeconds) throws IOException {
            if (!word.path("word").isTextual() || word.path("word").textValue().isBlank()) {
                throw new IOException("Invalid Vosk result: missing word");
            }
            var startField = word.path("start");
            var endField = word.path("end");
            var score = word.path("conf");
            Double confidence = score.isMissingNode() || score.isNull() ? null : number(score);
            if (confidence != null && (confidence < 0 || confidence > 1)) {
                throw new IOException("Invalid Vosk word confidence");
            }
            if ((startField.isMissingNode() || startField.isNull())
                    && (endField.isMissingNode() || endField.isNull())) return;
            double start = number(startField);
            double end = number(endField);
            var previous = words.isEmpty() ? null : words.getLast();
            if (start < 0 || end < start || end > decodedSeconds + TIMESTAMP_ROUNDING_SECONDS
                    || (previous != null && (start < previous.startSeconds() || end < previous.endSeconds()))) {
                throw new IOException("Invalid Vosk word timestamps: " + start + ".." + end);
            }
            words.add(new SpeechWord(word.get("word").textValue(), start, end, confidence));
        }

        private static double number(JsonNode node) throws IOException {
            if (!node.isNumber() || !Double.isFinite(node.doubleValue())) {
                throw new IOException("Invalid Vosk word location or confidence");
            }
            return node.doubleValue();
        }
    }

    // The pinned Java wrapper returns boolean for acceptWaveForm, losing the native -1 status.
    private interface VoskApi extends Library {
        Pointer vosk_model_new(String modelPath);
        void vosk_model_free(Pointer model);
        Pointer vosk_recognizer_new(Pointer model, float sampleRate);
        void vosk_recognizer_free(Pointer recognizer);
        void vosk_recognizer_set_words(Pointer recognizer, int enabled);
        int vosk_recognizer_accept_waveform(Pointer recognizer, byte[] pcm, int length);
        Pointer vosk_recognizer_result(Pointer recognizer);
        Pointer vosk_recognizer_final_result(Pointer recognizer);
    }
}
