# Recognition Operations

The linked Windows runtime ran Tess4J and Vosk against English, Spanish and Catalan material, with the same JNA version. The resampling boundary below incorporates the observed extra output frame. [Windows proof](../../../.agents/worker/operation-design/windows-proof/REPORT.md) · [Integrated contracts](README.md)

Design for [issue #44](https://github.com/DidacLL/escorIA/issues/44), within [Plan #38](https://github.com/DidacLL/escorIA/pull/38). Covers image text and recorded speech from the [accepted repertoire](../INITIAL-REPERTOIRE.md). These are proposed implementation contracts; the Windows proof above records the exercised native paths and the remaining packaging and quality checks.

## Callable contracts

Use Java 25 records and concrete family interfaces (each public type in its own file; imports from java.awt.image, java.nio.file and java.util). The image is the actual raster from acquisition, not an encoded file or handle. Audio is a supplied local recording, read when the call executes. No live capture, translation, speaker identification or automatic document OCR.

~~~java
public enum OcrLayout { AUTO, SINGLE_BLOCK, SPARSE_TEXT }
public record OcrInput(BufferedImage image, List<String> languageTags,
                       OcrLayout layout) {}
public record OcrWord(String text, int left, int top, int width, int height,
                      Double confidence) {}
public record OcrResult(String text, int imageWidth, int imageHeight,
                        List<OcrWord> words) {}

public record TranscribeInput(Path recording, String languageTag) {}
public record SpeechWord(String text, double startSeconds, double endSeconds,
                         Double confidence) {}
public record Transcript(String text, List<SpeechWord> words) {}

public interface RecognizeImageText extends OperationCall<OcrInput, OcrResult> {}
public interface TranscribeSpeech extends OperationCall<TranscribeInput, Transcript> {}
~~~

| Proposed ID | Family | Initial implementation |
|---|---|---|
| recognition.ocr.tesseract | RecognizeImageText | Tesseract CPU, Tess4J native adapter |
| recognition.speech.vosk | TranscribeSpeech | Vosk CPU, one selected small model per recording |

Implementations extend the corresponding Operation<I,O> and implement the family; the core explicitly registers available instances. Both contracts have a plausible alternative implementation (including a Routine that preprocesses an image then calls OCR, or a different speech recognizer), without requiring two shipped implementations or a generic Recognize<T> family. Pixel input and speech time are different domains. Use the existing require(id, Family.class) and preferred(Family.class) selection; no implicit fallback. Family conformance requires the text semantics and the location units below, not the same recognition technique, layout accuracy or scores.

**Inputs.** All fields non-null except optional confidence values. Lists are immutable snapshots. Treat the supplied image as read-only for the duration of a call; no implicit mutation, resize, rotation or crop. Image width and height must be positive; use checked arithmetic for native buffer sizes and respect the representable dimensions of Java and the native API. languageTags is a nonempty ordered list without duplicates, using supported BCP 47 tags (initially en, es, ca); the speech request selects exactly one language. Unsupported tags fail; no silent language detection or fallback to English. More languages may be exposed by installed compatible artifacts and explicit configuration, not by accepting arbitrary strings as model paths. Audio Path is absolute on the core's local filesystem and designates an accessible regular file, not a URI, microphone or immutable source ID. Follow the file group's final-component link policy.

**Outcomes.** text is the best-effort recognition of supplied material, not proof of its contents or a corrected/translated version. Preserve OCR engine reading order and line breaks (normalize CRLF/CR to LF only); speech joins nonempty finalized utterances in order with a single space, without invented punctuation/capitalization. A successful recognition with no detected text has an empty String and empty list. No detection does not prove that the image contains no text or the recording contains no speech. A result can contain inaccurate or hallucinated words. The location list contains only actually reported positions; it may be empty when an otherwise compatible technique cannot provide them. Preserve engine ordering. OCR coordinates are integer pixels relative to the supplied raster's top-left, x increasing right, y down, positive width/height and half-open rectangle within image bounds. Audio timestamps are finite nonnegative seconds relative to the recording's start, end >= start, in chronological order, within recording duration up to documented decoder rounding; do not make up missing times. A word's text is the engine-reported token, not a substring range into result.text. confidence is nullable, normalized to [0,1] from the engine's own word score where supplied; it is not calibrated probability or comparable across engines. Do not infer word positions by searching repeated text. A text consumer can use text alone.

Invalid inputs throw IllegalArgumentException; inaccessible/corrupt/unsupported media, model/native initialization or decoding failures, invalid engine output fail with a descriptive exception, observed by the existing call boundary. No fabricated blank result on a failure; no partial successful result after a failed decode. No external file effect on a successful call and no mandatory retention.

## Image text: Tesseract

**Selection.** Tesseract 5 uses local CPU OCR for printed text. Choose Tess4J 5.16.0 (Maven net.sourceforge.tess4j:tess4j:5.16.0, a concrete starting version) rather than a separate CLI/install, because the two acquisition groups already produce BufferedImage and Java bindings allow text plus word positions from one recognition pass. Pin tessdata_fast release 4.1.0, initially eng.traineddata, spa.traineddata, cat.traineddata mapped from en/es/ca. Integer LSTM weights favor resource economy; use engine mode 1, not legacy mode. Native text extraction from PDF/DOCX remains the first choice when appropriate; OCR covers pixels. No table reconstruction, handwriting guarantee, semantic correction or language detection.

**Adapter.** Use Tess4J's focused TessAPI JNA bindings, not a separate public Operation for image conversion. For each call:

1. Validate image size, requested languages and configured traineddata directory. Combine mapped model names in the supplied order with +. Create a fresh TessBaseAPI handle; initialize with TessBaseAPIInit2 and check zero status (OEM 1). Select PSM 3 for AUTO, 6 for SINGLE_BLOCK, 11 for SPARSE_TEXT; AUTO does not promise orientation detection.
2. Convert to an 8-bit grayscale raster (composite transparency against white, convert RGB luminance) using ordinary Java and a contiguous direct ByteBuffer; use the raw image API TessBaseAPISetImage with bytes-per-pixel 1 and row stride equal to width. Retain the buffer through recognition. No geometric transform, so returned coordinates correspond to the caller's pixels. Use checked buffer sizes and propagate actual allocation or native API failures. If this path proves inadequate for color text, evaluate preserving RGB within the same contract.
3. Call TessBaseAPIRecognize, require success, then obtain UTF-8 text and TSV (TessBaseAPIGetUTF8Text and TessBaseAPIGetTsvText with page index 0). Read native text as UTF-8, not platform default. Use TSV level 5 rows for words; parse the first eleven tab separators before text, retain coordinates and divide nonnegative confidence by 100. Reject malformed or out-of-range location/score data rather than manufacturing a box. Ignore non-word rows and their -1 confidence. Treat a null native output pointer as failure; an empty recognized string is normal. The OCR String comes from the same recognition pass as the words; no second recognition to obtain locations.
4. Free both returned strings with TessDeleteText and delete the handle in finally, including on failure. Do not share a mutable handle between concurrent calls. Keep the existing observer outside the native adapter.

The API sequence follows [TessAPI](https://github.com/nguyenq/tess4j/blob/master/src/main/java/net/sourceforge/tess4j/TessAPI.java); confirm the exact pinned JAR signatures and native pairing in the feasibility check. [Maven artifact](https://central.sonatype.com/artifact/net.sourceforge.tess4j/tess4j/5.16.0), [Tess4J release notes](https://tess4j.sourceforge.net/changelog.html), [Tesseract data documentation](https://tesseract-ocr.github.io/tessdoc/Data-Files.html), [pinned language files](https://github.com/tesseract-ocr/tessdata_fast/tree/4.1.0), [Tesseract OCR API](https://github.com/tesseract-ocr/tesseract/blob/main/include/tesseract/baseapi.h).

**Deployment and resources.** Tess4J, Tesseract and tessdata_fast use Apache-2.0; Leptonica and transitive native dependencies have their own notices. Tess4J's [usage documentation](https://tess4j.sourceforge.net/usage.html) and [native extraction notes](https://github.com/nguyenq/tess4j/blob/master/src/main/resources/readme.html) describe embedded Windows DLLs and loading; confirm exact x64 Tesseract/Leptonica DLLs and matching Microsoft VC runtime in the packaged Java 25 environment. Do not require a separate developer install or bundle unrelated PDF/Ghostscript OCR paths. Linux/macOS require compatible native Tesseract and Leptonica libraries and JNA binaries; availability is per platform, not guaranteed by Java portability. Check resolved Maven dependencies, native licenses and extraction/load paths in jpackage. Models are ordinary files, not JAR resources that require a database.

Use ordinary editable settings under application data for the traineddata directory and language-to-file mapping. A 20 million-pixel RGB int raster can occupy about 80 MB before the 20 MB grayscale copy and native work buffers; 200 dpi A4 is about 3.9 million pixels. These are storage estimates, not OCR RSS measurements. Tesseract may create internal OpenMP threads; evaluate OMP_THREAD_LIMIT and configure at process start only if it actually applies to the selected build and fits other native work. No model initialization at idle; measure repeated load cost and native retained memory before considering reuse. A native crash can terminate the resident JVM; verify stable calls, and consider a separate Tesseract CLI process only if the demonstrated risk/cost warrants it.

## Recorded speech: Vosk

**Selection.** Vosk 0.3.45 is a focused local speech recognizer using CPU, with an existing [Java/JNA distribution](https://central.sonatype.com/artifact/com.alphacephei/vosk/0.3.45) and compact language-specific models. Select these upstream artifacts (sizes are listed downloads, not expanded disk use or RAM):

| Language | Model directory after extracting official ZIP | Listed size |
|---|---|---:|
| en | vosk-model-small-en-us-0.15 | 40 MB |
| es | vosk-model-small-es-0.42 | 39 MB |
| ca | vosk-model-small-ca-0.4 | 42 MB |

[Official model catalogue and downloads](https://alphacephei.com/vosk/models) lists these as Apache-2.0. It reports typical small-model runtime memory around 300 MB; Catalan quality is not quantified in the catalogue. Explicit single-language selection is sufficient for the initial contribution; code-switching, proper names, accents and noise can reduce accuracy. Do not infer a quality ranking from incomparable WER datasets. The multilingual alternative [whisper.cpp](https://github.com/ggml-org/whisper.cpp) has CPU builds and a [75 MiB multilingual tiny model](https://github.com/ggml-org/whisper.cpp/tree/master/models) (MIT); its one-model multilingual coverage may be useful later. Vosk is selected for small targeted models, incremental PCM decoding, word locations and focused Java integration; not a measured superiority claim. Do not ship both.

**Media.** Initial supported file format is RIFF/WAVE PCM signed 16-bit little-endian, mono 16 kHz. Also accept mono/stereo 16-bit PCM WAVE at 44.1 or 48 kHz when the installed Java Sound provider supports the conversion to 16 kHz mono and the target-platform check below passes. Use AudioSystem.getAudioFileFormat/getAudioInputStream and validate actual format, not extension. For conversion use AudioSystem.isConversionSupported with target PCM_SIGNED, 16000 Hz, 16 bits, one channel, frame size 2, frame rate 16000, little endian, then getAudioInputStream(target, source). Do not pass container header bytes to the recognizer. Read the declared source frame count and count frames as they are consumed; fail on premature source EOF or incomplete input frames. Derive the expected converted frame count from actual source duration and the 16 kHz target rate using checked integer arithmetic. At one second both tested conversions returned 16,001 frames. Exclude the single resampler-tail frame beyond the expected duration, continue to check EOF, and fail on further excess. Test other lengths and rates before extending this allowance. Reject unsupported codec/container, nonfinite sample rate, corrupted input or unsupported conversion. No MP3/AAC/MP4 support promised. A caller with another format can explicitly use existing program execution and an owner-installed converter (e.g. FFmpeg to WAV 16 kHz mono) then pass the resulting file; no FFmpeg dependency, automatic external dispatch or media conversion Operation initially. [Java Sound API](https://docs.oracle.com/en/java/javase/25/docs/api/java.desktop/javax/sound/sampled/AudioSystem.html).

**Adapter.** Load the mapped model only on demand; use one model and recognizer per call initially, releasing recognizer then model in finally. Use the actual 0.3.45 native library with the JNA host. A small private JNA interface maps vosk_model_new/free, vosk_recognizer_new/free, vosk_recognizer_set_words, vosk_recognizer_accept_waveform, vosk_recognizer_result and vosk_recognizer_final_result directly (Pointer handles; set_words int 1, accept_waveform int return, UTF-8 result strings copied immediately, owned by recognizer). Null handles fail. This narrow binding is justified by the upstream Java wrapper's boolean acceptWaveForm, which cannot preserve the native decoder's -1 error status. Do not load a duplicate native library merely for the status. Verify the pinned release's header/exported symbols and JNA calling convention on Windows. The existing Java artifact is the native distribution candidate; if its exact native layout cannot be used directly, select the corresponding official Windows release binary with matching dependencies, not an unrelated runtime. No custom model runtime, JNI build or Python installation.

Feed frame-aligned PCM chunks (e.g. 8,000 bytes = 0.25 seconds) with actual byte length, using a recognizer initialized at 16000 Hz. Enable word results. Native accept status 0 continues, 1 reads finalized result, -1 (or unknown status) fails. Parse each result JSON with the existing JSON library; require text field, read result array of words with start/end/conf where present. At EOF read final_result once to include trailing speech, even if there was no silence. Never append partial_result; never reset timestamps per utterance. Empty finalized text is skipped. Retain all nonempty finalized text and word positions; reject invalid JSON/word timestamps/confidence rather than silently dropping a failed utterance. Check word timestamps across successive utterances against total decoded frames; allow at most documented decoder frame rounding (start with 0.1 s tolerance, measure). Do not fabricate location for words lacking time data. If a valid result has no positions, keep text. Verify exact multi-utterance timestamps and EOF flushing.

Evidence: [Vosk installation and Java support](https://alphacephei.com/vosk/install), [native releases](https://github.com/alphacep/vosk-api/releases/tag/v0.3.45), [C API header](https://github.com/alphacep/vosk-api/blob/master/src/vosk_api.h), [decoder status implementation](https://github.com/alphacep/vosk-api/blob/master/src/vosk_api.cc), [Java wrapper](https://github.com/alphacep/vosk-api/blob/master/java/lib/src/main/java/org/vosk/Recognizer.java), [native Java loading](https://github.com/alphacep/vosk-api/blob/master/java/lib/src/main/java/org/vosk/LibVosk.java). The upstream source inspection identifies the status issue; the linked Windows proof exercised this binding against the pinned Maven binary.

**Deployment and resources.** Runtime and selected models are Apache-2.0; review bundled Kaldi/OpenFST/math/compiler runtime and native transitive licenses/notices and record actual binary origins before distribution. Confirm Windows x64 DLL and dependent DLLs (including compiler runtime), JNA load from explicit packaged native directory and model directory paths including Unicode; verify model/engine offline operation. Linux/macOS require matching native builds; no guaranteed availability for other architectures. Resolve one JNA version with OCR and other native Operations, compatible with Java 25; Vosk's older Maven dependency is not a mandate to downgrade the application. Do not load native libraries/models at core idle. Keep ordinary editable model directory mapping per language. Each call owns its native model and recognizer; measure concurrent calls on the reference machine. PCM at target format is 32,000 bytes/sec; one hour is about 115 MB of decoded samples if buffered, but read in bounded chunks instead. Text and word result memory grows with duration; no universal guarantee on native memory. Measure cold load, decode real-time factor, native peak and post-call RSS; only consider model reuse if repeated calls demonstrate benefit. No shared model management framework. Missing or disabled resources exclude that implementation/language from available metadata; a later load failure is an actual call failure, not automatic model substitution. Other Operations remain usable. Model distribution can be separate local assets obtained explicitly from the official catalogue; record tested upstream artifacts and licenses during packaging. No silent download at invocation.

## Direct calls, observation and retained information

Use the application's existing JSON conversion and call-boundary inspection. For OCR the direct representation accepts an absolute image file path plus settings, e.g.:

~~~json
{"imagePath":"C:/Notes/page.png","languageTags":["ca","es"],"layout":"AUTO"}
~~~

Convert only at the registered OCR input boundary using the ordinary PNG/JPEG acquisition helper (check header dimensions before decode and actual raster after decode, reject invalid/unsupported data; no new Operation call hidden inside conversion). The in-process argument is OcrInput with BufferedImage, not a Path. Speech's direct representation maps recording to an absolute path string, e.g.:

~~~json
{"recording":"C:/Notes/meeting.wav","languageTag":"ca"}
~~~

Both results are JSON record objects, lists as arrays, nullable confidence as null, exact text retained. E.g. OCR result {"text":"Factura 12","imageWidth":800,"imageHeight":200,"words":[{"text":"Factura","left":15,"top":20,"width":100,"height":24,"confidence":0.93}]}; speech {"text":"bon dia","words":[{"text":"bon","startSeconds":0.2,"endSeconds":0.5,"confidence":0.8}]}. Examples illustrate shapes, not measured output. Use common call logs and suitable presentation of the actual entry raster and recognition settings, returned text and word positions, and recording path/language. The recording path identifies the supplied argument, not an immutable recording or a copy of its contents. Inspect the raster actually supplied to OCR rather than reading a path again. The native adapter does not need an additional capture or transport mechanism.

Routines may save recognition text or their own JSON containing text, words and source Path/page, language/settings and acquisition information when useful. Reuse earlier results only when the caller's logic considers the saved data applicable. Coordinate space for OCR is raster pixels (not PDF points or screen logical coordinates); caller retains page DPI/rotation/source or capture geometry when needed. Speech time refers to supplied recording; never infer equivalence to later file contents from path alone.

## Composition and integration

The current sibling proposals ([files/documents](files-documents.md), [computer interaction](computer-interaction.md), [text transformation](text-transformation.md)) are compatible at the in-process boundary. For example, with their proposed IDs and public types:

~~~java
var page = operations().require("documents.render-pdf-page",
        RenderPdfPageInput.class, PageImage.class)
    .call(new RenderPdfPageInput(pdfPath, 2, 200));
var ocr = operations().require("recognition.ocr.tesseract", RecognizeImageText.class)
    .call(new OcrInput(page.image(), List.of("ca"), OcrLayout.AUTO));
String pageText = ocr.text();
// Keep page.source() with this exact text; no implied text-to-pixel offset map.

var speech = operations().require("recognition.speech.vosk", TranscribeSpeech.class)
    .call(new TranscribeInput(recordingPath, "ca"));
String transcriptText = speech.text();
~~~

Use a caller-chosen source ID with the text-transformation group's TextPart(sourceId, text) and its UTF-16 span offsets, or a retrieval candidate referring to the saved snapshot. For a scanned page, use native document text first when adequate; decide to render/recognize a particular page in the Routine, not inside documents.text. For screen text use the returned BufferedImage from computer.screen.capture without saving/reloading pixels. For speech, use text for extraction and retain the original word timestamps if revisiting the recording is useful; no automatic mapping of UTF-16 spans to speech times. Separate future executions can read a retained UTF-8 transcript or structured JSON without loading speech models. Normal helper calls for image encoding, PCM conversion, TSV/JSON parsing are not Operations.

Integration decisions for orchestrator: align BufferedImage read-only convention and direct path conversion with the other groups; reconcile public record names/IDs and BCP 47 language handling, local path policy, existing JSON library and JNA dependency; preserve the distinction between caller source IDs, pixel boxes, time offsets and text spans. No new common media type or universal source/result schema required.

## Verification

Design checks to run during implementation; no recognition or packaging benchmark claimed.

| Case | Expected check |
|---|---|
| OCR language/layout | Render known large printed en/es/ca strings with accents, single block, sparse and multi-line page. Compare text against references (character error rate, preserve accents/newlines); inspect nonempty word boxes intersect known text regions and remain within actual input dimensions. Test mixed-language request and deterministic fixture ordering without requiring exact engine order for columns. |
| OCR acquisition/failures | Real PDF image-only page via PageImage and saved PNG via direct conversion; screen raster from acquisition when available. Blank white raster returns no text; unsupported language, missing/corrupt model, malformed image and native init/recognize failures are not blank success. Verify no mutation and repeated native cleanup. |
| Speech language/format | Short human-read WAV fixtures with known transcripts in en/es/ca, multiple utterances and last word without trailing silence. Compute WER with documented normalization; compare actual words/times to the supplied recordings with tolerances, verify monotonic absolute times and confidence range. Silence yields no text in controlled fixture; noise/wrong language may yield incorrect text rather than a reliable absence. Verify 16 kHz PCM and 44.1/48 kHz stereo conversion, including the valid one-second resampler tail; if unsupported, retain canonical WAV only and document. |
| Speech failure | Missing/corrupt model or recording, unsupported MP3 and invalid WAV header, truncated data, excess converted frames beyond the documented resampler tail, native decode failure and invalid JSON do not return a fabricated transcript. Model not installed fails clearly; all owned native handles close after success/failure. |
| Direct/nested calls | Invoke registered IDs directly and from a Routine calling page acquisition or transcribing a file then extracting text. Verify concrete input/output classes and actual nested observations; verify presentation of the actual raster and word boxes. Detach dashboard during a call, inspect on reconnect; unrelated cheap/owner-interaction call proceeds while recognition is running. |
| Resources and distribution | On Windows x64 Java 25 packaged runtime, offline and CPU-only, record resolved dependencies, native/model licenses and sizes, cold/warm elapsed time, OCR pixels/sec, speech real-time factor (elapsed/audio duration), peak core working set/private bytes/heap and post-call values for repeated calls; test concurrent calls plus unrelated work. Confirm no load at idle and no developer JDK or Python/FFmpeg install. Compare against [PR #19 resource report](https://github.com/DidacLL/escorIA/blob/b738fce1694b11fe6cc8fb2de9c38585d88ac2e7/.agents/worker/technical-feasibility/resources/REPORT.md), not an assumed memory budget. |

The Windows proof exercised native initialization, text and TSV extraction, word times, missing models, WAVE conversion and three-language fixtures. Vosk's four x64 DLLs were colocated and visible to the loader. Both orders of loading recognition and E5 succeeded in the same JVM. Clean-host installer behavior, native failure cleanup and accuracy on representative owner material remain implementation checks.
