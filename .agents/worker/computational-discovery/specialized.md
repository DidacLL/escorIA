# Computational Discovery — Specialized Pretrained Models

Scope: Independent survey of small, non-generalist pretrained models and deployable runtimes across audio, vision/document, and structured text modalities, evaluated for a Java 25 host on ordinary Windows x64 hardware (including CPU-only). Exact callable contracts, candidate catalogues, and final selection are out of scope.

Evidence discipline: **Documented** values come from upstream repositories, model cards, or published benchmarks. **Estimates** are marked explicitly where hardware or quantization configurations differ from the target host. **Untested** marks suitability or integration paths not yet verified on Java 25 / Windows x64 in this project.

---

## 1. Deployable Runtimes on Java 25 / Windows CPU

| Runtime / Binding | Mechanism & Artifacts | Resource & Platform Notes | Java 25 / Windows Status |
|---|---|---|---|
| **ONNX Runtime Java** (`com.microsoft.onnxruntime:onnxruntime` [v1.32.0](https://mvnrepository.com/artifact/com.microsoft.onnxruntime/onnxruntime)) | In-process JNI wrapper over C++ `CPUExecutionProvider`; Maven artifact bundles Windows x64, Linux x64, macOS x64 native binaries. | Supports FP32 and INT8 quantized `.onnx` graphs; tunable `intra_op_num_threads` and `ALL_ORT` graph optimization. May require Windows VC++ Redistributable. | **Documented** Windows x64 support; **untested** on JDK 25 native-access rules in this repo. |
| **Deep Java Library (DJL)** (`ai.djl:api`, `ai.djl.onnxruntime:onnxruntime-engine`, `ai.djl.huggingface:tokenizers` [v0.39.0](https://djl.ai/)) | High-level `Criteria`/`Predictor` API + Rust-backed HuggingFace `tokenizer.json` bindings over ONNX Runtime. | Eliminates manual JNI tensor plumbing and reimplementing BPE/WordPiece/SentencePiece tokenizers in Java. | **Documented** Windows x64 CPU support; **untested** on JDK 25 in this repo. |
| **sherpa-onnx** ([`k2-fsa/sherpa-onnx`](https://github.com/k2-fsa/sherpa-onnx), JitPack `v2.0.1`) | Offline speech toolkit over ONNX Runtime with official Java bindings ([Java API docs](https://k2-fsa.github.io/sherpa/onnx/java/index.html)) and Windows x64 native binaries. | Bundles VAD, streaming/offline ASR, TTS, and speaker diarization pipelines in one dependency; `.onnx` model files downloaded separately. | **Documented** Windows x64 Java support; **untested** on JDK 25 in this repo. |
| **Native CLI / Java 25 FFM** (`whisper.cpp`, `CTranslate2`) | Out-of-process CLI invocation (`ProcessBuilder`) or in-process `java.lang.foreign` (FFM) binding to C/C++ libraries. | Needed when ONNX export is awkward or slower than native engines (e.g., GGML quantized Whisper, CTranslate2 INT8 encoder-decoder NMT). Adds process/IPC or FFM binding maintenance. | **Estimate** for FFM/CLI overhead; **untested** in this repo. |

---

## 2. Priority Map of Specialized Model Families

Ordered by plausible usefulness and CPU feasibility on commodity Windows hardware (Tier 1: highest feasibility & immediate compositional value; Tier 2: useful with moderate resource or integration friction; Tier 3: heavier or deferred-only on CPU).

### Tier 1 — High Feasibility, Low Footprint, Immediate Compositional Leverage

#### 2.1 Voice Activity Detection (VAD): Silero VAD
- **Artifact:** [`snakers4/silero-vad`](https://github.com/snakers4/silero-vad) (ONNX, also bundled in `sherpa-onnx`).
- **Actual I/O:** Input: 16 kHz PCM audio chunks (~30 ms). Output: speech probability `[0, 1]` and speech-segment timestamps.
- **Resource & Benchmark:** **Documented** ~1.8–2 MB model file; **documented** <1 ms (~180–240 µs) per 30 ms chunk on a single CPU thread.
- **Compositional Leverage:** Near-zero-cost gate before ASR or speaker diarization; strips silence/noise so expensive models only run on active speech.

#### 2.2 Optical Character Recognition (OCR): RapidOCR / PP-OCRv4
- **Artifact:** [`RapidAI/RapidOCR`](https://github.com/RapidAI/RapidOCR) using PaddleOCR PP-OCRv4 ONNX models (`det` + `cls` + `rec`).
- **Actual I/O:** Input: raster image (PNG/JPEG/page render). Output: text bounding boxes, orientation angle (0°/180°), recognized text strings + confidence.
- **Resource & Benchmark:** **Documented** ONNX sizes: Mobile tier **~16.2 MB** total (`det` ~4.7 MB, `cls` ~0.6 MB, `rec` ~10.9 MB); Server tier **~204.1 MB** (`det` ~113 MB, `cls` ~0.6 MB, `rec` ~90.5 MB). **Reported/estimated** Java ONNX CPU latency: ~50–150 ms per typical snippet/image for Mobile (~50–100 MB RAM), vs. hundreds of ms to >1 s for Server (~300–600 MB RAM). Capping `limit_side_len` (default 960) and disabling `cls` on upright images cuts latency further.
- **Compositional Leverage:** Converts screenshots, scanned PDFs, and photos into structured text + coordinates for downstream indexing, NER, or classification.

#### 2.3 Dense Text Embeddings & Cross-Encoder Reranking
- **Artifacts:**
  - Bi-encoders: [`BAAI/bge-small-en-v1.5`](https://huggingface.co/BAAI/bge-small-en-v1.5) (33.4M params, 384d; requires query prefix) and [`sentence-transformers/all-MiniLM-L6-v2`](https://huggingface.co/sentence-transformers/all-MiniLM-L6-v2) (22.7M params, 384d).
  - Cross-encoder: [`BAAI/bge-reranker-base`](https://huggingface.co/BAAI/bge-reranker-base).
- **Actual I/O:** Bi-encoder: text -> L2-normalized 384d float vector. Cross-encoder: `(query, passage)` pair -> scalar relevance score.
- **Resource & Benchmark:** The [BGE-small-en-v1.5 model card](https://huggingface.co/BAAI/bge-small-en-v1.5) reports 51.68 for English retrieval and 62.17 overall on its MTEB table. These measurements apply to the evaluated model and dataset. Quantized ONNX size, latency and retrieval quality depend on the export, processor, input length and workload.
- **Compositional Leverage:** Two-stage retrieval: pre-compute and retain bi-encoder vectors in background/ingestion, then run cross-encoder reranking only on top-$K$ (e.g., $K=20\text{–}50$) candidates at query time.

#### 2.4 Fast Language Identification: fastText `lid.176.ftz`
- **Artifact:** [`lid.176.ftz`](https://fasttext.cc/docs/en/language-identification.html) (compressed variant of `lid.176.bin`, 126 MB).
- **Actual I/O:** Input: UTF-8 text string. Output: ISO language label(s) + probability across 176 languages.
- **Resource & Benchmark:** **Documented** ~917 KB file size; **documented** ~0.01–0.03 ms per sentence on CPU (70,000–90,000+ sentences/sec).
- **Constraints:** Requires a lightweight fastText/Java wrapper (not an ONNX graph).
- **Compositional Leverage:** Microsecond router before language-specific OCR, NMT, NLI, or embedding models.

#### 2.5 Text-to-Speech (TTS): Piper & Kokoro-82M
- **Artifacts:** [`rhasspy/piper`](https://github.com/rhasspy/piper) (VITS) and [`hexgrad/kokoro`](https://github.com/hexgrad/kokoro) / [`yakhyo/kokoro-onnx`](https://github.com/yakhyo/kokoro-onnx) (StyleTTS2-based), both supported in `sherpa-onnx` Java.
- **Actual I/O:** Input: text string + voice/speaker ID. Output: PCM/WAV audio.
- **Resource & Benchmark:**
  - Piper uses a voice-specific model. CPU throughput depends on the voice, host, utterance and whether loading is included. Comparable throughput on the reference Windows machine is unmeasured.
  - Kokoro-82M: **documented** ~82M params, ~310–330 MB FP32 ONNX (+ ~30 MB voice embeddings) or ~80–169 MB quantized; **documented** CPU RTF **~0.50–0.58** on standard multi-core CPUs (~1.7–2× faster than real-time).
- **Compositional Leverage:** Enables non-visual / audio output from retained summaries or notifications without external cloud TTS.

---

### Tier 2 — Useful Specialized Capabilities with Moderate CPU/Integration Cost

#### 2.6 Automatic Speech Recognition (ASR): Moonshine & `whisper.cpp`
- **Artifacts:** [`moonshine-ai/moonshine`](https://github.com/moonshine-ai/moonshine) (supported in `sherpa-onnx`) and [`ggml-org/whisper.cpp`](https://github.com/ggml-org/whisper.cpp).
- **Actual I/O:** Input: 16 kHz audio. Output: transcribed text (+ segment timestamps).
- **Resource & Benchmark:**
  - Moonshine (variable-length sliding-window Transformer, no 30 s zero-padding): Tiny (~34M), Small (~123M), Medium (~245M). **Documented** Linux x86 Core i7 CPU latency on short phrases: **~69 ms** (Tiny Streaming), **~269 ms** (Medium Streaming), with Medium Streaming achieving **~6.65% WER** vs. Whisper Large v3 **~7.44% WER**.
  - `whisper.cpp` (fixed 30 s window, GGML quantized): Tiny (~39M, ~39–75 MB), Base (~142 MB), Small (~244M, ~466 MB). **Documented** x86 Core i7 CPU latency: **~1,141 ms** (Tiny), **~3,425 ms** (Small).
- **Compositional Leverage:** Moonshine fits interactive/short voice commands on CPU; `whisper.cpp` (paired with Silero VAD) fits deferred/batch transcription of longer recordings and broader language coverage.

#### 2.7 Multimodal Image-Text Embeddings: MobileCLIP2 & SigLIP2
- **Artifacts:** [`felixhrdyn/mobileclip2-s0-onnx`](https://huggingface.co/felixhrdyn/mobileclip2-s0-onnx), [`plhery/mobileclip2-onnx`](https://huggingface.co/plhery/mobileclip2-onnx), [`upshift/siglip2-base-patch16-224-onnx`](https://huggingface.co/upshift/siglip2-base-patch16-224-onnx).
- **Actual I/O:** Input: resized image ($256\times256$ or $224\times224$) or text string. Output: L2-normalized embedding (512d for MobileCLIP2-S0, 768d for SigLIP2-Base).
- **Resource & Benchmark:** MobileCLIP2-S0 ONNX: **documented** ~43 MB FP32 / ~15 MB INT8 vision model, **~25–112 ms** CPU latency. SigLIP2-Base ONNX: **documented** ~372 MB FP32 / ~95 MB INT8 vision model, higher CPU latency (hundreds of ms).
- **Compositional Leverage:** Pre-compute image embeddings for local photo/screenshot search by text query or visual similarity without running a generative VLM.

#### 2.8 Zero-Shot NLI / Classification: `nli-deberta-v3-xsmall`
- **Artifact:** [`MoritzLaurer/nli-deberta-v3-xsmall`](https://huggingface.co/MoritzLaurer/nli-deberta-v3-xsmall) (70.8M params).
- **Actual I/O:** Input: `(premise, hypothesis)` text pair. Output: 3-class logits/probabilities (entailment, neutral, contradiction).
- **Resource & Benchmark:** **Documented** ~70.8M params (~140–300 MB depending on precision/format); **estimated/reported** ~3–20+ ms per pair on CPU via ONNX. English-centric unless using a multilingual NLI variant.
- **Compositional Leverage:** Deterministic-output routing, zero-shot topic/intent classification, and claim-against-source entailment checks without free-form LLM generation.

#### 2.9 Object Detection: YOLO11n / YOLOv8n
- **Artifact:** [Ultralytics YOLO11 / YOLOv8](https://docs.ultralytics.com/) exported to ONNX.
- **Actual I/O:** Input: $640\times640$ RGB image. Output: bounding boxes, class IDs, confidence scores.
- **Resource & Benchmark:** **Documented** YOLO11n (~2.6M params): **~56.1 ms** CPU ONNX latency at $640\times640$; YOLOv8n (~3.2M params, 37.3 mAP): **~80.4 ms**.
- **Compositional Leverage:** Fast visual pre-filter or cropper (detecting regions of interest) before invoking OCR or a heavier VLM.

#### 2.10 Zero-Shot Named Entity Recognition: GLiNER
- **Artifact:** [`urchade/GLiNER`](https://github.com/urchade/GLiNER) (`gliner_small-v2.1` ~166M params, `gliner_medium-v2.1` ~209M params).
- **Actual I/O:** Input: text + arbitrary list of entity type labels. Output: character/token spans with matched label and score.
- **Resource & Benchmark:** **Documented** ~630–660 MB FP32 ONNX (Small), ~790–830 MB FP32 ONNX (Medium); INT8 reduces disk size ~4× (~160–170 MB).
- **Material Caveats (Documented in Repo Issues):** Naive post-training INT8 quantization can noticeably degrade zero-shot span extraction (issues `#145`, `#218`), and out-of-the-box ONNX export does not automatically beat PyTorch CPU speed without explicit provider/threading tuning (`#155`, `#191`).
- **Compositional Leverage:** Extracts structured entities (people, dates, projects, custom owner-defined tags) from OCR or ASR outputs without an LLM.

#### 2.11 Speaker Diarization (`sherpa-onnx`)
- **Artifact:** [`k2-fsa/sherpa-onnx`](https://github.com/k2-fsa/sherpa-onnx) speaker diarization pipeline (`pyannote-segmentation` + `3D-Speaker` / NeMo embeddings + clustering).
- **Actual I/O:** Input: multi-speaker audio. Output: `(start, end, speaker_id)` segments.
- **Resource & Benchmark:** Runs offline in Java via `sherpa-onnx`; exact Windows x64 CPU latency and memory for full diarization pipelines are **untested** here.
- **Compositional Leverage:** Composes with Silero VAD and ASR to produce speaker-attributed transcripts from meetings or voice notes.

---

### Tier 3 — Heavier or Higher-Friction Capabilities (Best for Deferred / Background Work)

#### 2.12 Document Layout & Table Structure: Docling (`layout_heron` + `TableFormer`)
- **Artifact:** [`docling-project/docling`](https://github.com/docling-project/docling) ONNX models (`layout_heron` RT-DETR + `TableFormer`).
- **Actual I/O:** Input: page image. Output: typed layout bounding boxes (headings, tables, figures) and table cell structure.
- **Resource & Benchmark:** **Documented** ONNX sizes: `layout_heron` ~172 MB FP32 / **~68 MB** INT8; `TableFormer` encoder + decoder (~50–78 MB) + bbox. **Documented** CPU runtime RAM: **~0.4–0.8 GB** per worker session (up to ~1.6 GB peak without buffer optimization).
- **Compositional Leverage:** Preserves document reading order and table structure before OCR and chunked embedding, avoiding corrupted text chunks in PDFs.

#### 2.13 Small Vision-Language Models (VLMs): Florence-2 & SmolVLM
- **Artifacts:** [`onnx-community/Florence-2-base`](https://huggingface.co/onnx-community/Florence-2-base) (0.23B params) and [`HuggingFaceTB/SmolVLM-256M-Instruct`](https://huggingface.co/HuggingFaceTB/SmolVLM-256M-Instruct) (0.256B params).
- **Actual I/O:** Input: image + task prompt. Output: generated text (caption, OCR, grounded region tokens, or VQA answer).
- **Resource & Benchmark:** **Documented** sizes: Florence-2-base ~520 MB FP32 / **~270 MB** INT8 ONNX (~400–800 MB RAM estimated); SmolVLM-256M **<1 GB** RAM (~500–900 MB depending on precision).
- **Constraints:** Multi-file ONNX graphs (`vision_encoder`, `encoder`, `decoder` with KV-cache management) are substantially harder to wire in raw Java ONNX Runtime than single-pass encoders, and autoregressive decoding is slower on CPU-only hosts.

#### 2.14 Small Neural Machine Translation (NMT): Opus-MT & NLLB-200-distilled-600M
- **Artifacts:** Opus-MT (MarianMT, per-pair) and [`NLLB-200-distilled-600M`](https://huggingface.co/facebook/nllb-200-distilled-600M) (200 languages).
- **Actual I/O:** Input: source text (+ language tags). Output: translated text.
- **Resource & Benchmark:** **Documented** CTranslate2 INT8: Opus-MT ~70–100 MB, ~200–400 MB RAM, <20–30 ms/sentence; NLLB-200-distilled-600M ~600–800 MB, ~800 MB–1.5 GB RAM, ~50–200 ms/sentence (~3.6× faster than FP16 CPU).
- **Constraints:** CTranslate2 has no official Java binding (requires subprocess/FFM or ONNX export with dynamic-length decoder friction). NLLB-200 carries a **CC-BY-NC 4.0** non-commercial license.

---

## 3. Material Gaps & Uncertainties

1. **Java 25 + Windows x64 Runtime Verification:** All JNI/native bindings (`onnxruntime` 1.32.0, `djl` 0.39.0, `sherpa-onnx` v2.0.1) document Windows x64 CPU support, but actual behavior under **JDK 25** (including native-access restrictions and VC++ Redistributable assumptions) is **untested**.
2. **ONNX Tokenizer & Pre/Post-Processing Parity:** Non-text models (image resizing/normalization, STFT/mel-spectrograms for audio, BPE/WordPiece/SentencePiece for text) require exact preprocessing parity in Java. `djl.huggingface:tokenizers` solves text tokenization; `sherpa-onnx` solves speech preprocessing; vision/layout models still require careful Java image-tensor preprocessing.
3. **CPU Latency Variance & Quantization Quality:** Published CPU numbers are measured on varied x86/ARM CPUs (Core i7, Xeon, Raspberry Pi 5). Actual latency on the target Windows hardware—and accuracy impact of INT8 quantization on dense OCR (Florence-2) and span NER (GLiNER)—requires bounded local benchmarking.
4. **Autoregressive ONNX Graphs in Java:** Single-pass encoders (embeddings, NLI, YOLO, MobileCLIP, Silero VAD, PP-OCR) map cleanly to `OrtSession.run()`. Autoregressive encoder-decoder or decoder-only ONNX graphs (Florence-2, SmolVLM, NLLB) require KV-cache loop orchestration in Java unless wrapped by a runtime like `sherpa-onnx` or a native library.
