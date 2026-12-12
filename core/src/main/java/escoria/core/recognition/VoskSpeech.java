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

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;
import java.io.BufferedInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashMap;

public final class VoskSpeech extends Operation<TranscribeInput, Transcript> implements TranscribeSpeech {
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final int PCM_FRAME_BYTES = 2;
    private static final int LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR = 0x100;
    private static final int LOAD_LIBRARY_SEARCH_SYSTEM32 = 0x800;
    // Vosk reports word boundaries on its decoder's time grid.
    private static final double DECODER_ROUNDING_SECONDS = 0.1;
    private final Settings settings;

    public VoskSpeech(RuntimeBindings bindings, Settings settings) {
        super(bindings);
        this.settings = settings;
    }

    public String unavailableReason() {
        var configuration = settings.effective(RecognitionSettings.VOSK);
        return configuration.has("nativeLibrary") && !configuration.path("languages").isEmpty() ? null
                : "Configure the Vosk library and at least one installed speech model";
    }

    @Override
    protected Transcript execute(TranscribeInput input) throws IOException {
        if (input == null || !input.recording().isAbsolute()
                || input.recording().getFileSystem() != FileSystems.getDefault()) {
            throw new IllegalArgumentException("Expected an absolute local recording path");
        }
        var recording = input.recording();
        if (!Files.readAttributes(recording, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).isRegularFile()) {
            throw new IOException("Expected a regular recording file: " + recording);
        }
        String tag = RecognitionSettings.languageTag(input.languageTag());
        var configuration = settings.effective(RecognitionSettings.VOSK);
        var language = configuration.path("languages").path(tag);
        if (!language.isObject()) throw new IllegalArgumentException("No installed Vosk model configured for " + tag);
        var library = configuration.path("nativeLibrary");
        if (!library.isTextual()) throw new IOException("The configured Vosk library is unavailable");
        var model = Path.of(language.path("modelDirectory").textValue());
        int rate = language.path("sampleRate").intValue();
        var target = new AudioFormat(rate, 16, 1, true, false);

        try {
            long declaredFrames;
            AudioFormat declaredFormat;
            try (var stream = openRecording(recording)) {
                var file = AudioSystem.getAudioFileFormat(stream);
                declaredFrames = file.getFrameLength();
                declaredFormat = file.getFormat();
            }
            try (var stream = openRecording(recording); var source = AudioSystem.getAudioInputStream(stream)) {
                AudioFormat format = source.getFormat();
                if (!format.matches(declaredFormat) || !declaredFormat.matches(format)
                        || format.getFrameSize() <= 0 || !Float.isFinite(format.getFrameRate())
                        || format.getFrameRate() <= 0) {
                    throw new IOException("Recording has inconsistent or unspecified source frame metadata: " + format);
                }
                long sourceFrames = source.getFrameLength();
                if (declaredFrames >= 0 && sourceFrames >= 0 && declaredFrames != sourceFrames) {
                    throw new IOException("Recording has inconsistent source frame counts");
                }
                var count = new CountingAudio(source);
                var counted = new AudioInputStream(count, format, sourceFrames);
                try (var pcm = convert(target, counted)) {
                    var api = load(library.textValue());
                    var handle = api.vosk_model_new(model.toString());
                    if (handle == null) throw new IOException("Cannot initialize the Vosk model: " + model);
                    try {
                        var recognizer = api.vosk_recognizer_new(handle, pcm.getFormat().getSampleRate());
                        if (recognizer == null) throw new IOException("Cannot initialize Vosk at " + rate + " Hz");
                        try {
                            var transcript = decode(api, recognizer, pcm);
                            checkDuration(source, count, sourceFrames >= 0 ? sourceFrames : declaredFrames,
                                    transcript.frames(), pcm.getFormat().getSampleRate());
                            return transcript.finish(pcm.getFormat().getSampleRate());
                        } finally {
                            api.vosk_recognizer_free(recognizer);
                        }
                    } finally {
                        api.vosk_model_free(handle);
                    }
                }
            }
        } catch (UnsupportedAudioFileException failure) {
            throw new IOException("Unsupported or damaged recording: " + recording, failure);
        } catch (LinkageError failure) {
            throw new IOException("Cannot load or invoke the Vosk native library: " + library.textValue(), failure);
        }
    }

    private static BufferedInputStream openRecording(Path recording) throws IOException {
        return new BufferedInputStream(Files.newInputStream(recording, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS));
    }

    private static AudioInputStream convert(AudioFormat target, AudioInputStream source) throws IOException {
        if (target.matches(source.getFormat())) return source;
        if (!AudioSystem.isConversionSupported(target, source.getFormat())) {
            throw new IOException("Cannot convert " + source.getFormat() + " to " + target);
        }
        var pcm = AudioSystem.getAudioInputStream(target, source);
        if (!target.matches(pcm.getFormat())) {
            pcm.close();
            throw new IOException("The Java Sound converter did not provide the requested PCM format");
        }
        return pcm;
    }

    private static void checkDuration(AudioInputStream source, CountingAudio count, long declaredFrames,
                                      long decodedFrames, float decodedRate) throws IOException {
        int frameSize = source.getFormat().getFrameSize();
        if (count.bytes % frameSize != 0) throw new IOException("Recording ended inside a source frame");
        long sourceFrames = count.bytes / frameSize;
        if (declaredFrames >= 0 && sourceFrames != declaredFrames) {
            throw new IOException("Read " + sourceFrames + " source frames, expected " + declaredFrames);
        }
        if (declaredFrames < 0 && source.read(new byte[frameSize]) >= 0) {
            throw new IOException("Audio converter ended before consuming the recording");
        }
        double expected = sourceFrames * ((double) decodedRate / source.getFormat().getFrameRate());
        // Converters can round at the source and converted frame boundaries.
        double rounding = Math.max(1, (double) decodedRate / source.getFormat().getFrameRate());
        if (Math.abs(decodedFrames - expected) > rounding + 1e-6) {
            throw new IOException("Decoded " + decodedFrames + " PCM frames, expected approximately " + expected);
        }
    }

