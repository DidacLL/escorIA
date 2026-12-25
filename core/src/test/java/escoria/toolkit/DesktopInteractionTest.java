package escoria.toolkit;

import java.awt.Point;
import java.awt.Rectangle;
import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.time.Duration;

import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DesktopInteractionTest {

    @TempDir Path directory;

    @Test
    void positionsSuggestionAbovePointerAtTheBottomOfAnOffsetDisplay() {
        var display = new Rectangle(-1920, -180, 1920, 1080);
        assertEquals(new Point(-260, 850),
            DesktopText.place(display, 260, 40, DesktopText.Position.BOTTOM_RIGHT, new Point(-2, 890)));
        assertEquals(new Point(-276, 844),
            DesktopText.place(display, 260, 40, DesktopText.Position.BOTTOM_RIGHT, null));
    }

    @Test
    void recordsOnlyRequestedFramesAndWritesActualLengthForShortInput() throws Exception {
        var format = AudioCapture.SPEECH_PCM;
        var bounded = directory.resolve("bounded.wav");
        try (var source = new AudioInputStream(new ByteArrayInputStream(new byte[3200]), format, 1600)) {
            AudioCapture.writeWave(source, bounded, Duration.ofMillis(25));
        }
        try (var recorded = AudioSystem.getAudioInputStream(bounded.toFile())) {
            assertEquals(400, recorded.getFrameLength());
            assertEquals(format.getSampleRate(), recorded.getFormat().getSampleRate());
        }

        var shortInput = directory.resolve("short.wav");
        try (var source = new AudioInputStream(new ByteArrayInputStream(new byte[100]), format, 50)) {
            AudioCapture.writeWave(source, shortInput, Duration.ofMillis(25));
        }
        try (var recorded = AudioSystem.getAudioInputStream(shortInput.toFile())) {
            assertEquals(50, recorded.getFrameLength());
        }
    }
}
