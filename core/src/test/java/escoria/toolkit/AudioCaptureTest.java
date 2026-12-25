package escoria.toolkit;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.TargetDataLine;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AudioCaptureTest {

    @TempDir Path directory;

    @Test
    void interruptionEndsAnIdleCaptureReadWithInterruptStatusIntact() throws Exception {
        var waiting = new CountDownLatch(1);
        var open = new AtomicBoolean(true);
        var result = new FutureTask<>(() -> {
            try (var capture = new AudioCapture(idleLine(open, waiting))) {
                assertEquals(-1, capture.stream().read(new byte[64]));
                return Thread.currentThread().isInterrupted();
            }
        });
        var reader = Thread.ofVirtual().start(result);
        try {
            assertTrue(waiting.await(2, TimeUnit.SECONDS));
            reader.interrupt();
            assertTrue(result.get(2, TimeUnit.SECONDS));
        } finally {
            reader.interrupt();
        }
        assertTrue(!open.get());
    }

    @Test
    void closingTheStreamReleasesTheLineAndEndsARead() throws Exception {
        var waiting = new CountDownLatch(1);
        var open = new AtomicBoolean(true);
        try (var capture = new AudioCapture(idleLine(open, waiting))) {
            var result = new FutureTask<>(() -> capture.stream().read(new byte[64]));
            var reader = Thread.ofVirtual().start(result);
            try {
                assertTrue(waiting.await(2, TimeUnit.SECONDS));
                capture.stream().close();
                assertEquals(-1, result.get(2, TimeUnit.SECONDS));
            } finally {
                reader.interrupt();
            }
        }
        assertTrue(!open.get());
    }

    @Test
    void failingRecordingPreservesAnExistingDestination() throws Exception {
        var destination = directory.resolve("owner.wav");
        Files.writeString(destination, "existing data");
        var broken = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("Test input stopped with an error.");
            }
        };
        try (var source = new AudioInputStream(broken, AudioCapture.SPEECH_PCM, 100)) {
            assertThrows(IOException.class, () -> AudioCapture.writeWave(source, destination, Duration.ofSeconds(1)));
        }
        assertEquals("existing data", Files.readString(destination));
        try (var entries = Files.list(directory)) {
            assertEquals(1, entries.count());
        }
    }

    private static TargetDataLine idleLine(AtomicBoolean open, CountDownLatch waiting) {
        return (TargetDataLine) Proxy.newProxyInstance(AudioCaptureTest.class.getClassLoader(),
            new Class<?>[] {TargetDataLine.class}, (proxy, method, args) -> switch (method.getName()) {
                case "getFormat" -> AudioCapture.SPEECH_PCM;
                case "isOpen" -> open.get();
                case "available" -> {
                    waiting.countDown();
                    yield 0;
                }
                case "close" -> {
                    open.set(false);
                    yield null;
                }
                default -> throw new AssertionError("Unexpected mixer call: " + method.getName());
            });
    }
}
