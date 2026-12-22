package escoria.toolkit;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.TargetDataLine;

/** Java Sound microphone capture with an explicit lifetime. */
public final class AudioCapture implements AutoCloseable {

    public static final AudioFormat SPEECH_PCM = new AudioFormat(16_000, 16, 1, true, false);

    private final TargetDataLine line;
    private final AudioInputStream stream;

    AudioCapture(TargetDataLine line) {
        this.line = line;
        var format = line.getFormat();
        stream = new AudioInputStream(new InputStream() {
            @Override
            public int read() throws IOException {
                if (format.getFrameSize() != 1) throw new IOException("Read complete audio frames.");
                byte[] sample = new byte[1];
                return read(sample, 0, sample.length) < 0 ? -1 : Byte.toUnsignedInt(sample[0]);
            }

            @Override
            public int read(byte[] bytes, int offset, int length) {
                Objects.checkFromIndexSize(offset, length, bytes.length);
                if (length == 0) return 0;
                while (!Thread.currentThread().isInterrupted()) {
                    int count = readAvailable(bytes, offset, length);
                    if (count != 0) return count;
                    try {
                        Thread.sleep(10);
                    } catch (InterruptedException stopped) {
                        Thread.currentThread().interrupt();
                        return -1;
                    }
                }
                return -1;
            }

            @Override
            public int available() {
                return AudioCapture.this.available();
            }

            @Override
            public void close() {
                AudioCapture.this.close();
            }
        }, format, AudioSystem.NOT_SPECIFIED);
    }

    private synchronized int readAvailable(byte[] bytes, int offset, int length) {
        if (!line.isOpen()) return -1;
        // A blocking mixer read may consume interrupts. Request only complete frames already ready.
        int count = Math.min(length, line.available());
        count -= count % line.getFormat().getFrameSize();
        return count == 0 ? 0 : line.read(bytes, offset, count);
    }

    private synchronized int available() {
        return line.isOpen() ? line.available() : 0;
    }

    /** Lists input devices that advertise support for this capture format. */
    public static List<Mixer.Info> devices(AudioFormat format) {
        var type = new DataLine.Info(TargetDataLine.class, format);
        return Arrays.stream(AudioSystem.getMixerInfo())
            .filter(device -> AudioSystem.getMixer(device).isLineSupported(type))
            .toList();
    }

    /** Opens the default input device in mono 16 kHz PCM for speech processing. */
    public static AudioCapture openMicrophone() throws LineUnavailableException {
        return openMicrophone(null, SPEECH_PCM);
    }

    /** Opens the chosen input device, or the default one when device is null. Capture starts here. */
    public static AudioCapture openMicrophone(Mixer.Info device, AudioFormat format)
        throws LineUnavailableException {
        var line = device == null ? AudioSystem.getTargetDataLine(format)
            : AudioSystem.getTargetDataLine(format, device);
        try {
            line.open(format);
            line.start();
            return new AudioCapture(line);
        } catch (LineUnavailableException | RuntimeException | Error failure) {
            line.close();
            throw failure;
        }
    }

    /**
     * The single live stream for this session, for one reader at a time. Closing either object
     * ends pending reads. Interrupting the reader ends its read and retains its interrupt status.
     */
    public AudioInputStream stream() {
        return stream;
    }

    /**
     * Writes at most the specified duration from the current stream to a WAV file.
     * A normal early end writes the frames collected so far. The capture remains open for its owner to close.
     */
    public int recordWave(Path file, Duration duration) throws IOException {
        return writeWave(stream, file, duration);
    }

    static int writeWave(AudioInputStream source, Path file, Duration duration) throws IOException {
        double seconds = duration.getSeconds() + duration.getNano() / 1_000_000_000.0;
        var format = source.getFormat();
        int frameSize = format.getFrameSize();
        long frames = (long) Math.floor(seconds * format.getFrameRate());
        if (frameSize <= 0 || frames <= 0 || frames > (Integer.MAX_VALUE - 128L) / frameSize) {
            throw new IllegalArgumentException("The duration must fit in one WAV recording.");
        }
        var bounded = new AudioInputStream(source, format, frames);
        // The file writer fills in the actual length if the device closes before the requested limit.
        var recording = new AudioInputStream(bounded, format, AudioSystem.NOT_SPECIFIED);
        Path destination = file.toAbsolutePath();
        Path pending = Files.createTempFile(destination.getParent(), ".escoria-recording-", ".wav");
        try {
            int bytes = AudioSystem.write(recording, AudioFileFormat.Type.WAVE, pending.toFile());
            try {
                Files.move(pending, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unavailable) {
                Files.move(pending, destination, StandardCopyOption.REPLACE_EXISTING);
            }
            return bytes;
        } finally {
            Files.deleteIfExists(pending);
        }
    }

    @Override
    public synchronized void close() {
        if (line.isOpen()) line.close();
    }
}
