import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.NativeLibrary;
import java.nio.file.*;
import java.util.Map;
import static witness.protocol.Wire.*;

final class NativeWitness {
    static void run(String order) throws Exception {
        Path app = Path.of(ProcessHandle.current().info().command().orElseThrow())
                .getParent().resolve("app");
        Path temp = Path.of(System.getProperty("java.io.tmpdir"));
        check(temp.startsWith(data()), "private native temp directory");
        check(!Files.exists(Path.of(System.getenv("DJL_CACHE_DIR"))), "cold DJL cache");
        System.setProperty("RUST_LIBRARY_PATH", app.resolve("native-tokenizer/tokenizers.dll").toString());
        System.out.println("order=" + order + " temp=" + temp + " PATH=" + System.getenv("PATH"));
        if (order.equals("encoder-first")) encode();

        RecognitionProof.ocr("eng", "Invoice number 123");
        // Absolute path plus Windows search flags for side-by-side dependencies.
        final int LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR = 0x100;
        final int LOAD_LIBRARY_SEARCH_SYSTEM32 = 0x800;
        var dll = app.resolve("native-speech/libvosk.dll");
        var options = Map.<String, Object>of(Library.OPTION_STRING_ENCODING, "UTF-8",
                Library.OPTION_OPEN_FLAGS, LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR | LOAD_LIBRARY_SEARCH_SYSTEM32);
        var library = NativeLibrary.getInstance(dll.toString(), options);
        check(Files.isSameFile(dll, library.getFile().toPath()), "Vosk resolved to installed DLL");
        System.out.println("Vosk library: " + library.getFile());
        var vosk = Native.load(dll.toString(), RecognitionProof.Vosk.class, options);
        RecognitionProof.transcribe(vosk, "vosk-model-small-en-us-0.15",
                RecognitionProof.pcm(Path.of("test.wav").toFile()));

        if (order.equals("speech-first")) encode();
        check(order.equals("encoder-first") || order.equals("speech-first"), "test order");
        System.out.println("NATIVE FIXTURES COMPLETED");
    }

    private static void encode() throws Exception {
        try (var encoder = new EncoderProof(2)) {
            var values = encoder.encode("query: Quan arriba el tren?").values();
            var rail = encoder.encode("passage: El tren arriba a les nou.").values();
            var recipe = encoder.encode("passage: La recepta porta ous i farina.").values();
            check(values.length == 384 && EncoderProof.dot(values, rail) > EncoderProof.dot(values, recipe),
                    "E5 railway ranking");
            System.out.printf("E5 dims=%d rail=%.4f recipe=%.4f%n", values.length,
                    EncoderProof.dot(values, rail), EncoderProof.dot(values, recipe));
        }
    }
}
