# Recognition — Stage 1 Operation specification

The linked Windows runtime ran Tess4J and Vosk against English, Spanish and Catalan material, with the same JNA version. The resampling boundary below incorporates the observed extra output frame. [Windows proof](../../../.agents/worker/operation-design/windows-proof/REPORT.md) · [Integrated contracts](README.md)

Scope: image text and recorded speech from the [accepted repertoire](../INITIAL-REPERTOIRE.md), following [CALLABLES-TECHNICAL](../CALLABLES-TECHNICAL.md) and [APPLICATION-TECHNICAL](../APPLICATION-TECHNICAL.md). Public types below belong to package `escoria.callable.recognition` on the shared callable API classpath. This specifies Stage 1 contracts for implementation, not already implemented runtime code.

## Callable contracts

Use Java 25 records and concrete family interfaces in `escoria.callable.recognition` (each public type in its own file; imports from `java.awt.image`, `java.nio.file`, `java.util` and `escoria.callable.OperationCall`). The image is the actual raster from acquisition, not an encoded file or handle. Audio is a supplied local recording, read when the call executes. No live capture, translation, speaker identification or automatic document OCR.

~~~java
public enum OcrLayout { AUTO, SINGLE_BLOCK, SPARSE_TEXT }
public record OcrInput(BufferedImage image, List<String> languageTags,
                       OcrLayout layout, long maxPixels) {}
public record OcrWord(String text, int left, int top, int width, int height,
                      Double confidence) {}
public record OcrResult(String text, int imageWidth, int imageHeight,
                        List<OcrWord> words) {}

public record TranscribeInput(Path recording, String languageTag,
                              int maxDurationSeconds) {}
public record SpeechWord(String text, double startSeconds, double endSeconds,
                         Double confidence) {}
public record Transcript(String text, List<SpeechWord> words) {}

public interface RecognizeImageText extends OperationCall<OcrInput, OcrResult> {}
public interface TranscribeSpeech extends OperationCall<TranscribeInput, Transcript> {}
~~~

| ID | Family | Initial implementation |
|---|---|---|
| `recognition.ocr.tesseract` | `RecognizeImageText` | Tesseract CPU, Tess4J `TessAPI` JNA adapter |
| `recognition.speech.vosk` | `TranscribeSpeech` | Vosk CPU, one selected small model per recording |

Implementations extend Operation<I, O> and implement their family; the core explicitly registers both. A Routine may preprocess an image and call RecognizeImageText using the existing Java input. Family conformance requires the text semantics and location units below, not the same technique or accuracy. Use the ordinary require/preferred lookup.

**Inputs.** All fields non-null except optional `confidence` values. Lists are immutable snapshots. Treat the supplied image as read-only for the duration of a call; no implicit mutation, resize, rotation or crop. Image width and height must be positive; check their product using long arithmetic against positive `maxPixels` before allocating a native buffer. `languageTags` is a nonempty ordered list without duplicates, using canonical well-formed BCP 47 tags (initially `en`, `es`, `ca`); `TranscribeInput.languageTag` selects one well-formed BCP 47 tag. Normalize BCP 47 case canonically before looking up configured models; unsupported or ill-formed tags fail with `IllegalArgumentException` without silent language detection or fallback to English. Audio `Path` is absolute on the core's local filesystem and designates an accessible regular file, following the [files/documents](files-documents.md) final-component symlink rejection policy. `maxDurationSeconds` is positive; reject over-limit recordings instead of silently cutting them off.

**Outcomes.** text is the best-effort recognition of supplied material, not proof of its contents or a corrected/translated version. Preserve OCR engine reading order and line breaks (normalize CRLF/CR to LF only); speech joins nonempty finalized utterances in order with a single space, without invented punctuation/capitalization. A successful recognition with no detected text has an empty String and empty list. No detection does not prove that the image contains no text or the recording contains no speech. A result can contain inaccurate or hallucinated words. The location list contains only actually reported positions; it may be empty when an otherwise compatible technique cannot provide them. Preserve engine ordering. OCR coordinates are integer pixels relative to the supplied raster's top-left, x increasing right, y down, positive width/height and half-open rectangle within image bounds. Audio timestamps are finite nonnegative seconds relative to the recording's start, end >= start, in chronological order, within recording duration up to documented decoder rounding; do not make up missing times. A word's text is the engine-reported token, not a substring range into result.text. confidence is nullable, normalized to [0,1] from the engine's own word score where supplied; it is not calibrated probability or comparable across engines. Do not infer word positions by searching repeated text. A text consumer can use text alone.

