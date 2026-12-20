# Stage 1 — Verification, Live Model Inference, and Efficiency Report

**Date:** 2026-12-20  
**Branch:** `plan/stage1-functionality` (PR #120)  
**Baseline commit:** `7b663cc` → **Post-repair & audit fixes**  
**Environment:** Windows, Java 25, Maven 3.9.11, CPU execution (`onnx.provider=CPU`, `onnx.threads=4`)

---

## 1. Automated Verification & Static Invariants

- **Maven test suite (`mvn test` across all modules):**
  - `local-protocol`: `BUILD SUCCESS`
  - `core`: **100 tests run, 0 failures, 0 errors**, 5 skipped (external model assets unconfigured in default test profile)
  - `dashboard`: **2 tests run, 0 failures, 0 errors** (JavaFX `OperationInput` contract checks; gracefully skipped on headless CI without display)
- **Static architectural invariants verified after repair (`eed980a`):**
  - `0` `tools.jackson` references in `escoria.toolkit` (`ComputationalStateStore` uses binary `.bin` persistence)
  - `0` direct `.execute(...)` calls in `escoria.operations` or `escoria.routines` (enforced at compile time via `protected Operation.execute`)
  - `0` `core.run(...)` or `new Op(core)` calls inside `escoria.operations` (every compound computation is a `Routine` in `escoria.routines`)

---

## 2. Live End-to-End Application Verification (Separate Core JVM + Real JavaFX Dashboard)

Verified in an isolated `-Descoria.root` directory with a resident `escoria.core.Core` JVM and live JavaFX Dashboard components:

| # | Behavior Verified Live | Result |
|---|---|---|
| 1 | Independent `Core` JVM starts and listens on loopback TCP | **PASS** |
| 2 | Ordinary Java log files (`logs/core-0.log`) and SQLite (`escoria.db`) created in `escoria.root` | **PASS** |
| 3 | Live ClassGraph discovery across TCP/JSON | **PASS** |
| 4 | JavaFX Dashboard views (`HomeView`, `ActivityView`, `ConfigurationView`, `PlaygroundView`, `NotificationsBar`) and `OperationInput.isSupported()` on all discovered Operations | **PASS** |
| 5 | Invalid Routine compilation preserves entered source in SQLite and returns line/column-mapped diagnostics | **PASS** |
| 6 | Valid `ResumableRoutine` and `sharedOperations` Routines compile to `classes/` and round-trip through SQLite | **PASS** |
| 7–11 | Prepared lexical and Naive Bayes artifacts survive Core JVM restart without re-indexing or refitting | **PASS** |
| 12–13 | `askOwner` / `notifyOwner` survives frontend disconnect/reconnect while unrelated Operations execute concurrently | **PASS** |
| 14–15 | Interrupted `ResumableRoutine` wakes under original UUID after Core JVM restart, re-enters at `checkpoint(...)`, and finishes without re-executing pre-checkpoint code | **PASS** |
| 16 | `ExtractAndEvaluateRoutine` runs end-to-end over TCP/JSON and returns `SUPPORTED` | **PASS** |

---

## 3. Live Real-Model Inference Verification (Single Core JVM, Zero Native DLL Collisions)

Executed with all 5 real local model/native engines configured simultaneously in `models.properties`:

- **Embedding encoder:** `e5.onnx` (Xenova quantized multilingual E5-small, 384-dim) + `tokenizer.json`
- **OCR:** `tesseract-ocr/tessdata_fast` `eng.traineddata`
- **Speech recognition:** `vosk-model-small-en-us-0.15` on SAPI-synthesized spoken English WAV
- **Extractive QA:** `Xenova/distilbert-base-cased-distilled-squad` (`model_quantized.onnx` + `tokenizer.json`)
- **NLI:** `Xenova/nli-deberta-v3-xsmall` (`model_quantized.onnx` + `tokenizer.json` + `config.json`)

| # | Live Model / Operation Check | Measured Outcome (Post-Repair) |
|---|---|---|
| 1 | `OnnxVectorPrepare` (4 passages, E5) | **PASS** — 384-dim normalized vectors persisted with SHA-256 `modelId` |
| 2 | `PreparedVectorRankRoutine` (reusing stored E5 vectors) | **PASS** — ranked kernel passage #1 (`score = 0.8624`) |
| 3 | `VectorCentroidFit` + `CentroidClassifyRoutine` (reusing stored E5 vectors) | **PASS** — classified `"systems"` (`score = 0.8998`) |
| 4 | `VectorKMeansCluster` (reusing stored E5 vectors, `k = 2`) | **PASS** — separated finance `[0, 1]` vs. systems `[2, 3]` |
| 5 | `EmbeddingTextSimilarityRoutine` (E5) | **PASS** — `"invoice payment"` vs. `"billing receipt"` `score = 0.9292` |
| 6 | Single-pass `OcrRecognize` (`RIL_WORD`) on rendered PNG | **PASS** — `"ESCORIA AUDIT\nLINE TWO 2026"` + 5 word bounding boxes |
| 7 | `DocumentRecognizeRoutine` on 2-page mixed PDF | **PASS** — native text on p1 (0 boxes), OCR fallback on p2 (text + boxes) |
| 8 | `SpeechRecognize` (Vosk EN, run after Tesseract in same JVM) | **PASS** — 12 timed words (`word`, `start`, `end`, `conf`), zero DLL collision |
| 9 | `OnnxQaExtract` on unstructured prose | **PASS** — `"Barcelona"`, exact UTF-16 span `[41, 50)`, `score = 23.125` |
| 10 | `OnnxNliJudge` & `StructuredThenNliRoutine` | **PASS** — entailment `SUPPORTED`, contradiction `CONTRADICTED` |

---

## 4. Quantitative Efficiency Comparison (Before vs. After Architectural Repair)

### 4.1. Root Bottlenecks Identified at Baseline (`7b663cc`)
1. **Per-query ONNX reload & 118 MB SHA-256 re-hashing (`~1,530 ms`/call):** Calling `new OnnxTextEncoder(...)` inside each query masked the ~3 ms vector scan. Fixed by extracting atomic `OnnxTextEncode` (`AutoCloseable`, lazy-opened), caching file SHA-256 by `(path, size, mtime)`, and supporting warm instance reuse + shared-Operation constructors on Routines.
2. **Redundant $O(N^2)$ tokenization in `SimilarityGraphCluster` (`1,008.20 ms` at `N = 400`):** Fixed by extracting atomic `LexicalScoreMatrix` and `EditDistanceScoreMatrix` (`TextScoreMatrix` family) that pre-normalize/pre-tokenize once in $O(M + N)$ with symmetric self-matrix mirroring.
3. **Synchronous Jackson JSON serialization/deserialization on computational threads:** Made `PreparedLexicalRank` slower than cold `LexicalRank` at `N <= 500`, slowed `BaselineDeviation` to `9.80 ms`, and bloated 1,000 × 384-dim vectors to `4.55 MB`. Fixed by replacing Jackson in `ComputationalStateStore` with durable atomic binary (`.bin`) writes and an `mtime+size`-validated in-memory read cache (protected by per-path `ReentrantReadWriteLock`, keeping zero coupling to `Core`).

### 4.2. Measured Before vs. After Latency & Artifact Size

| Workload | Baseline (`7b663cc`) | Post-Repair & Audit | Speedup / Reduction |
|---|---:|---:|---:|
| Warm `PreparedVectorRankRoutine` query (E5 ONNX, `N = 50`) | `1,561.2 ms` | **`6.00 ms`** | **260x faster** |
| 1,000 × 384-dim durable `ComputationalStateStore.save()` | `49.0 ms` (`.json`) | **`13.6 ms`** (atomic `.bin`) | **3.6x faster** |
| 1,000 × 384-dim persisted artifact size | `4,659.1 KB` (`.json`) | **`1,591.6 KB`** (`.bin`) | **2.9x smaller** |
| 1,000 × 384-dim `rankWithVector` scan | `43.55 ms` | **`3.33 ms`** | **13.1x faster** |
| `SimilarityGraphClusterRoutine` (`N = 400`) | `1,008.20 ms` | **`26.12 ms`** | **38.6x faster** |
| `PreparedLexicalRank` (`N = 100`) | `4.61 ms` (vs. cold `3.08 ms`) | **`0.85 ms`** (vs. cold `3.33 ms`) | **5.4x faster** |
| `PreparedLexicalRank` (`N = 500`) | `7.92 ms` (vs. cold `4.89 ms`) | **`1.44 ms`** (vs. cold `4.65 ms`) | **5.5x faster** |
| `PreparedLexicalRank` (`N = 1,000`) | `9.51 ms` (vs. cold `10.15 ms`) | **`2.83 ms`** (vs. cold `8.93 ms`) | **3.4x faster** |
| `BaselineDeviation` (10k baseline) | `9.80 ms` | **`0.64 ms`** | **15.3x faster** |
| `FittedNaiveBayesClassify` (`N = 1,000`) | `2.43 ms` | **`0.72 ms`** | **3.4x faster** |
| `VectorKMeansCluster` (`N = 1,000 × 384`, `k = 5`) | `222.4 ms` | **`130.3 ms`** | **1.71x faster** |
| `ExactGroup` (`N = 400`) | `1.83 ms` | `1.74 ms` | Equivalent (`O(N)`) |
| `WeightedMatch` (`100 × 100`, 10k edges) | `52.20 ms` | `46.70 ms` | Equivalent |
| `LineDiff` (1,000 lines, 5% modified) | `4.87 ms` | `5.06 ms` | Equivalent |