    private static DecodedSpeech decode(VoskNative api, Pointer recognizer, AudioInputStream pcm) throws IOException {
        api.vosk_recognizer_set_words(recognizer, 1);
        byte[] chunk = new byte[8_000];
        var speech = new DecodedSpeech();
        int read;
        while ((read = pcm.read(chunk)) != -1) {
            if (read == 0 || read % PCM_FRAME_BYTES != 0) throw new IOException("Invalid decoded PCM chunk");
            speech.frames += read / PCM_FRAME_BYTES;
            int status = api.vosk_recognizer_accept_waveform(recognizer, chunk, read);
            switch (status) {
                case 0 -> { }
                case 1 -> speech.add(api.vosk_recognizer_result(recognizer));
                default -> throw new IOException("Vosk failed to decode PCM (status " + status + ")");
            }
        }
        speech.add(api.vosk_recognizer_final_result(recognizer));
        return speech;
    }

    private static VoskNative load(String library) {
        var options = new HashMap<String, Object>();
        options.put(Library.OPTION_STRING_ENCODING, "UTF-8");
        if (Platform.isWindows()) {
            options.put(Library.OPTION_OPEN_FLAGS, LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR | LOAD_LIBRARY_SEARCH_SYSTEM32);
        }
        return Native.load(library, VoskNative.class, options);
    }

    private interface VoskNative extends Library {
        Pointer vosk_model_new(String modelPath);
        void vosk_model_free(Pointer model);
        Pointer vosk_recognizer_new(Pointer model, float sampleRate);
        void vosk_recognizer_free(Pointer recognizer);
        void vosk_recognizer_set_words(Pointer recognizer, int enabled);
        int vosk_recognizer_accept_waveform(Pointer recognizer, byte[] bytes, int length);
        Pointer vosk_recognizer_result(Pointer recognizer);
        Pointer vosk_recognizer_final_result(Pointer recognizer);
    }

    private static final class DecodedSpeech {
        private final StringBuilder text = new StringBuilder();
        private final ArrayList<SpeechWord> words = new ArrayList<>();
        private long frames;

        long frames() {
            return frames;
        }

        void add(Pointer utf8) throws IOException {
            if (utf8 == null) throw new IOException("Vosk did not return finalized speech");
            JsonNode result = JSON.readTree(utf8.getString(0, "UTF-8"));
            if (result == null || !result.path("text").isTextual()) {
                throw new IOException("Vosk returned speech without a text field");
            }
            String part = result.path("text").textValue();
            if (!part.isEmpty()) {
                if (!text.isEmpty()) text.append(' ');
                text.append(part);
            }
            var tokens = result.path("result");
            if (tokens.isMissingNode()) return;
            if (!tokens.isArray()) throw new IOException("Vosk returned an invalid word list");
            for (var token : tokens) {
                var word = token.path("word");
                if (!word.isTextual() || word.textValue().isBlank()) {
                    throw new IOException("Vosk returned a word without a token");
                }
                var start = number(token, "start");
                var end = number(token, "end");
                var confidence = number(token, "conf");
                if (confidence != null && (confidence < 0 || confidence > 1)) {
                    throw new IOException("Vosk returned out-of-range word confidence");
                }
                if (start == null && end == null) continue;
                if (start == null || end == null || start < 0 || end < start
                        || !words.isEmpty() && start < words.getLast().startSeconds()) {
                    throw new IOException("Vosk returned invalid/out-of-order times for " + word.textValue());
                }
                words.add(new SpeechWord(word.textValue(), start, end, confidence));
            }
        }

        Transcript finish(float rate) throws IOException {
            double limit = frames / (double) rate + DECODER_ROUNDING_SECONDS;
            for (var word : words) {
                if (word.endSeconds() > limit) {
                    throw new IOException("Vosk returned a word beyond the recording duration: " + word.text());
                }
            }
            return new Transcript(text.toString(), words);
        }

        private static Double number(JsonNode node, String field) throws IOException {
            var value = node.path(field);
            if (value.isMissingNode() || value.isNull()) return null;
            if (!value.isNumber() || !Double.isFinite(value.doubleValue())) {
                throw new IOException("Vosk returned an invalid " + field + " for a word");
            }
            return value.doubleValue();
        }
    }

    /** Count frames actually delivered by the source, independently of converter output. */
    private static final class CountingAudio extends FilterInputStream {
        private long bytes;
        private long mark;

        CountingAudio(AudioInputStream source) {
            super(source);
        }

        @Override
        public int read(byte[] destination, int offset, int length) throws IOException {
            int read = super.read(destination, offset, length);
            if (read > 0) bytes += read;
            return read;
        }

        @Override
        public long skip(long length) throws IOException {
            long skipped = super.skip(length);
            bytes += skipped;
            return skipped;
        }

        @Override
        public int read() throws IOException {
            int read = super.read();
            if (read != -1) bytes++;
            return read;
        }

        @Override
        public synchronized void mark(int limit) {
            super.mark(limit);
            mark = bytes;
        }

        @Override
        public synchronized void reset() throws IOException {
            super.reset();
            bytes = mark;
        }
    }
}