Invalid inputs throw IllegalArgumentException; inaccessible/corrupt/unsupported media, model/native initialization or decoding failures, invalid engine output and exhausted configured limits fail with a descriptive exception, observed by the existing call boundary. No fabricated blank result on a failure; no partial successful result after a failed decode. No external file effect on a successful call and no mandatory retention.

## Image text: Tesseract

**Selection.** Tesseract 5 uses local CPU OCR for printed text. Choose Tess4J 5.16.0 (Maven net.sourceforge.tess4j:tess4j:5.16.0, a concrete starting version) rather than a separate CLI/install, because the two acquisition groups already produce BufferedImage and Java bindings allow text plus word positions from one recognition pass. Pin tessdata_fast release 4.1.0, initially eng.traineddata, spa.traineddata, cat.traineddata mapped from en/es/ca. Integer LSTM weights favor resource economy; use engine mode 1, not legacy mode. Native text extraction from PDF/DOCX remains the first choice when appropriate; OCR covers pixels. No table reconstruction, handwriting guarantee, semantic correction or language detection.

**Adapter.** Use Tess4J's focused TessAPI JNA bindings, not a separate public Operation for image conversion. For each call:

1. Validate image size, requested languages and configured traineddata directory. Combine mapped model names in the supplied order with +. Create a fresh TessBaseAPI handle; initialize with TessBaseAPIInit2 and check zero status (OEM 1). Select PSM 3 for AUTO, 6 for SINGLE_BLOCK, 11 for SPARSE_TEXT; AUTO does not promise orientation detection.
2. Convert to an 8-bit grayscale raster (composite transparency against white, convert RGB luminance) using ordinary Java and a contiguous direct ByteBuffer; use the raw image API TessBaseAPISetImage with bytes-per-pixel 1 and row stride equal to width. Retain the buffer through recognition. No geometric transform, so returned coordinates correspond to the caller's pixels. Use checked buffer sizes and respect the configured allocation limit. If this path proves inadequate for color text, evaluate preserving RGB within the same contract.
3. Call TessBaseAPIRecognize, require success, then obtain UTF-8 text and TSV (TessBaseAPIGetUTF8Text and TessBaseAPIGetTsvText with page index 0). Read native text as UTF-8, not platform default. Use TSV level 5 rows for words; parse the first eleven tab separators before text, retain coordinates and divide nonnegative confidence by 100. Reject malformed or out-of-range location/score data rather than manufacturing a box. Ignore non-word rows and their -1 confidence. Treat a null native output pointer as failure; an empty recognized string is normal. The OCR String comes from the same recognition pass as the words; no second recognition to obtain locations.
4. Free both returned strings with `TessDeleteText`, delete the handle, and invoke `java.lang.ref.Reference.reachabilityFence(buffer)` in `finally` (including on failure) so the direct `ByteBuffer` stays reachable throughout native execution. Do not share a mutable handle between concurrent calls. Keep the existing observer outside the native adapter.

