# Investigation 5 — Configuration, Information and Resources

**Basis:** `STAGE-1.md`, `documentation/PRODUCT.md`, `.agents/pm-peer/stage1/DECISIONS.md`, `.agents/DRIFT.md`, `documentation/design/CALLABLES-TECHNICAL.md`, `documentation/design/APPLICATION-TECHNICAL.md`, `documentation/design/TECHNOLOGY.md` (§11), `documentation/design/operations/*.md`, `.agents/worker/technical-feasibility/resources/REPORT.md` (#19), `.agents/worker/operation-design/windows-proof/REPORT.md` (#38), and `.agents/orchestrator/dashboard-design/BRIEF.md` on `plan/stage1-dashboard-design` (`47a852f093f0cea571968c95320cd4f1925065c2`).

This document defines the strict boundary and taxonomy for Stage 1 configuration, runtime information, resources, retained data, and invocation inputs; specifies owner access, editing, validation, and activation timing without introducing a universal datastore; traces retained-result reuse across executions; and lists exact IPC contracts requiring reconciliation with `APPLICATION-TECHNICAL.md`.

---

## 1. Strict Boundary and Taxonomy

escorIA explicitly rejects a universal information store, global data schema, or mandatory database (`APPLICATION-TECHNICAL.md:77`, `TECHNOLOGY.md:245`, `DRIFT.md:14`). Data and controls fall into six strictly separated categories:

| Category | Ownership & Persistence | Mutability in Dashboard | Activation Timing |
|---|---|---|---|
| **(a) Application & core lifecycle settings** | Core-owned runtime & `%LOCALAPPDATA%\escorIA` layout; launcher/descriptor/logs | Viewable; lifecycle actions (attach, stop, restart, reload); bounded log/IPC inspection settings | Core restart (process/JVM/IPC) or explicit reload (Routine classloader) |
| **(b) Family preferences** | Core-owned persisted map (`preferences.json` in app-data) | Owner selects preferred `operationId` (built-in or compiled Routine) per concrete family | Immediate on next `OperationLookup.preferred()` / invocation |
| **(c) Per-implementation configurations & policies** | Core-owned per-implementation JSON settings in app-data | Structured typed forms per implementation; validated before atomic write | On config reload (idle adapter re-arm) or core restart |
| **(d) Resource availability & runtime information** | Ephemeral core/OS runtime state & static baseline reference measurements | Read-only (plus on-demand OS observation calls via `computer.system.observe` / `processes.list`) | Live / on-query |
| **(e) Owner-editable retained data & operational files** | Ordinary files in app-data (`computer-applications.json`, stopwords, Routine sources) or owner-chosen `Path`s | Structured editors (apps/stopwords), code editor (Routine authoring), or explicit save/file operations | Immediate on next call (operational files/retained files) or on reload/restart (Routine activation) |
| **(f) Invocation-time inputs** | Ephemeral per-call `arguments.input` JSON (or in-process Java record) | Per-invocation input form / Routine code; never saved as global app config | Single invocation only |

---

### (a) Application and Core Lifecycle Settings

1. **Per-user application data directory (`APPLICATION-TECHNICAL.md:25,91`, `CALLABLES-TECHNICAL.md:111`):**
   - **Location:** `%LOCALAPPDATA%\escorIA` on Windows (OS user-specific app-data directory on other platforms).
   - **OS protection:** Owner-only filesystem ACLs (`AclFileAttributeView` on Windows; `0600`/owner-only on POSIX).
   - **Core-managed contents inside app-data:**
     - `core.lock` — exclusive `FileLock` preventing duplicate resident cores (`APPLICATION-TECHNICAL.md:23`).
     - Endpoint descriptor — atomically written file containing protocol version, loopback address (`127.0.0.1`), ephemeral TCP port, `sessionId`, and per-session `secret`; deleted on clean core exit (`APPLICATION-TECHNICAL.md:23-24`).
     - `routines/<routineId>/definition.json` + `routines/<routineId>/execute.body` — persisted Routine declaration metadata and verbatim `execute` body (`CALLABLES-TECHNICAL.md:111`), plus compiled `.java`/`.class` artifacts.
     - Observation logs — `java.util.logging` JSON-lines files (e.g., `observations.jsonl`) (`APPLICATION-TECHNICAL.md:89`).
     - Preferences, per-implementation settings, and operational files listed in categories (b), (c), and (e).
   - **Note:** `%LOCALAPPDATA%\escorIA` is determined at core startup; changing its location is a launcher/environment concern, not a live runtime setting.

2. **Resident core attach, stop, and restart (`APPLICATION-TECHNICAL.md:18-27`):**
   - **Two independent JVMs:** Resident Core (`jpackage` launcher) and JavaFX Dashboard (`jpackage` launcher). Closing the dashboard window terminates only the dashboard JVM; in-memory executions and pending interactions continue in the core.
   - **Attachment sequence on dashboard start:**
     1. Read descriptor; if present, connect to `127.0.0.1:<port>` and send `hello` (protocol version + `secret`).
     2. Compatible live core answers → attach to active `sessionId` and query `execution.list`, `interaction.pending`, `operation.list`, and `resources.status`.
     3. Live core rejects handshake (e.g., protocol version mismatch) → **surface actionable attachment error and offer owner-controlled stop/restart**; never silently auto-kill or launch a second core (`APPLICATION-TECHNICAL.md:21`).
     4. No endpoint answers and `core.lock` is free → launch packaged core launcher as an independent process, wait for descriptor, and connect. If lock is held without a reachable endpoint, wait briefly then report error with owner-controlled stop/restart (`APPLICATION-TECHNICAL.md:22`).
   - **Stop and restart semantics (`APPLICATION-TECHNICAL.md:27,73`, `text-transformation.md:98`, `semantic-selection.md:74`):**
     - Clean core stop tears down any owned external child (`llama-server`), closes native inference/tokenizer handles (E5 `OrtSession` / `HuggingFaceTokenizer`), deletes the endpoint descriptor, and releases `core.lock`.
     - Interrupted in-memory executions and pending `interactionId` handles are **lost on core termination and are NOT automatically resumed** on restart. Only saved Routine definitions, settings, retained files, and JUL observation logs survive.
     - Therefore, dashboard-initiated stop/restart must first warn the owner if active executions or pending interactions exist (via `core.status`) and require explicit confirmation before stopping.

3. **Routine activation lifecycle (`CALLABLES-TECHNICAL.md:121`, `APPLICATION-TECHNICAL.md:61`, `STAGE-1.md:12`):**
   - Saving a Routine (`routine.save`) writes source only; it does **not** automatically compile/activate or replace an active callable definition.
   - Stage 1 requires one supported mechanism to apply saved edits: explicit **core reload** (compiling saved sources with `jdk.compiler` and loading into a fresh child `URLClassLoader` with the application classloader as parent) and/or **core restart**.

4. **Logging & IPC inspection visibility (`APPLICATION-TECHNICAL.md:89-91`, `files-documents.md:129`, `learning-structural.md:178`):**
   - Core records every `Operation.call` boundary (direct and nested) via `java.util.logging` JSON-lines logs in `%LOCALAPPDATA%\escorIA`.
   - Core-side observation keeps full Java values in-process, while IPC inspection (`execution.inspect`) and log serialization enforce payload/raster bounds (`ipcInspectionMaxPayloadBytes`, `ipcInspectionMaxImagePixels`) and **must explicitly label oversized text, bytes, collections, or downscaled image previews as partial/bounded** — never silently truncating the Java outcome or pretending a partial preview is a full reusable artifact.
   - Application-level visibility in the dashboard includes: log directory path, current log file size(s), and inspection payload/preview limits. (No remote telemetry, semantic side-effect analyzer, or automatic background log-retention/deletion daemon is introduced.)

---

### (b) Family Preferences

`OperationLookup.preferred(Class<F> contract)` resolves the owner's saved implementation preference among compatible available implementations of a concrete family interface, or selects the sole compatible implementation if only one is available (`CALLABLES-TECHNICAL.md:23,82`).

- **Strict lookup rules (`CALLABLES-TECHNICAL.md:74,82,85`):**
  - Only concrete reifiable family interfaces extending `OperationCall<I, O>` are valid (`getTypeParameters().length == 0`; raw generic tokens like `Compare.class` are rejected).
  - If multiple implementations are eligible and no preference is saved, selection **must fail** rather than inventing a heuristic ranking.
  - Missing, removed, or disabled preferred IDs fail at lookup; runtime failures throw; **neither silently falls back** to another implementation.
  - Compiled and loaded owner Routines declaring `implements <Family>` become eligible alongside built-ins.

- **Complete Stage 1 Family Preference Registry (10 families):**

| Family Interface | Contract (`I -> O`) | Built-in Implementations | Default Behavior Without Preference |
|---|---|---|---|
| `IdentifyLineEdits` | `TextVersions -> TextEdits` | `text.line-edits.myers` | Sole built-in resolves automatically unless an owner Routine also implements it |
| `RetrieveText` | `RetrievalRequest -> RetrievedResult` | `retrieve.lexical`, `retrieve.e5` *(optional)* | Sole available (`retrieve.lexical`) resolves if E5 disabled; requires choice if both available |
| `RankText` | `SelectionRequest -> RankedResult` | `rank.lexical`, `rank.e5` *(optional)* | Sole available (`rank.lexical`) resolves if E5 disabled; requires choice if both available |
| `ChooseText` | `SelectionRequest -> ChoiceResult` | `choose.alias`, `choose.ranked.lexical`, `choose.ranked.e5` *(optional)* | Requires explicit preference whenever >=2 compatible choosers are available |
| `ExtractEvidence` | `EvidenceRequest -> EvidenceResult` | `text.extract.literal`, `text.extract.qwen` *(optional)* | Sole available (`text.extract.literal`) resolves if Qwen disabled; requires choice if both available |
| `SummarizeText` | `SummaryRequest -> SummaryResult` | `text.summarize.extractive`, `text.summarize.qwen` *(optional)* | Sole available (`text.summarize.extractive`) resolves if Qwen disabled; requires choice if both available |
| `ReformulateText` | `ReformulationRequest -> ReformulationResult` | `text.reformulate.qwen` *(optional)* | Sole available when Qwen enabled; unavailable when Qwen disabled (`text.reformulate.lines` is standalone) |
| `ClassifyExamples` | `ClassifyExamplesRequest -> Classification` | `classify.examples.nearest`, `classify.examples.nb` | Two built-ins always available → **requires explicit owner preference** for `preferred(ClassifyExamples.class)` |
| `RecognizeImageText` | `OcrInput -> OcrResult` | `recognition.ocr.tesseract` | Sole built-in resolves when configured/available |
| `TranscribeSpeech` | `TranscribeInput -> Transcript` | `recognition.speech.vosk` | Sole built-in resolves when configured/available |

All other 45 built-in Operations (17 family-conforming + 45 standalone = 62 total; e.g., `files.*`, `documents.*`, `computer.*`, `owner.*`, `compare.*`, `represent.*`, `retrieve.prepared.*`, `choose.criterion.qwen`, `judge.*`, `text.extract.regex`, `text.reformulate.lines`, `classify.nb.fit`, `classify.nb.fitted`, `estimate.*`, `match.*`, `allocate.feasible.search`) are **standalone** and have no family preference.

---

### (c) Per-Implementation Configurations and Operational Policies

Each configurable built-in implementation owns its typed settings under `%LOCALAPPDATA%\escorIA` (`settings/*.json` or sectioned settings file), read and validated by the core (`semantic-selection.md:78,113`, `text-transformation.md:102`, `learning-structural.md:176`, `recognition.md:58,80`).

| Implementation / Subsystem | Setting / Policy Key | Type & Constraints | Initial Value | Source Contract |
|---|---|---|---|---|
| **`choose.ranked.lexical`** *(policy)* | `expectedMeasure` | String; must equal `"lexical-relevance-jaccard-v1"` | `"lexical-relevance-jaccard-v1"` | `semantic-selection.md:110,113` |
| | `minimum` | Finite `double` in `(0.0, 1.0]` | **None** *(unconfigured until owner sets; no universal default)* | `semantic-selection.md:113` |
| | `lead` | Positive finite `double`, `0.0 < lead <= 1.0` | **None** *(unconfigured until owner sets)* | `semantic-selection.md:113` |
| **`choose.ranked.e5`** *(policy)* | `expectedMeasure` | String; must equal active `"e5-qp-cosine:<profile>"` | Tied to active E5 profile *(none until E5 enabled)* | `semantic-selection.md:111,113` |
| | `minimum` | Finite `double` in `[-1.0, 1.0]` | **None** *(must not reuse lexical cutoff)* | `semantic-selection.md:111,113` |
| | `lead` | Positive finite `double`, `0.0 < lead <= 2.0` | **None** | `semantic-selection.md:113` |
| **`classify.examples.nearest`** *(policy)* | `minimum` | Finite `double` in `[0.0, 1.0]` | `0.0` *(uncalibrated experimental default; tie tolerance `1e-12` fixed)* | `learning-structural.md:43,176` |
| | `margin` | Finite `double` in `[0.0, 1.0]` | `0.0` | `learning-structural.md:43,176` |
| **`classify.examples.nb`** *(policy)* | `minLogLead` | Finite `double >= 0.0` | `0.0` *(uncalibrated; tie tolerance `1e-9` fixed; shared NB classify helper)* | `learning-structural.md:55,57,176` |
| **`estimate.*`** (`BigDecimal` ceilings) | `maxPrecision` | Integer `> 0` | `1024` | `learning-structural.md:91,176` |
| | `maxAbsoluteScale` | Integer `>= 0` | `1024` | `learning-structural.md:91,176` |
| **`match.weighted`** (graph limits) | `maxVertices` | Integer `> 0` | `512` *(total left + right vertices)* | `learning-structural.md:124,176` |
| | `maxEdges` | Integer `>= 0` | `16384` | `learning-structural.md:124,176` |
| **`allocate.feasible.search`** *(upper ceilings)* | `maxItems` | Integer `> 0` | `256` | `learning-structural.md:156,176` |
| | `maxDestinations` | Integer `> 0` | `128` | `learning-structural.md:156,176` |
| | `maxEligibilityEdges` | Integer `>= 0` | `32768` | `learning-structural.md:156,176` |
| | `maxNodesCeiling` | Long `> 0` | `1000000` *(caps per-call `maxNodes`)* | `learning-structural.md:156` |
| | `maxMillisCeiling` | Long `> 0` | `10000` *(caps per-call `maxMillis`)* | `learning-structural.md:156` |
| **E5 ONNX encoder** (`compare.e5`, `represent.e5`, `retrieve.e5`, `rank.e5`, `choose.ranked.e5`) | `enabled` | Boolean | `false` *(optional)* | `semantic-selection.md:69,78` |
| | `modelDirectory` | Absolute `Path` containing `model_quantized.onnx` + `tokenizer.json` + config | `null` *(pinned `Xenova/multilingual-e5-small` rev `761b726`)* | `semantic-selection.md:69,73,78` |
| | `intraOpThreads` | Integer `> 0` | `2` *(inter-op `1`, sequential, no idle spinning)* | `semantic-selection.md:75,78` |
| **llama.cpp / Qwen adapter** (`text.*.qwen`, `choose.criterion.qwen`, `judge.support.qwen`) | `enabled` | Boolean | `false` *(optional)* | `text-transformation.md:98,102` |
| | `executablePath` | Absolute `Path` to `llama-server` executable | `null` | `text-transformation.md:98,102` |
| | `modelPath` | Absolute `Path` to GGUF model (`Qwen3-0.6B-Q8_0.gguf`) | `null` | `text-transformation.md:96,98` |
| | `port` | Integer `1..65535` (loopback `127.0.0.1`) | Configured free port (e.g., `0` or explicit free local port) | `text-transformation.md:98` |
| | `ctxSize` | Integer `> 0` (`--ctx-size`) | `4096` | `text-transformation.md:98` |
| | `threads` | Integer `> 0` (`--threads`) | `4` | `text-transformation.md:98` |
| | `maxTokens` | Integer `> 0` (`max_tokens`) | `512` | `text-transformation.md:100` |
| | `startupDeadlineSeconds` | Integer `> 0` | `60` | `text-transformation.md:100` |
| | `queueDeadlineSeconds` | Integer `> 0` | `120` | `text-transformation.md:100` |
| | `requestDeadlineSeconds` | Integer `> 0` | `120` | `text-transformation.md:100` |
| | `modelPromptText` | Optional `String` (`null` when absent) | `null` | `text-transformation.md:102` |
| **Tess4J OCR** (`recognition.ocr.tesseract`) | `traineddataDirectory` | Absolute `Path` containing `.traineddata` files | `null` *(or bundled/configured path)* | `recognition.md:45,58` |
| | `languageMappings` | `Map<String, String>` (BCP 47 tag → filename) | `{"en":"eng.traineddata","es":"spa.traineddata","ca":"cat.traineddata"}` | `recognition.md:45,58` |
| | `maxAllowedPixels` | Long `> 0` | `20000000` *(effective cap = `min(request.maxPixels, maxAllowedPixels)`)* | `recognition.md:58` |
| | `maxConcurrentCalls` | Integer `> 0` | `1` *(interruptible permit)* | `recognition.md:58` |
| **Vosk Speech** (`recognition.speech.vosk`) | `languageModelMappings` | `Map<String, Path>` (BCP 47 tag → model dir) | `{"en":"<dir>/vosk-model-small-en-us-0.15","es":"...es-0.42","ca":"...ca-0.4"}` | `recognition.md:62-68,80` |
| | `maxRecordingDurationSeconds` | Integer `> 0` | `3600` *(1 active transcription permit fixed)* | `recognition.md:80` |

*(Fixed adapter invariants such as `--host 127.0.0.1`, `-ngl 0`, `--parallel 1`, `--no-context-shift`, `enable_thinking=false`, `temperature=0`, random per-session `llama-server` API key, E5 512-token cap, and Vosk 16 kHz / 0.1 s tolerance are implementation contracts, not editable settings.)*

---

### (d) Resource Availability and Runtime Information

Read-only runtime status reported by the core or observed on demand:

1. **Core session & execution state (`APPLICATION-TECHNICAL.md:20,52-57`):**
   - Connection state (attached, incompatible protocol, starting, disconnected), `sessionId`, `protocolVersion`, loopback port, core start timestamp / uptime, `%LOCALAPPDATA%\escorIA` path, log directory path.
   - Live counts: active executions, pending `interaction.pending` questions, and per-Routine saved-vs-active match status & diagnostics (`routine.get`).

2. **Backend & optional implementation availability (`CALLABLES-TECHNICAL.md:85`, `operations/*.md`):**
   - For every optional or resource-dependent implementation (`*.e5`, `*.qwen`, `choose.ranked.*`, `recognition.ocr.tesseract`, `recognition.speech.vosk`, Windows-only `computer.apps.*`), distinguish explicitly between:
     - `READY` (enabled, artifacts/binaries/policy verified; plus lazy runtime state: `UNLOADED`, `LOADED_IDLE`, `ACTIVE_BUSY`, or `PROCESS_RUNNING` with child PID for `llama-server`),
     - `DISABLED` (explicitly disabled in settings),
     - `UNCONFIGURED` (e.g., `choose.ranked.lexical` or `choose.ranked.e5` missing required explicit `minimum`/`lead` policy),
     - `MISSING_ARTIFACT` (model directory/GGUF/`llama-server`/`.traineddata`/Vosk model directory or native DLL missing, or E5 SHA-256 mismatch),
     - `INVALID_CONFIG` (settings failed validation),
     - `UNSUPPORTED_OS` (e.g., Windows Shell discovery on non-Windows).
   - **Rule:** Baseline JDK Operations remain usable regardless of missing optional backends (`PRODUCT.md:7`, `semantic-selection.md:78`). Unavailable optional Operations never silently fall back to baseline implementations.

3. **On-demand OS, disk, screen, and process diagnostics (`computer-interaction.md:112-133,187`):**
   - Supplied by invoking `computer.system.observe` (OS name/version/arch, `availableProcessors`, `totalMemoryBytes`, `freeMemoryBytes`, requested `VolumeObservation` total/usable bytes, optional `ScreenInfo` geometry & `scaleX`/`scaleY`) and `computer.processes.list` (`ProcessSnapshot`).
   - Core JVM heap counters (`MemoryMXBean`: heap used/committed/max, non-heap used) exposed via `core.status` / `resources.status`.
   - **Boundary:** `computer.system.observe` is invoked on demand when the owner opens/refreshes diagnostics — do not introduce a continuous background system-polling daemon (`computer-interaction.md:187`).

4. **Empirical baseline memory & runtime footprints (`#19` and `#38` reference data):**
   - Surfacing reference footprints alongside backend enablement toggles helps owners on modest/CPU-only machines (`PRODUCT.md:29`) understand concurrent memory impact. **Label strictly as single-host Windows 10 (i7-8750H, 24 GiB) reference measurements, NOT hardware minimums or guarantees:**

| Component / Workload | Disk Asset Size | Observed Peak Working Set (MiB) | Observed Private Bytes (MiB) | Observed Timing / Notes | Source |
|---|---:|---:|---:|---|---|
| Resident core (idle) | — | 45.5–45.6 | 481.7–482.7 | 5.1 MiB Java heap used; 0.00% CPU (0% delta while waiting on owner reply) | `#19` |
| JavaFX dashboard + companion (idle) | — | 158.4–159.1 | 577.0–577.1 | 49.6–49.7 MiB Java heap used; 4.03–6.85% CPU; combined Core+FX ~204–205 MiB WS | `#19` |
| Routine compile/load (`jdk.compiler`) | — | 99.6–114.7 | 494.4–509.9 | 597–680 ms window (1.23–1.61 CPU-s for 3 attempts); settles ~93.2–93.7 MiB WS | `#19` |
| Tess4J OCR (`tessdata_fast` 4.1.0) | ~4–15 MB/lang | 154 (JVM) | 516 (JVM) | Warm PDF/OCR repeat ~86 ms (cold first ~989 ms; 12.8 s first process) | `#38` |
| Vosk Speech (3 small models) | 39–42 MB each | 241 (JVM) | 1,039 (JVM) | Upstream notes ~300 MB runtime RAM per loaded small model; 1 permit enforced | `#38`, `recognition.md:70` |
| E5-small quantized ONNX (`1` / `2` threads) | 118 MB + tokenizer | 708 / 704 (JVM) | 961 / 1,077 (JVM) | Init 2.54 s / 2.41 s; 100 short passages 646 / 561 ms; prepared scan 0.55 ms | `#38` |
| llama.cpp CPU + `Qwen3-0.6B-Q8_0.gguf` | 639 MB (`gguf`) | 134 (JVM) + 1,237 (`llama-server`) | 500 (JVM) + 706 (`llama-server`) | Server ready in 940 ms; 1.21–2.52 s per response; separate child process | `#38` |

---

### (e) Owner-Editable Retained Data and Operational Files

1. **Configured applications (`computer-applications.json` in `%LOCALAPPDATA%\escorIA`, `computer-interaction.md:46-52`):**
   - JSON array of `{"id", "name", "executable", "arguments", "workingDirectory"}`.
   - Missing file = empty source. Invalid individual entries are surfaced without discarding valid entries (`incompleteSources`).
2. **Extractive summarizer stopword lists (`text-transformation.md:65`):**
   - Optional per-language files under `%LOCALAPPDATA%\escorIA\stopwords\` keyed by BCP 47 tag (e.g., `en.txt`, `es.txt`, `ca.txt` — one UTF-8 token/line). Absent list = no stopwords applied.
3. **Saved Routine sources (`routines/<id>/definition.json` + `routines/<id>/execute.body`, `CALLABLES-TECHNICAL.md:111`):**
   - Persisted verbatim in app-data. **Note:** Routine authoring (Investigation 6) owns the Java method-body editor and signature/diagnostics UX; Investigation 5 classifies these files as owner-editable app-data definitions distinct from compiled `.java`/`.class` artifacts and ordinary retained outputs.
4. **JUL observation logs (`observations.jsonl`, `APPLICATION-TECHNICAL.md:89-91`):**
   - Locally retained structured call records under `%LOCALAPPDATA%\escorIA`. Inspectable via `execution.list`/`execution.inspect` (and readable on disk by the OS owner); survives dashboard close and core restart. Not manually edited as configuration.
5. **Retained execution outputs and owner files (`APPLICATION-TECHNICAL.md:77`, `operations/*.md`):**
   - Stored in owner-chosen `Path`s (or an owner-selected working folder, e.g., `%LOCALAPPDATA%\escorIA\retained\` or user Documents), using producer/consumer formats:
     - `NbModel` JSON (`classify.nb.fit` → `classify.nb.fitted`)
     - `MeanState` JSON (`estimate.mean.update` → `estimate.mean.prepared`)
     - `SparseText` / `PreparedCandidate<SparseText>` & `DenseText` / `PreparedCandidate<DenseText>` JSON/JSONL (`represent.*` → `retrieve.prepared.*`)
     - `LabeledText` example JSON/JSONL datasets (`classify.examples.*`, `classify.nb.fit`)
     - Retained `DocumentPart`, `EvidenceResult`, `OcrResult`, `Transcript` text/JSON snapshots (with caller-retained `Path`, page, and `textSha256`)
     - Saved PNG/JPEG images (`BufferedImage` written via `ImageIO.write` or `files.write-bytes`).

---

### (f) Invocation-Time Inputs

Per-call request fields passed in `operation.invoke` (`arguments.input`) or constructed in Java inside a Routine. Never persisted as application-wide defaults:

- **Bounds & resource budgets:** `maxDepth`, `maxEntries` (`files.discover`); `maxBytes` (`files.read-*`); `maxChars` (`documents.text`, `text.summarize.*`, `text.reformulate.qwen`); `maxPixels` (`documents.render-pdf-page`, `computer.image.read`, `computer.screen.capture`, `recognition.ocr.tesseract`); `maxMatches` (`text.extract.*`); `limit` (`retrieve.*`); `timeoutMillis`, `maxBytesPerStream` (`computer.program.run`); `maxNodes`, `maxMillis` (`allocate.feasible.search`); `maxDurationSeconds` (`recognition.speech.vosk`).
  - *Direct-invocation convenience defaults* defined in Operation specs (e.g., `ProgramRequest`: `UTF-8`, `60000` ms, `1048576` bytes; `maxPixels`: `20_000_000`; `AllocationRequest`: `100_000` nodes, `1_000` ms) are form-prefill aids only.
  - Where a category (c) ceiling also exists (OCR `maxAllowedPixels`, Vosk `maxRecordingDurationSeconds`, Allocation `maxNodesCeiling`/`maxMillisCeiling`), the core enforces `min` or rejects over-ceiling inputs before work starts.
- **Per-call formats, modes, and selectors:** `charset`, `collision`, `format` (`PLAIN_TEXT`/`PDF`/`DOCX`), `pageNumber`, `dpi`, `layout` (`OcrLayout`), `languageTags`/`languageTag`, `role` (`E5Role`), `form` (`LineForm`), `mode`/`ignoreCase` (`TextCriterion`), `includeScreens`/`volumes`.
- **Call data payloads:** paths, URIs, text/candidates/evidence/examples/values, `NbModel`, `MeanState`, `screenIndex`/`x`/`y`/`width`/`height`, `prompt`/`alternatives`.

---

## 2. Access, Editing, Validation, and Activation Semantics

| Category | Inspection in Dashboard | Editing Mechanism | Validation & Failure Handling | Exact Activation Timing |
|---|---|---|---|---|
| **(a) App & core lifecycle** | Header/status panel & System/Settings view showing `sessionId`, protocol version, `%LOCALAPPDATA%\escorIA`, log path, active counts, reload status | Lifecycle buttons (**Stop Core**, **Restart Core**, **Reload Routines & Config**); bounded log/IPC cap numeric fields | Handshake checks version + `secret`; stop checks active executions/pending interactions and asks confirmation before interrupting; invalid IPC caps rejected with field error | **Core attach/stop/restart:** process boundary; **Reload:** fresh `URLClassLoader` for new lookups (in-flight calls finish on bound instances); **App-data path/JVM args:** core restart only |
| **(b) Family preferences** | Preferences table listing all 10 concrete families, currently eligible implementations (including compiled Routines), availability status, and selected `operationId` (or "Unset — choice required") | Dropdown/radio selector per family (plus "Clear preference" when allowed) | `preferences.set` verifies concrete family interface (no raw generics) and that `operationId` implements that family; warns if selected implementation is currently disabled/unavailable | **Immediate on next `OperationLookup.preferred()` call or invocation**; saved atomically to `preferences.json`; does not alter already-running calls |
| **(c) Per-impl configs & policies** | Dedicated Configuration sections grouped by implementation/subsystem; shows stored values, validation state, and whether core reload/restart is needed to apply | Typed controls: numeric fields (`minimum`/`lead`/`margin`/`minLogLead`, `BigDecimal`/graph/allocation ceilings, threads, port, deadlines), directory/file pickers (`Path`), enable toggles, language-to-file/model key-value tables, optional prompt text area | Validated on core before atomic save: finite bounds (`(0,1]`, `[-1,1]`, `[0,1]`, `>=0`), exact `expectedMeasure` match, positive integers/longs, absolute existing paths, E5 SHA-256 verification when enabling, port `1..65535`, valid BCP 47 keys. Invalid input returns field errors and preserves last valid file | **Classifier/chooser/limits:** applied immediately on save+reload (`config.reload`) for subsequent calls. **E5 / Qwen:** if `UNLOADED`/`STOPPED`, applies on reload for next call; if `LOADED_IDLE`/`PROCESS_RUNNING`, `config.reload` closes idle `OrtSession` / stops idle `llama-server` so next call re-initializes; if `ACTIVE_BUSY`, returns `DEFERRED_BUSY` (apply when idle or restart core). **OCR/Vosk:** applies on reload when permit free (native DLL/PATH or `OMP_THREAD_LIMIT` changes require core restart) |
| **(d) Resource availability & runtime info** | Resource & Availability view: optional-backend readiness badges (`READY`/`DISABLED`/`UNCONFIGURED`/`MISSING_ARTIFACT`/`INVALID_CONFIG`), child-process/model load state, `#19`/`#38` reference table, and on-demand **"Observe System & Disk"** action (`computer.system.observe`, `processes.list`) | Strictly read-only (links directly to the relevant section in (c) when `UNCONFIGURED`/`MISSING_ARTIFACT`/`DISABLED`) | On-demand OS checks report per-volume/screen problems without failing whole observation | Live on `resources.status` / on-demand `computer.system.observe` |
| **(e) Retained data & operational files** | **Apps:** structured list of `computer-applications.json` entries + `incompleteSources` warnings.<br>**Stopwords:** language tag list + token preview.<br>**JUL logs:** read-only `execution.list`/`execution.inspect`.<br>**Routines:** Routine editor (Investigation 6).<br>**Retained outputs:** file picker / directory view via `files.discover` | **Apps:** structured add/edit/remove table (ID, name, executable picker, args list, working dir picker).<br>**Stopwords:** per-language plain-text/token list editor or import.<br>**Retained outputs:** saved by Routines or **Save Result to File** action; browsed by `Path` | **`computer-applications.json`:** unique nonblank `id`/`name`, absolute existing regular executable, literal string args, optional existing dir; invalid entries flagged without dropping valid ones.<br>**Stopwords:** valid BCP 47 tag, strict UTF-8.<br>**Retained files:** consumer validates schema/profile/hash on read | **`computer-applications.json`:** immediate on next `computer.apps.discover` / `launch`.<br>**Stopwords:** immediate on next `text.summarize.extractive` call (or reload).<br>**Retained files:** read on each execution.<br>**Routines:** saved immediately; active after compile+reload/restart |
| **(f) Invocation-time inputs** | Operation invocation form generated from `operation.list` descriptor metadata | Typed per-field inputs (`Path` picker, integer/long/decimal inputs, enum dropdown, JSON/list builders) with form-level initial convenience defaults | Client pre-checks shape/required fields; core converts & validates `arguments.input` before creating/starting execution; rejects over-ceiling requests cleanly | **Single invocation only** (passed in `operation.invoke`, never persisted as global settings) |

---

## 3. Retained Result Reuse Across Executions (`STAGE-1.md:14`)

Because there is **no universal artifact registry or automatic cross-execution state** (`APPLICATION-TECHNICAL.md:77`, `CALLABLES-TECHNICAL.md:133`), retaining and reusing a result across separate executions (including across dashboard detach/reconnect and core restarts) relies on **explicit named files (`Path`)** in producer/consumer formats:

### End-to-End Flow

1. **Execution 1 — Produce and Retain:**
   - **Inside a Routine:** The Routine computes a value (e.g., `NbModel` from `classify.nb.fit`, `MeanState` from `estimate.mean.update`, `List<PreparedCandidate<DenseText>>` from `represent.e5`, `BufferedImage` from `computer.screen.capture`, or `DocumentTextResult`/`EvidenceResult` with `SourceRef` + `textSha256`) and explicitly writes it to an owner-chosen `Path` using `files.write-text`, `files.write-bytes`, `ImageIO.write`, or NIO atomic write, optionally calling `reportEffect(...)` and returning the `Path`.
   - **From a direct dashboard call (`operation.invoke`):**
     - For untruncated JSON-serializable outcomes (`NbModel`, `MeanState`, `DenseText`, `SparseText`, `EvidenceResult`, etc.), the dashboard offers a **"Save Result to File..."** action (selecting a `Path` via file chooser and writing the complete JSON via `execution.exportResult` or local UTF-8 write).
     - **Critical boundary rule (`files-documents.md:129`, `learning-structural.md:178`):** If an outcome was a live `BufferedImage` or exceeded IPC inspection limits (so `execution.inspect` only holds a bounded/downscaled partial preview), the dashboard **must disable "Save Complete Result"** on that truncated preview and clearly indicate that full retention of oversized payloads/rasters requires saving in-core during Execution 1 (via a Routine or `execution.exportResult` while the live result is still retained in core memory, never from a partial preview).

2. **Naming, Discovering, and Inspecting Retained Artifacts:**
   - The owner gives the file a meaningful `Path` (e.g., `%LOCALAPPDATA%\escorIA\retained\invoices-nb.json`, `C:\Work\baseline-mean.json`, `C:\Work\corpus-e5.jsonl`, `C:\Work\page2.png`).
   - Dashboard file pickers (optionally defaulting to `%LOCALAPPDATA%\escorIA\retained\` or last-used directory) and `files.discover`/`files.properties`/`files.read-text` let the owner inspect saved files without a proprietary catalog database.

3. **Execution 2 — Reference and Reuse:**
   - **Inside a Routine:** Execution 2 accepts the `Path` (or reads a configured/known `Path`), calls `files.read-text` (or `computer.image.read`), parses the typed record (`NbModel`, `MeanState`, `DenseText`, etc.), and passes it into `classify.nb.fitted`, `estimate.mean.prepared`, `estimate.mean.update`, `retrieve.prepared.e5`, `retrieve.prepared.lexical`, or `recognition.ocr.tesseract`.
   - **From a direct dashboard invocation (`operation.invoke`):**
     - **Path-taking Operations** (`recognition.ocr.tesseract` via `imagePath`, `recognition.speech.vosk` via `recording`, `documents.text`, `computer.image.read`): owner selects the saved `Path` directly.
     - **Value-taking Operations** (`classify.nb.fitted` taking `NbModel`, `estimate.mean.prepared`/`update` taking `MeanState`, `retrieve.prepared.*` taking `PreparedCandidate` lists): the structured input form provides **"Load JSON from file..."** (reads an owner-selected `.json` file into the input record) and **"Populate from recent execution..."** (available only when the earlier execution's result in `execution.inspect` is untruncated).
   - **Contract-level validation on reuse:** The consuming Operation validates profile/integrity on entry (`nb-multinomial-lexical-v1` for `NbModel`; `e5-small:<model-sha256>:<tokenizer-sha256>:masked-mean-l2-v1` and `QUERY`/`PASSAGE` roles for `DenseText`; non-negative count/sum consistency and `BigDecimal` ceilings for `MeanState`). Notably, `retrieve.prepared.e5` and `classify.nb.fitted` execute purely in Java even when the E5 encoder is disabled or raw examples are absent (`semantic-selection.md:100`, `learning-structural.md:59`).

---

## 4. Reconciliation Items with `APPLICATION-TECHNICAL.md`

`APPLICATION-TECHNICAL.md` currently specifies `hello`, `operation.list`, `operation.invoke`, `routine.get`, `routine.save`, `execution.list`, `execution.inspect`, `interaction.pending`, `interaction.reply`, and advisory events `execution.changed` and `interaction.requested`. All new methods below use the existing NDJSON envelopes (`request` / `response` / `event`) and must be reconciled with `APPLICATION-TECHNICAL.md`:

### 4.1 Core Lifecycle & Reload

1. **`core.status` (Req/Resp)**
   - **Params:** `{}`
   - **Result:** `{ "sessionId": "<string>", "protocolVersion": "<string>", "startedAt": "<ISO-8601>", "appDataDir": "<path>", "logDirectory": "<path>", "activeExecutions": <int>, "pendingInteractions": <int>, "reloadPending": <boolean>, "jvm": { "heapUsedBytes": <long>, "heapCommittedBytes": <long>, "heapMaxBytes": <long>, "nonHeapUsedBytes": <long>, "availableProcessors": <int> } }`
2. **`core.shutdown` (Req/Resp — proved in `#19 core-ipc`, reconcile into `APPLICATION-TECHNICAL.md`)**
   - **Params:** `{ "confirmInterruptActive": <boolean> }` (default `false`)
   - **Behavior:** If `activeExecutions > 0 || pendingInteractions > 0` and `confirmInterruptActive == false`, reject with error `{"code":"ACTIVE_WORK_PRESENT","message":"..."}` (returning counts) so dashboard prompts owner before confirming. On confirmed shutdown: terminate owned `llama-server` child, close E5 `OrtSession`/tokenizer, remove descriptor, release `core.lock`, acknowledge `{ "stopping": true }`, and exit core JVM.
   - **Incompatible-core edge case (`APPLICATION-TECHNICAL.md:21`):** When a live core rejects `hello` due to a protocol version mismatch, `core.shutdown` over the incompatible protocol cannot be assumed to work. Reconcile either (a) adding `pid` to the core endpoint descriptor for owner-confirmed OS termination *only* after handshake rejection, or (b) guaranteeing a minimal version-agnostic `core.shutdown` handshake path.
3. **`core.reload` (Req/Resp — satisfies `CALLABLES-TECHNICAL.md:121` & `learning-structural.md:176`)**
   - **Params:** `{ "reloadRoutines": <boolean>, "reloadConfig": <boolean> }`
   - **Behavior:**
     - If `reloadRoutines`: compiles saved Routines with `jdk.compiler`, loads valid classes into a fresh child `URLClassLoader`, updates callable registry, returns per-Routine activation status & compiler diagnostics (invalid edits remain uncallable without failing the IPC request).
     - If `reloadConfig`: re-reads and validates settings files; updates pure-Java policies/ceilings; closes idle E5 `OrtSession` / stops idle `llama-server` child if their settings changed (returns `DEFERRED_BUSY` for any backend currently executing/holding a permit).
   - **Result:** `{ "routines": [ { "routineId": "<string>", "activated": <boolean>, "diagnostics": [...] } ], "config": { "applied": [<section>], "deferredBusy": [<section>], "restartRequired": [<section>] } }`

### 4.2 Family Preferences

4. **`preferences.get` (Req/Resp)**
   - **Params:** `{}`
   - **Result:** `{ "families": [ { "familyInterface": "<FQCN>", "simpleName": "<string>", "preferredOperationId": "<string|null>", "requiresChoice": <boolean>, "implementations": [ { "operationId": "<string>", "available": <boolean>, "isRoutine": <boolean>, "unavailableReason": "<string|null>" } ] } ] }`
5. **`preferences.set` (Req/Resp)**
   - **Params:** `{ "familyInterface": "<FQCN>", "preferredOperationId": "<string|null>" }` (`null` clears preference)
   - **Behavior:** Rejects unknown or raw-generic family interfaces and incompatible `operationId`s (`VALIDATION_ERROR`). Atomically writes `%LOCALAPPDATA%\escorIA\preferences.json`; applies immediately to subsequent `preferred()` lookups.
6. **`operation.invoke` reconciliation (`APPLICATION-TECHNICAL.md:54`)**
   - Confirm exact parameter field when invoking by family preference vs explicit `operationId`: e.g., allow `operationId` (explicit) OR `familyInterface` (resolved via `preferred(Family.class)` at invocation start, returning the resolved `implementationId` alongside `executionId`), rather than an ambiguous optional field.

### 4.3 Per-Implementation Configurations & Policies

7. **`config.get` (Req/Resp)**
   - **Params:** `{ "section": "<optional string|null>" }` (`null` = all sections)
   - **Sections:** `"choose.ranked.lexical"`, `"choose.ranked.e5"`, `"classify.examples.nearest"`, `"classify.examples.nb"`, `"arithmetic.bigdecimal"`, `"match.weighted"`, `"allocate.feasible.search"`, `"encoder.e5"`, `"generator.qwen"`, `"recognition.ocr.tesseract"`, `"recognition.speech.vosk"`, `"logging"`.
   - **Result:** Map of `section -> { "stored": { ... }, "active": { ... }, "configured": <boolean>, "pendingReload": <boolean>, "restartRequired": <boolean> }` using the exact typed fields from Section 1(c) and Section 1(a)(4).
8. **`config.update` (Req/Resp)**
   - **Params:** `{ "section": "<string>", "values": { ... }, "applyMode": "VALIDATE_ONLY" | "SAVE_AND_RELOAD" | "SAVE_ONLY" }`
   - **Behavior:** Validates every field against contract bounds (rejecting with `VALIDATION_ERROR` and field-level messages without altering disk state). When saving, atomically replaces the section file in `%LOCALAPPDATA%\escorIA`. If `SAVE_AND_RELOAD`, applies as defined in Section 2 and returns `{ "saved": <boolean>, "activationStatus": "APPLIED_IMMEDIATELY" | "APPLIED_ON_RELOAD" | "DEFERRED_BUSY" | "RESTART_REQUIRED", "validationErrors": [...] }`.

### 4.4 Resource & Backend Availability Reporting

9. **`resources.status` (Req/Resp)**
   - **Params:** `{}`
   - **Result:**
     - `core`: same summary as `core.status`
     - `optionalImplementations`: array of `{ "operationId": "<string>", "familyInterface": "<string|null>", "availability": "READY" | "DISABLED" | "UNCONFIGURED" | "MISSING_ARTIFACT" | "INVALID_CONFIG" | "UNSUPPORTED_OS", "runtimeState": "UNLOADED" | "LOADED_IDLE" | "ACTIVE_BUSY" | "PROCESS_RUNNING" | "UNAVAILABLE", "details": { ... } }` (covering `*.e5`, `*.qwen`, `choose.ranked.*`, `recognition.ocr.tesseract`, `recognition.speech.vosk`, `computer.apps.*`)
     - *(OS volumes, physical memory, processes, and screen geometry remain on-demand via `operation.invoke` of `computer.system.observe` and `computer.processes.list`.)*
10. **`operation.list` alignment (`APPLICATION-TECHNICAL.md:53`)**
    - Reconcile whether `operation.list` strictly returns currently callable Operations (`available == true`) while `resources.status` exposes disabled/unconfigured optional built-ins, OR accepts an optional `{ "includeUnavailable": <boolean> }` parameter. Default callable-only preserves `CALLABLES-TECHNICAL.md:78` and prevents non-callable Routines from appearing in callable discovery.

### 4.5 Owner-Editable Operational Files & Retained Result Export

11. **`appdata.apps.get` / `appdata.apps.save` (Req/Resp)**
    - Manages `%LOCALAPPDATA%\escorIA\computer-applications.json` directly as configuration without polluting `execution.list` / `observations.jsonl`.
    - `appdata.apps.get` returns `{ "entries": [...], "incompleteEntries": [ { "index": <int>, "reason": "<string>", "raw": { ... } } ], "fileExists": <boolean> }`.
    - `appdata.apps.save` validates each `{id, name, executable, arguments, workingDirectory}` entry (unique nonblank `id`/`name`, absolute existing regular `executable`, literal `arguments`, optional existing absolute `workingDirectory`) and atomically writes `computer-applications.json`.
12. **`appdata.stopwords.list` / `appdata.stopwords.get` / `appdata.stopwords.save` (Req/Resp)**
    - Manages `%LOCALAPPDATA%\escorIA\stopwords\` files by BCP 47 `languageTag` (`text-transformation.md:65`) without polluting execution history.
    - `list` returns `{ "languages": ["en", ...] }`; `get` takes `{ "languageTag": "..." }` and returns `{ "languageTag": "...", "words": [...] }`; `save` validates BCP 47 tag + UTF-8 nonblank tokens and atomically replaces the language file (or deletes on empty/clear if requested).
13. **`execution.exportResult` (Req/Resp — optional core helper for direct-call retained reuse)**
    - **Params:** `{ "executionId": "<string>", "callId": "<optional string, default root>", "destinationPath": "<absolute path>", "collision": "FAIL_IF_EXISTS" | "REPLACE" }`
    - **Behavior:** Writes the full in-memory core result of that completed call (JSON for JSON-serializable records, PNG for `BufferedImage`) to `destinationPath` using atomic/collision-checked NIO write, **only if the full un-truncated result is still retained in the live core session**. If the execution was evicted or occurred in a prior core session where only bounded log records remain, fails explicitly with `RESULT_NOT_RETAINED_IN_FULL` rather than writing a truncated preview.
14. **Advisory event (optional):**
    - `config.changed` / `resources.changed` `{ "sections": [...], "reloadPending": <boolean> }` so multiple attached frontends refresh configuration/availability views cleanly (still never required for reconnect consistency).
