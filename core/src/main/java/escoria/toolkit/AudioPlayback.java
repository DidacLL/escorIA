package escoria.toolkit;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.BooleanControl;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.UnsupportedAudioFileException;

/** Plays finite sampled audio with controls scoped to the open playback session. */
public final class AudioPlayback implements AutoCloseable {

    private final SourceDataLine output;
    private final byte[] samples;
    private final int frameSize;
    private final double frameRate;
    private final int totalFrames;

    // All transport state and output writes are guarded by this instance.
    private Thread player;
    private int startFrame;
    private long outputStart;
    private int queuedBytes;

    private AudioPlayback(SourceDataLine output, byte[] samples) {
        this.output = output;
        this.samples = samples;
        frameSize = output.getFormat().getFrameSize();
        frameRate = output.getFormat().getFrameRate();
        totalFrames = samples.length / frameSize;
    }

    /** Lists output mixers advertising support for the supplied audio format. */
    public static List<Mixer.Info> devices(AudioFormat format) {
        var type = new DataLine.Info(SourceDataLine.class, format);
        return Arrays.stream(AudioSystem.getMixerInfo())
            .filter(device -> AudioSystem.getMixer(device).isLineSupported(type))
            .toList();
    }

    public static AudioPlayback open(Path file)
        throws IOException, UnsupportedAudioFileException, LineUnavailableException {
        return open(file, null);
    }

    /** Preloads a Java Sound audio file on the selected mixer, or on the default when null. */
    public static AudioPlayback open(Path file, Mixer.Info device)
        throws IOException, UnsupportedAudioFileException, LineUnavailableException {
        byte[] samples;
        AudioFormat format;
        try (var source = AudioSystem.getAudioInputStream(file.toFile())) {
            format = source.getFormat();
            samples = readSamples(source);
        }
        return openOutput(format, samples, device);
    }

    /** Preloads a finite stream. The caller owns the stream. */
    public static AudioPlayback open(AudioInputStream source, Mixer.Info device)
        throws IOException, LineUnavailableException {
        return openOutput(source.getFormat(), readSamples(source), device);
    }

    private static byte[] readSamples(AudioInputStream source) throws IOException {
        int frameSize = source.getFormat().getFrameSize();
        if (frameSize <= 0) throw new IllegalArgumentException("Audio must have a fixed frame size.");
        var samples = new ByteArrayOutputStream();
        var buffer = new byte[Math.max(1, 8192 / frameSize) * frameSize];
        int count;
        while ((count = source.read(buffer)) != -1) samples.write(buffer, 0, count);
        byte[] raw = samples.toByteArray();
        int alignedLength = raw.length - (raw.length % frameSize);
        return alignedLength == raw.length ? raw : Arrays.copyOf(raw, alignedLength);
    }

    private static AudioPlayback openOutput(AudioFormat format, byte[] samples, Mixer.Info device)
        throws LineUnavailableException {
        var output = AudioSystem.getSourceDataLine(format, device);
        try {
            output.open(format);
            return new AudioPlayback(output, samples);
        } catch (LineUnavailableException | RuntimeException | Error failure) {
            output.close();
            throw failure;
        }
    }

    /** Starts or resumes playback. At the end, play starts again at the beginning. */
    public synchronized void play() {
        checkOpen();
        if (player != null || totalFrames == 0) return;
        if (startFrame == totalFrames) startFrame = 0;
        queuedBytes = startFrame * frameSize;
        outputStart = output.getLongFramePosition();
        output.start();
        player = Thread.ofVirtual().name("escoria-audio-playback").start(this::transfer);
    }

    /** Pauses while retaining the last rendered position. */
    public synchronized void pause() {
        checkOpen();
        if (player == null) return;
        output.stop();
        startFrame = renderedFrame();
        player = null;
        output.flush();
    }

    /** Stops playback and rewinds to the beginning. */
    public synchronized void stop() {
        pause();
        startFrame = 0;
    }

    /** Seeks within the audio. Playback continues if it was running. */
    public synchronized void seek(Duration position) {
        checkOpen();
        if (position.isNegative() || position.compareTo(duration()) > 0) {
            throw new IllegalArgumentException("Playback position is outside the audio duration.");
        }
        boolean wasPlaying = player != null;
        pause();
        startFrame = (int) Math.min(totalFrames, Math.round(position.toNanos() / 1e9 * frameRate));
        if (wasPlaying && startFrame < totalFrames) play();
    }

    public synchronized boolean isPlaying() {
        checkOpen();
        return player != null;
    }

    public synchronized Duration position() {
        checkOpen();
        return frameTime(player == null ? startFrame : renderedFrame());
    }

    public synchronized Duration duration() {
        checkOpen();
        return frameTime(totalFrames);
    }

    private Duration frameTime(int frames) {
        return Duration.ofNanos(Math.round(frames * 1e9 / frameRate));
    }

    private int renderedFrame() {
        long frames = output.getLongFramePosition() - outputStart;
        return (int) Math.clamp(startFrame + frames, startFrame, queuedBytes / frameSize);
    }

    private void transfer() {
        synchronized (this) {
            try {
                while (player == Thread.currentThread() && output.isOpen()) {
                    // Only queue bytes that fit, so controls can take the same lock without waiting
                    // for the device to render a blocking write.
                    int bytes = Math.min(samples.length - queuedBytes, output.available());
                    bytes -= bytes % frameSize;
                    if (bytes > 0) queuedBytes += output.write(samples, queuedBytes, bytes);

                    if (queuedBytes == samples.length && renderedFrame() == totalFrames) {
                        output.stop();
                        startFrame = totalFrames;
                        return;
                    }
                    wait(5);
                }
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            } finally {
                if (player == Thread.currentThread()) player = null;
            }
        }
    }

    public synchronized boolean supportsGain() {
        checkOpen();
        return output.isControlSupported(FloatControl.Type.MASTER_GAIN);
    }

    /** Gain range in decibels supported by the selected mixer for this playback session. */
    public record Gain(float minimum, float maximum, float current) {}

    /** @throws UnsupportedOperationException if the mixer does not expose playback gain */
    public synchronized Gain gain() {
        var control = gainControl();
        return new Gain(control.getMinimum(), control.getMaximum(), control.getValue());
    }

    public synchronized void setGain(float decibels) {
        if (!Float.isFinite(decibels)) throw new IllegalArgumentException("Gain must be finite.");
        gainControl().setValue(decibels);
    }

    public synchronized boolean supportsMute() {
        checkOpen();
        return output.isControlSupported(BooleanControl.Type.MUTE);
    }

    /** @throws UnsupportedOperationException if the mixer does not expose playback mute */
    public synchronized boolean isMuted() {
        return muteControl().getValue();
    }

    public synchronized void setMuted(boolean muted) {
        muteControl().setValue(muted);
    }

    private FloatControl gainControl() {
        if (!supportsGain()) throw new UnsupportedOperationException("Playback gain is unavailable on this mixer.");
        return (FloatControl) output.getControl(FloatControl.Type.MASTER_GAIN);
    }

    private BooleanControl muteControl() {
        if (!supportsMute()) throw new UnsupportedOperationException("Playback mute is unavailable on this mixer.");
        return (BooleanControl) output.getControl(BooleanControl.Type.MUTE);
    }

    private void checkOpen() {
        if (!output.isOpen()) throw new IllegalStateException("Audio playback is closed.");
    }

    @Override
    public synchronized void close() {
        player = null;
        output.close();
    }
}