The API sequence follows [TessAPI](https://github.com/nguyenq/tess4j/blob/master/src/main/java/net/sourceforge/tess4j/TessAPI.java); confirm the exact pinned JAR signatures and native pairing in the feasibility check. [Maven artifact](https://central.sonatype.com/artifact/net.sourceforge.tess4j/tess4j/5.16.0), [Tess4J release notes](https://tess4j.sourceforge.net/changelog.html), [Tesseract data documentation](https://tesseract-ocr.github.io/tessdoc/Data-Files.html), [pinned language files](https://github.com/tesseract-ocr/tessdata_fast/tree/4.1.0), [Tesseract OCR API](https://github.com/tesseract-ocr/tesseract/blob/main/include/tesseract/baseapi.h).

**Deployment, settings and resources.** Tess4J, Tesseract and `tessdata_fast` use Apache-2.0; Leptonica (`net.sourceforge.lept4j:lept4j:1.21.1`) and transitive native dependencies have their own notices. Exclude Tess4J's unused transitive `org.apache.pdfbox:{pdfbox, pdfbox-tools, jbig2-imageio}` and `com.github.jai-imageio:jai-imageio-core` artifacts so [files-documents.md](files-documents.md)'s `org.apache.pdfbox:pdfbox:3.0.8` is the single PDFBox runtime (`TessAPI` and `LoadLibs` require only `jna:5.17.0`, `lept4j:1.21.1`, `commons-io:2.19.0`, `jboss-vfs:3.2.17.Final` and `slf4j-api:2.0.17`). Tess4J's [usage documentation](https://tess4j.sourceforge.net/usage.html) and [native extraction notes](https://github.com/nguyenq/tess4j/blob/master/src/main/resources/readme.html) describe embedded Windows DLLs (`win32-x86-64/libtesseract551.dll` and `libleptonica1850.dll`); confirm matching Microsoft VC runtime in the `jpackage` Java 25 bundle without requiring a developer install.

Settings page `recognition.ocr.tesseract` ([APPLICATION-TECHNICAL](../APPLICATION-TECHNICAL.md#settings-and-preferences), `requiresRestart: true`): `{trainedDataDirectory, languages, maxPixels, maxConcurrent}`, defaulting when unconfigured to `{"trainedDataDirectory":null,"languages":{"en":"eng","es":"spa","ca":"cat"},"maxPixels":20000000,"maxConcurrent":1}`. `languages` maps canonical BCP 47 tags to Tesseract traineddata stems (`<trainedDataDirectory>/<stem>.traineddata`, rejecting path separators in stems). Setting `trainedDataDirectory: null` or `languages: {}` is valid ([application settings](../APPLICATION-TECHNICAL.md#settings-and-preferences)) and leaves `recognition.ocr.tesseract` registered in `operation.list` with `available: false` and `unavailableReason`; when configured, validate the directory, existing `<stem>.traineddata` files, and positive `maxPixels`/`maxConcurrent`. Effective pixel cap per call is `min(callerMaxPixels, configuredMaxPixels)`. A 20 million-pixel RGB int raster can occupy about 80 MB before the 20 MB grayscale copy and native work buffers; 200 dpi A4 is about 3.9 million pixels. Use a simple interruptible permit (`maxConcurrent`) held only during a call; no global serialization of Operations. Evaluate `OMP_THREAD_LIMIT` at process start only if it applies to the selected build. No model initialization at idle; verify stable calls and native cleanup.

## Recorded speech: Vosk

**Selection.** Vosk 0.3.45 is a focused local speech recognizer using CPU, with an existing [Java/JNA distribution](https://central.sonatype.com/artifact/com.alphacephei/vosk/0.3.45) and compact language-specific models. Select these upstream artifacts (sizes are listed downloads, not expanded disk use or RAM):

| Language | Model directory after extracting official ZIP | Listed size |
|---|---|---:|
| en | vosk-model-small-en-us-0.15 | 40 MB |
| es | vosk-model-small-es-0.42 | 39 MB |
| ca | vosk-model-small-ca-0.4 | 42 MB |

[Official model catalogue and downloads](https://alphacephei.com/vosk/models) lists these as Apache-2.0. It reports typical small-model runtime memory around 300 MB; Catalan quality is not quantified in the catalogue. Explicit single-language selection is sufficient for the initial contribution; code-switching, proper names, accents and noise can reduce accuracy. Do not infer a quality ranking from incomparable WER datasets. The multilingual alternative [whisper.cpp](https://github.com/ggml-org/whisper.cpp) has CPU builds and a [75 MiB multilingual tiny model](https://github.com/ggml-org/whisper.cpp/tree/master/models) (MIT); its one-model multilingual coverage may be useful later. Vosk is selected for small targeted models, incremental PCM decoding, word locations and focused Java integration; not a measured superiority claim. Do not ship both.

**Media.** Initial supported file format is RIFF/WAVE PCM signed 16-bit little-endian, mono 16 kHz. Also accept mono/stereo 16-bit PCM WAVE at 44.1 or 48 kHz when the installed Java Sound provider supports the conversion to 16 kHz mono and the target-platform check below passes. Use AudioSystem.getAudioFileFormat/getAudioInputStream and validate actual format, not extension. For conversion use AudioSystem.isConversionSupported with target PCM_SIGNED, 16000 Hz, 16 bits, one channel, frame size 2, frame rate 16000, little endian, then getAudioInputStream(target, source). Do not pass container header bytes to the recognizer. Bound known source frame count/duration before decoding, count source frames as they are consumed and fail on premature source EOF or incomplete input frames. Enforce the caller's duration against source frames using integer arithmetic. Derive the allowed output from validated source duration and the 16 kHz target rate. At an exact one-second limit both tested conversions returned 16,001 frames. Exclude the single resampler-tail frame beyond the target duration, continue to check EOF, and fail on further excess. Test other lengths and rates before extending this allowance. A genuine overlong source is rejected before conversion. Reject unsupported codec/container, nonfinite sample rate, corrupted input or unsupported conversion. No MP3/AAC/MP4 support promised. A caller with another format can explicitly use existing program execution and an owner-installed converter (e.g. FFmpeg to WAV 16 kHz mono) then pass the resulting file; no FFmpeg dependency, automatic external dispatch or media conversion Operation initially. [Java Sound API](https://docs.oracle.com/en/java/javase/25/docs/api/java.desktop/javax/sound/sampled/AudioSystem.html).

**Adapter.** Load the mapped model only on demand; use one model and recognizer per call initially, releasing recognizer then model in finally. Use the actual 0.3.45 native library with the JNA host. A small private JNA interface maps vosk_model_new/free, vosk_recognizer_new/free, vosk_recognizer_set_words, vosk_recognizer_accept_waveform, vosk_recognizer_result and vosk_recognizer_final_result directly (Pointer handles; set_words int 1, accept_waveform int return, UTF-8 result strings copied immediately, owned by recognizer). Null handles fail. This narrow binding is justified by the upstream Java wrapper's boolean acceptWaveForm, which cannot preserve the native decoder's -1 error status. Do not load a duplicate native library merely for the status. Verify the pinned release's header/exported symbols and JNA calling convention on Windows. The existing Java artifact is the native distribution candidate; if its exact native layout cannot be used directly, select the corresponding official Windows release binary with matching dependencies, not an unrelated runtime. No custom model runtime, JNI build or Python installation.

Feed frame-aligned PCM chunks (e.g. 8,000 bytes = 0.25 seconds) with actual byte length, using a recognizer initialized at 16000 Hz. Enable word results. Native accept status 0 continues, 1 reads finalized result, -1 (or unknown status) fails. Parse each result JSON with the existing JSON library; require text field, read result array of words with start/end/conf where present. At EOF read final_result once to include trailing speech, even if there was no silence. Never append partial_result; never reset timestamps per utterance. Empty finalized text is skipped. Retain all nonempty finalized text and word positions; reject invalid JSON/word timestamps/confidence rather than silently dropping a failed utterance. Check time limits across successive utterances against total decoded frames; allow at most documented decoder frame rounding (start with 0.1 s tolerance, measure). Do not fabricate location for words lacking time data. If a valid result has no positions, keep text. Verify exact multi-utterance timestamps and EOF flushing.

Evidence: [Vosk installation and Java support](https://alphacephei.com/vosk/install), [native releases](https://github.com/alphacep/vosk-api/releases/tag/v0.3.45), [C API header](https://github.com/alphacep/vosk-api/blob/master/src/vosk_api.h), [decoder status implementation](https://github.com/alphacep/vosk-api/blob/master/src/vosk_api.cc), [Java wrapper](https://github.com/alphacep/vosk-api/blob/master/java/lib/src/main/java/org/vosk/Recognizer.java), [native Java loading](https://github.com/alphacep/vosk-api/blob/master/java/lib/src/main/java/org/vosk/LibVosk.java). The upstream source inspection identifies the status issue; the linked Windows proof exercised this binding against the pinned Maven binary.

**Deployment, settings and resources.** Runtime and selected models are Apache-2.0; review bundled Kaldi/OpenFST/math/compiler runtime and native transitive licenses/notices and record actual binary origins before distribution. Extract all four Windows x64 DLLs from `vosk-0.3.45.jar`'s `win32-x86-64/` directory (`libvosk.dll`, `libgcc_s_seh-1.dll`, `libstdc++-6.dll`, `libwinpthread-1.dll`) together into the installed `app/native/vosk` directory, separate from the DJL native cache. On first speech invocation use JNA to call Windows `LoadLibraryExW` on the absolute libvosk.dll path with `LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR | LOAD_LIBRARY_SEARCH_DEFAULT_DIRS` (0x100 | 0x1000), so the colocated DLLs are resolved without a developer PATH. Retain the successful native handle for the core lifetime, then bind `libvosk.dll` by absolute path with UTF-8 string encoding using the single application JNA `net.java.dev.jna:jna:5.17.0` (overriding Vosk's `5.7.0` POM version). Do not load native libraries or models at core idle. Report an actual loader failure as a speech call failure. The [Windows loading reference](https://learn.microsoft.com/en-us/windows/win32/api/libloaderapi/nf-libloaderapi-loadlibraryexw) supports the search flags; the earlier proof relied on PATH. Substantiate the selected installed loading mechanism in the [remaining feasibility witness](../READINESS.md#remaining-design-feasibility).

Settings page `recognition.speech.vosk` ([APPLICATION-TECHNICAL](../APPLICATION-TECHNICAL.md#settings-and-preferences), `requiresRestart: true`): `{modelDirectories, maxDurationSeconds}`, defaulting when unconfigured to `{"modelDirectories":{},"maxDurationSeconds":3600}`. `modelDirectories` maps canonical BCP 47 tags (`"en"`, `"es"`, `"ca"`) to existing absolute Vosk model directories; an empty map is valid and leaves `recognition.speech.vosk` registered in `operation.list` with `available: false` and `unavailableReason`, while a populated map validates each directory and positive `maxDurationSeconds`. Effective duration cap per call is `min(callerMaxDurationSeconds, configuredMaxDurationSeconds)`, with one active transcription initially via a private interruptible permit so multiple ~300 MB models do not become resident simultaneously. PCM at target format is 32,000 bytes/sec; read in bounded chunks rather than buffering multi-hour files. Missing or disabled resources exclude `recognition.speech.vosk` from available metadata without affecting other Operations; a load failure during execution is an observed call failure, never automatic model substitution. No silent download at invocation.

## Direct calls, observation and retained information

For direct invocation of RecognizeImageText, accept an absolute regular-file image path plus OCR parameters as in this example. The core supplies the actual Java raster; a typed Java caller supplies it directly ([application technical](../APPLICATION-TECHNICAL.md)).

~~~json
{"imagePath":"C:/Notes/page.png","languageTags":["ca","es"],"layout":"AUTO","maxPixels":10000000}
~~~

Decode imagePath at the direct boundary using the shared regular-file PNG/JPEG ImageIO helper from [computer interaction](computer-interaction.md), checking header and actual dimensions against the caller's and configured pixel budgets. The Java argument is OcrInput with BufferedImage. Observe its raster, languageTags, layout and maxPixels; a known acquisition path can accompany the record as context, not replace the pixels. For direct speech invocation, the recording field is an absolute regular-file path string:

~~~json
{"recording":"C:/Notes/meeting.wav","languageTag":"ca","maxDurationSeconds":1200}
~~~

Record the actual speech input and OCR/transcription result, including text, word positions and confidence where supplied. A recorded path does not establish that the current WAV file is unchanged. Record the actual model and native implementation identity where available.

Routines may save recognition text or their own JSON containing text, words and source `Path`/page, input digest if version identity matters, language/model/settings and acquisition information. Reuse earlier results only when the caller's logic considers the saved data applicable. Coordinate space for OCR is raster pixels (not PDF points or screen logical coordinates); caller retains page DPI/rotation/source or capture geometry when needed. Speech time refers to supplied recording; never infer equivalence to later file contents from path alone.

## Composition and cross-contract boundaries

The integrated acquisition and text contracts ([files/documents](files-documents.md), [computer interaction](computer-interaction.md), [text transformation](text-transformation.md)) compose directly in process:

~~~java
var page = operations().require("documents.render-pdf-page",
        RenderPdfPageInput.class, PageImage.class)
    .call(new RenderPdfPageInput(pdfPath, 2, 200, 10000000));
var ocr = operations().require("recognition.ocr.tesseract", RecognizeImageText.class)
    .call(new OcrInput(page.image(), List.of("ca"), OcrLayout.AUTO, 10000000));
String pageText = ocr.text();
// Keep page.source() with this exact text; no implied text-to-pixel offset map.

var speech = operations().require("recognition.speech.vosk", TranscribeSpeech.class)
    .call(new TranscribeInput(recordingPath, "ca", 1200));
String transcriptText = speech.text();
~~~

Use a caller-chosen `sourceId` with `TextPart(sourceId, text)` ([text-transformation.md](text-transformation.md)) and its UTF-16 span offsets, or a retrieval candidate referring to the saved snapshot. For a scanned page, inspect `documents.text` first when adequate and invoke `documents.render-pdf-page` + `RecognizeImageText` in the Routine. For screen text pass the `BufferedImage` from `computer.screen.capture` directly into `OcrInput`. For speech, pass `Transcript.text()` to extraction/summarization and retain `Transcript.words()` timestamps separately if revisiting the recording matters.

- **Raster and direct input:** OcrInput holds the actual read-only BufferedImage. Direct invocation obtains it from imagePath; the historical viewer uses the recorded raster and word boxes, not today's image at that path.
- **Native coexistence:** unify JNA on `5.17.0`, pass `--enable-native-access=ALL-UNNAMED` on the Java 25 core launcher, isolate Vosk's four Windows DLLs from DJL tokenizers' MinGW DLLs, and exclude Tess4J's unused PDFBox/imageio dependencies.

## Verification

Design checks to run during implementation; no recognition or packaging benchmark claimed.

| Case | Expected check |
|---|---|
| OCR language/layout | Render known large printed en/es/ca strings with accents, single block, sparse and multi-line page. Compare text against references (character error rate, preserve accents/newlines); inspect nonempty word boxes intersect known text regions and remain within actual input dimensions. Test mixed-language request and deterministic fixture ordering without requiring exact engine order for columns. |
| OCR acquisition/failures | Real PDF image-only page via PageImage and saved PNG via direct conversion; screen raster from acquisition when available. Blank white raster returns no text; unsupported language, missing/corrupt model, malformed image, size cap and native init/recognize failures are not blank success. Verify no mutation and repeated native cleanup. |
| Speech language/format | Short human-read WAV fixtures with known transcripts in en/es/ca, multiple utterances and last word without trailing silence. Compute WER with documented normalization; compare actual words/times to the supplied recordings with tolerances, verify monotonic absolute times and confidence range. Silence yields no text in controlled fixture; noise/wrong language may yield incorrect text rather than a reliable absence. Verify 16 kHz PCM and 44.1/48 kHz stereo conversion; if unsupported, retain canonical WAV only and document. |
| Speech failure | Missing/corrupt model or recording, unsupported MP3 and invalid WAV header, truncated data, duration cap exceeded (including exact boundary), nonzero native decode failure and invalid JSON do not return a fabricated transcript. Model not installed fails clearly; all owned native handles close after success/failure. |
| Direct/nested calls | Invoke registered IDs directly and from a Routine calling page acquisition or transcribing a file then extracting text. Verify concrete input/output classes and actual nested observations; inspect the actual recorded raster and its coordinate correspondence. Detach dashboard during a call, inspect on reconnect; unrelated cheap/owner-interaction call proceeds while recognition permit occupied. |
| Resources and distribution | On Windows x64 Java 25 packaged runtime, offline and CPU-only, record resolved dependencies, native/model licenses and sizes, cold/warm elapsed time, OCR pixels/sec, speech real-time factor (elapsed/audio duration), peak core working set/private bytes/heap and post-call values for repeated calls; test two queued calls plus unrelated work. Confirm no load at idle and no developer JDK or Python/FFmpeg install. Compare against [PR #19 resource report](https://github.com/DidacLL/escorIA/blob/b738fce1694b11fe6cc8fb2de9c38585d88ac2e7/.agents/worker/technical-feasibility/resources/REPORT.md), not an assumed memory budget. |

The Windows proof exercised native initialization, text and TSV extraction, word times, missing models, WAVE conversion and three-language fixtures. Vosk's four x64 DLLs were colocated and visible to the loader. Both orders of loading recognition and E5 succeeded in the same JVM. Clean-host installer behavior, native failure cleanup and accuracy on representative owner material remain implementation checks.
