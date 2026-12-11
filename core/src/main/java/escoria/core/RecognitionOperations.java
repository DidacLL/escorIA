package escoria.core;

import escoria.callable.RuntimeBindings;
import escoria.callable.recognition.OcrInput;
import escoria.callable.recognition.OcrResult;
import escoria.callable.recognition.TranscribeInput;
import escoria.callable.recognition.Transcript;
import escoria.core.recognition.TesseractOcr;
import escoria.core.recognition.VoskSpeech;

final class RecognitionOperations {
    private RecognitionOperations() {}

    static void register(Operations operations, RuntimeBindings bindings, Settings settings) {
        var ocr = new TesseractOcr(bindings, settings);
        operations.register(new Operations.Entry<>("recognition.ocr.tesseract", "Recognize image text",
                "Read printed text and word positions from an image with Tesseract.",
                OcrInput.class, OcrResult.class, ocr, ocr.unavailableReason()));

        var speech = new VoskSpeech(bindings, settings);
        operations.register(new Operations.Entry<>("recognition.speech.vosk", "Transcribe recorded speech",
                "Read speech and word times from a WAVE recording with Vosk.",
                TranscribeInput.class, Transcript.class, speech, speech.unavailableReason()));
    }
}
