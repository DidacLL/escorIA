package escoria.toolkit;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.BooleanControl;
import javax.sound.sampled.Clip;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.UnsupportedAudioFileException;

/** Plays finite sampled audio with controls scoped to the open clip. */
public final class AudioPlayback implements AutoCloseable {

    private final Clip clip;

    private AudioPlayback(Clip clip) {
        this.clip = clip;
    }

    /** Lists output mixers advertising clips in the supplied format. */
    public static List<Mixer.Info> devices(AudioFormat format) {
        var type = new DataLine.Info(Clip.class, format);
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
        try (var source = AudioSystem.getAudioInputStream(file.toFile())) {
            return open(source, device);
        }
    }

    /** Preloads a finite stream. The caller owns the stream. */
    public static AudioPlayback open(AudioInputStream source, Mixer.Info device)
        throws IOException, LineUnavailableException {
        var type = new DataLine.Info(Clip.class, source.getFormat());
        var line = (Clip) (device == null ? AudioSystem.getLine(type) : AudioSystem.getMixer(device).getLine(type));
        try {
            line.open(source);
            return new AudioPlayback(line);
        } catch (IOException | LineUnavailableException | RuntimeException | Error failure) {
            line.close();
            throw failure;
        }
    }

    /** Starts or resumes playback. At the end of the clip, play starts again at the beginning. */
    public synchronized void play() {
        checkOpen();
        if (clip.isRunning()) return;
        if (clip.getFramePosition() >= clip.getFrameLength()) clip.setFramePosition(0);
        clip.start();
    }

    /** Pauses while retaining the current playback position. */
    public synchronized void pause() {
        checkOpen();
        clip.stop();
    }

    /** Stops playback and rewinds to the beginning. */
    public synchronized void stop() {
        pause();
        clip.setFramePosition(0);
    }

    /** Seeks within the clip. Playback continues if it was running. */
    public synchronized void seek(Duration position) {
        checkOpen();
        if (position.isNegative() || position.compareTo(duration()) > 0) {
            throw new IllegalArgumentException("Playback position is outside the clip.");
        }
        clip.setMicrosecondPosition(position.toNanos() / 1_000);
    }

    public synchronized boolean isPlaying() {
        checkOpen();
        return clip.isRunning();
    }

    public synchronized Duration position() {
        checkOpen();
        return Duration.of(clip.getMicrosecondPosition(), java.time.temporal.ChronoUnit.MICROS);
    }

    public synchronized Duration duration() {
        checkOpen();
        return Duration.of(clip.getMicrosecondLength(), java.time.temporal.ChronoUnit.MICROS);
    }

    public synchronized boolean supportsGain() {
        checkOpen();
        return clip.isControlSupported(FloatControl.Type.MASTER_GAIN);
    }

    /** Gain range in decibels supported by the selected mixer for this clip. */
    public record Gain(float minimum, float maximum, float current) {}

    /** @throws UnsupportedOperationException if the mixer does not expose per-clip gain */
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
        return clip.isControlSupported(BooleanControl.Type.MUTE);
    }

    /** @throws UnsupportedOperationException if the mixer does not expose per-clip mute */
    public synchronized boolean isMuted() {
        return muteControl().getValue();
    }

    public synchronized void setMuted(boolean muted) {
        muteControl().setValue(muted);
    }

    private FloatControl gainControl() {
        if (!supportsGain()) throw new UnsupportedOperationException("Per-clip gain is unavailable on this mixer.");
        return (FloatControl) clip.getControl(FloatControl.Type.MASTER_GAIN);
    }

    private BooleanControl muteControl() {
        if (!supportsMute()) throw new UnsupportedOperationException("Per-clip mute is unavailable on this mixer.");
        return (BooleanControl) clip.getControl(BooleanControl.Type.MUTE);
    }

    private void checkOpen() {
        if (!clip.isOpen()) throw new IllegalStateException("Audio playback is closed.");
    }

    @Override
    public synchronized void close() {
        clip.close();
    }
}
