package escoria.core.recognition;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Path;

final class WaveRecording {
    static final int RATE = 16_000;
    static final int FRAME_BYTES = 2;
    private static final int RIFF = 0x46464952;
    private static final int WAVE = 0x45564157;
    private static final int DATA = 0x61746164;
    private static final AudioFormat TARGET = new AudioFormat(RATE, 16, 1, true, false);

    private final CountingSource source;
    final int sourceRate;
    final long frames;

    WaveRecording(Path recording, AudioInputStream input) throws IOException {
        var format = input.getFormat();
        sourceRate = (int) format.getSampleRate();
        int channels = format.getChannels();
        boolean canonical = sourceRate == RATE && channels == 1;
        boolean convertible = (sourceRate == 44_100 || sourceRate == 48_000) && (channels == 1 || channels == 2);
        if (!AudioFormat.Encoding.PCM_SIGNED.equals(format.getEncoding()) || format.isBigEndian()
                || format.getSampleSizeInBits() != 16 || (!canonical && !convertible)
                || format.getSampleRate() != sourceRate || format.getFrameRate() != sourceRate
                || format.getFrameSize() != FRAME_BYTES * channels) {
            throw new IOException("Unsupported WAVE format (expected 16-bit PCM): " + format);
        }

        long dataBytes = dataLength(recording);
        if (dataBytes % format.getFrameSize() != 0 || dataBytes / format.getFrameSize() != input.getFrameLength()) {
            throw new IOException("WAVE data length does not match whole declared frames: " + recording);
        }
        frames = input.getFrameLength();
        source = new CountingSource(input);
    }

    AudioInputStream pcm() throws IOException {
        if (sourceRate == RATE) return source;
        if (!AudioSystem.isConversionSupported(TARGET, source.getFormat())) {
            throw new IOException("Java Sound cannot convert WAVE from " + source.getFormat() + " to " + TARGET);
        }
        return AudioSystem.getAudioInputStream(TARGET, source);
    }

    long expectedDecodedFrames() {
        // Sample starts before the recording ends, including a final fractional frame.
        return Math.addExact(Math.multiplyExact(frames, RATE), sourceRate - 1) / sourceRate;
    }

    void checkConsumed(Path recording) throws IOException {
        if (source.bytesRead != frames * source.getFormat().getFrameSize()) {
            throw new EOFException("WAVE ended before all declared source frames were read: " + recording);
        }
    }

    // Java Sound supplies the format and PCM stream. Its frame count can round down an invalid
    // partial frame, so check the RIFF and data extents independently before decoding.
    private static long dataLength(Path recording) throws IOException {
        try (var file = FileChannel.open(recording)) {
            var header = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN);
            readFully(file, header);
            if (header.getInt() != RIFF) throw new IOException("Expected a RIFF/WAVE recording: " + recording);
            long riffEnd = 8L + Integer.toUnsignedLong(header.getInt());
            if (header.getInt() != WAVE || riffEnd < 12 || riffEnd > file.size()) {
                throw new IOException("Invalid or truncated RIFF/WAVE header: " + recording);
            }
            var chunk = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
            while (file.position() + 8 <= riffEnd) {
                readFully(file, chunk);
                boolean data = chunk.getInt() == DATA;
                long size = Integer.toUnsignedLong(chunk.getInt());
                long next = file.position() + size + (size & 1);
                if (next > riffEnd) throw new EOFException("Truncated WAVE chunk: " + recording);
                if (data) return size;
                file.position(next);
            }
            throw new IOException("WAVE has no data chunk: " + recording);
        }
    }

    private static void readFully(FileChannel file, ByteBuffer buffer) throws IOException {
        buffer.clear();
        while (buffer.hasRemaining()) {
            if (file.read(buffer) < 0) throw new EOFException("Incomplete WAVE header");
        }
        buffer.flip();
    }

    private static final class CountingSource extends AudioInputStream {
        private long bytesRead;

        CountingSource(AudioInputStream source) {
            super(source, source.getFormat(), source.getFrameLength());
        }

        @Override
        public int read(byte[] bytes, int offset, int length) throws IOException {
            int read = super.read(bytes, offset, length);
            if (read > 0) bytesRead += read;
            return read;
        }
    }
}
