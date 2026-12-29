package escoria.application;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** Creates the documented owner-editable application settings on first application startup. */
public final class ApplicationConfiguration {
    private ApplicationConfiguration() {}

    private static final String TEMPLATE = """
        # escorIA Core settings
        # Point to compatible local models, binaries, and shared runtime options without recompiling.
        #
        # --- ONNX Runtime ---
        # Execution accelerator: Hardware backend used for local ONNX models (CPU works everywhere; CUDA uses a compatible NVIDIA GPU and native ONNX Runtime). [CPU | CUDA]
        onnx.provider=CPU
        # Native ONNX Runtime directory: Directory with compatible native ONNX Runtime libraries. Restart Core after changing. (folder)
        # onnx.native.directory=
        # GPU device index: Backend-specific device index when using GPU acceleration. (0 or greater)
        # onnx.device=0
        # CPU worker threads: Override the default (up to four available CPU threads) per local ONNX inference session. (1..64)
        # onnx.threads=4
        #
        # --- Desktop Text Overlay ---
        # Overlay screen position: Default corner or center where floating desktop text notices appear. [TOP_LEFT | TOP_RIGHT | BOTTOM_LEFT | BOTTOM_RIGHT | CENTER]
        # desktop.text.position=BOTTOM_RIGHT
        # Overlay text color: Foreground color used for floating desktop text notices. (#RRGGBB)
        # desktop.text.color=#FFFFFF
        # Overlay font size (pt): Point size of floating desktop text notices. (8..96)
        # desktop.text.size=24
        #
        # --- OCR & Speech Recognition ---
        # Tesseract OCR data folder: Folder containing .traineddata language files for offline image/document OCR. (folder)
        # tesseract.tessdata=
        # Default OCR language: Tesseract language code (for example eng, cat, spa, or eng+spa).
        # tesseract.language=eng
        # Vosk speech model folder: Folder containing an unpacked Vosk model for offline speech-to-text recognition. (folder)
        # vosk.model=
        #
        # --- Text Embedding Model (ONNX) ---
        # Embedding model file: Path to a local .onnx text encoder used for semantic similarity, ranking, and clustering. (file)
        # embedding.onnx.model=
        # Embedding tokenizer: Path to the matching HuggingFace tokenizer.json file. (file)
        # embedding.onnx.tokenizer=
        #
        # --- Evidence & NLI Model (ONNX) ---
        # NLI model file: Path to a local .onnx natural-language inference model (e.g. mDeBERTa, RoBERTa-MNLI) for evidence verification. (file)
        # nli.onnx.model=
        # NLI tokenizer: Path to the matching HuggingFace tokenizer.json file. (file)
        # nli.onnx.tokenizer=
        #
        # --- Question Answering Model (ONNX) ---
        # QA model file: Path to a local .onnx extractive question-answering model for locating answer spans inside text. (file)
        # qa.onnx.model=
        # QA tokenizer: Path to the matching HuggingFace tokenizer.json file. (file)
        # qa.onnx.tokenizer=
        #
        # --- Advanced: ONNX Model Tuning ---
        # Query prefix: Optional text prepended to search queries (for models such as E5 or BGE).
        # embedding.onnx.queryPrefix=
        # Passage prefix: Optional text prepended to indexed passages before encoding.
        # embedding.onnx.passagePrefix=
        # Embedding max tokens: Maximum sequence token length for the embedding encoder. (16..8192)
        # embedding.onnx.maxTokens=512
        # Embedding output tensor: ONNX output node name read for token embeddings.
        # embedding.onnx.output=last_hidden_state
        # Embedding pooling: Mean averages attended token states; cls selects the first token state; pooled uses an already-pooled vector output. [mean | cls | pooled]
        # embedding.onnx.pooling=mean
        # NLI label order override: Comma-separated label order when the export has no usable id2label metadata.
        # nli.onnx.labels=
        # NLI max tokens: Maximum combined premise + hypothesis token length. (16..4096)
        # nli.onnx.maxTokens=512
        # NLI output tensor: ONNX output node name for classification logits.
        # nli.onnx.output=logits
        # QA max tokens: Maximum token length per question + context window. (32..4096)
        # qa.onnx.maxTokens=512
        # QA start-logits tensor: ONNX output node name for answer span start scores.
        # qa.onnx.startOutput=start_logits
        # QA end-logits tensor: ONNX output node name for answer span end scores.
        # qa.onnx.endOutput=end_logits
        # QA no-answer token index: Token index representing the unanswerable/CLS score. (0..512)
        # qa.onnx.noAnswerTokenIndex=0
        # QA sliding window (chars): Character window size used when scanning long documents. (100..10000)
        # qa.onnx.windowChars=1200
        # QA window overlap (chars): Character overlap between consecutive document windows. (0..5000)
        # qa.onnx.overlapChars=300
        # QA max answer tokens: Upper limit on the length of an extracted answer span. (1..512)
        # qa.onnx.maxAnswerTokens=41
        # Custom tokenizer native library: Optional path to a custom DJL native tokenizer library, selected when first opened in Core. Restart after changing. (file)
        # djl.tokenizer.library=
        #
        # --- Optional Local Language Models ---
        # llama.cpp executable: Local runtime selected through resource setup or by the owner. (file)
        # llama.binary=
        # GGUF model: Local model file available for owner Routines and future integrations. (file)
        # llama.model=
        """;

    /** Creates the documented {@code escoria.properties} template if absent without failing on existing malformed files. */
    public static void ensureTemplate(Path root) throws IOException {
        Path file = root.resolve("configuration").resolve("escoria.properties");
        if (Files.exists(file)) {
            return;
        }
        Path parent = file.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        try {
            Files.writeString(file, TEMPLATE, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
        } catch (FileAlreadyExistsException ignored) {
            // Another process or operation initialized the file first.
        }
    }

}
