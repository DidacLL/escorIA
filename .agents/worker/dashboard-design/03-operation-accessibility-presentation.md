# Investigation 3: Operation Accessibility and Presentation

**Scope & Basis:** Isolated investigation for the Stage 1 dashboard design Plan (`plan/stage1-dashboard-design`), derived strictly from accepted contracts and Operation specifications: `STAGE-1.md`, `documentation/PRODUCT.md`, `.agents/pm-peer/stage1/DECISIONS.md`, `.agents/DRIFT.md`, `documentation/design/CALLABLES-TECHNICAL.md`, `documentation/design/APPLICATION-TECHNICAL.md`, `documentation/design/INITIAL-REPERTOIRE.md`, `documentation/design/operations/README.md`, and the six Operation domain designs (`files-documents.md`, `computer-interaction.md`, `semantic-selection.md`, `text-transformation.md`, `learning-structural.md`, `recognition.md`).

**Design Boundaries:**
- No bespoke per-Operation UIs (`PRODUCT.md`, `DECISIONS.md`).
- No universal semantic data system, object handle registry, or unified result envelope (`CALLABLES-TECHNICAL.md`, `APPLICATION-TECHNICAL.md`, `DRIFT.md`).
- Shared IPC, registration, and observation contracts remain owned by `CALLABLES-TECHNICAL.md` and `APPLICATION-TECHNICAL.md`; additions identified here are surfaced explicitly as **reconciliation proposals** (§6).

---

## 1. Discovery, Meaningful Names & Capability Selection

### 1.1 Dual Callable Population: 62 Built-ins + Active Owner Routines

Across the six domain designs, the initial Stage 1 repertoire defines **62 built-in Operations**:
- **Files and documents** (`files-documents.md`): 11 Operations (10 standalone, 1 implementing `IdentifyLineEdits`).
- **Computer and owner interaction** (`computer-interaction.md`): 13 Operations (12 built-in `Operation`s + 1 built-in `Routine` `owner.choose`; all standalone).
- **Semantic selection** (`semantic-selection.md`): 18 Operations (11 standalone, 7 across `RetrieveText`, `RankText`, `ChooseText`).
- **Text transformation** (`text-transformation.md`): 7 Operations (2 standalone, 5 across `ExtractEvidence`, `SummarizeText`, `ReformulateText`).
- **Learning and structural computation** (`learning-structural.md`): 11 Operations (9 standalone, 2 implementing `ClassifyExamples`).
- **Recognition** (`recognition.md`): 2 Operations (both optional, implementing `RecognizeImageText` and `TranscribeSpeech`).

In total: **10 concrete family interfaces** cover **17 Operations**, and **45 Operations** are standalone. In addition, owner-authored **active Routines** (`Routine<I, O>`) are registered under their stable `routineId` (not their generated class name) and appear in `operation.list` alongside built-ins (`CALLABLES-TECHNICAL.md`, `APPLICATION-TECHNICAL.md`). Uncompiled or failed-compile saved Routines remain accessible through `routine.get` / `routine.save` and are **never** listed as callable in `operation.list`.

### 1.2 Meaningful Presentation, Grouping & Filtering

Stable programmatic IDs (e.g., `files.discover`, `text.summarize.extractive`, or generated `routineId`) are unambiguous for `OperationLookup` and IPC, but are insufficient on their own for low-friction owner access (`PRODUCT.md`, `DECISIONS.md`). Discovery needs structured metadata on each descriptor:

1. **Meaningful name (`displayName`) & concise purpose (`description`):**
   - Built-ins supply owner-understandable names and single-sentence functional descriptions (e.g., `files.discover` → *"Discover Files and Folders"*; `choose.criterion.qwen` → *"Choose Alternative by Prose Criterion (Qwen)"*).
   - Owner Routines source `displayName` and `description` from their `definition.json` declaration metadata (defaulting cleanly to `routineId` if omitted).
2. **Origin & functional grouping (`kind`, `domain`, `family`):**
   - **Kind filter:** `All`, `Built-in`, `Routine` (active callable Routines).
   - **Domain group (built-ins) / Family filter:** Group built-ins into the six domain capabilities (`Files & Documents`, `Computer & Owner Interaction`, `Semantic Selection`, `Text Transformation`, `Learning & Structural`, `Recognition`) and expose `Family` views for the 10 concrete family interfaces (including owner Routines that `implements Family`).
   - **Search / filter:** Substring match across `displayName`, `id`, `description`, `family.simpleName`, and input/output type names.
   - **Pinned / Preferred for Welcome View (`STAGE-1.md`):** Note that `STAGE-1.md` uses *"preferred functionality"* for owner-pinned quick-access Operations/Routines on the welcome view, whereas `CALLABLES-TECHNICAL.md` uses `preferred(Family.class)` for per-family implementation selection. The dashboard must keep these distinct: **Welcome Favorites / Pinned Callables** (dashboard-level quick access across any Operation or Routine) vs. **Family Implementation Preference** (core-level `OperationLookup.preferred(Family.class)` binding).
3. **Caveats & Operational Warnings (`warnings`):**
   - Surface important contract boundaries directly in the Operation header/details before invocation: e.g., E5 512-token rejection limit (`semantic-selection.md`), Qwen non-determinism / no provenance / context limit (`text-transformation.md`), `judge.text-condition` catastrophic regex backtracking caveat (`semantic-selection.md`), `owner.ask` interactive pause behavior (`computer-interaction.md`), and side-effectful Operations that invoke `reportEffect` (`files.write-*`, `files.copy`, `files.move`, `computer.apps.launch`, `computer.file.open`, `computer.uri.open`, `computer.program.run`, `computer.clipboard.write`).

### 1.3 Family Contracts, Preference Resolution & Optional-Implementation Readiness

1. **Ten Concrete Family Contracts (`CALLABLES-TECHNICAL.md`):**

| Family Interface | Input → Output | Built-in Members ( + compatible Routines) |
|---|---|---|
| `IdentifyLineEdits` | `TextVersions → TextEdits` | `text.line-edits.myers` |
| `RetrieveText` | `RetrievalRequest → RetrievedResult` | `retrieve.lexical`, `retrieve.e5` *(opt)* |
| `RankText` | `SelectionRequest → RankedResult` | `rank.lexical`, `rank.e5` *(opt)* |
| `ChooseText` | `SelectionRequest → ChoiceResult` | `choose.alias`, `choose.ranked.lexical`, `choose.ranked.e5` *(opt)* |
| `ExtractEvidence` | `EvidenceRequest → EvidenceResult` | `text.extract.literal`, `text.extract.qwen` *(opt)* |
| `SummarizeText` | `SummaryRequest → SummaryResult` | `text.summarize.extractive`, `text.summarize.qwen` *(opt)* |
| `ReformulateText` | `ReformulationRequest → ReformulationResult` | `text.reformulate.qwen` *(opt)* |
| `ClassifyExamples` | `ClassifyExamplesRequest → Classification` | `classify.examples.nearest`, `classify.examples.nb` |
| `RecognizeImageText` | `OcrInput → OcrResult` | `recognition.ocr.tesseract` *(opt)* |
| `TranscribeSpeech` | `TranscribeInput → Transcript` | `recognition.speech.vosk` *(opt)* |

2. **Preference Resolution Visibility (`preferred(Family.class)`):**
   Per `CALLABLES-TECHNICAL.md:82`, `preferred(Family.class)` resolves the owner's saved choice among compatible available implementations, or the sole compatible implementation if only one is available. If **multiple** eligible implementations are available and no valid preference is saved, selection **must fail** rather than inventing an implicit ranking. The dashboard discovery view should display each family's live resolution state:
   - `RESOLVED_PREFERENCE`: Saved preference points to an available implementation (badge: *"Preferred: `<id>`"*).
   - `SOLE_AVAILABLE`: Only one compatible implementation is currently available (badge: *"Auto-selected (sole available): `<id>`"*).
   - `AMBIGUOUS_NO_PREFERENCE`: Multiple implementations are available (e.g., `choose.alias` and `choose.ranked.lexical`, or `classify.examples.nearest` and `classify.examples.nb`), none saved as preferred. Dashboard warns *"Select a specific implementation or set a family preference"* and offers a one-click *"Set as family preference"* control.
   - `PREFERRED_UNAVAILABLE`: Saved preference points to an implementation that is currently disabled, missing resources, or uncompiled. Fails cleanly at lookup until changed or restored.
   - `NO_AVAILABLE_IMPLEMENTATIONS`: E.g., `ReformulateText`, `RecognizeImageText`, or `TranscribeSpeech` when Qwen / Tesseract / Vosk are disabled or unconfigured.

3. **Optional-Implementation Readiness & Partial Platform Availability:**
   Across the 62 Operations, **11 Operations** depend on optional native runtimes/models or editable policies:
   - **E5 ONNX (`Xenova/multilingual-e5-small` + ONNX Runtime + DJL tokenizers):** `compare.e5`, `represent.e5`, `retrieve.e5`, `rank.e5`, `choose.ranked.e5` *(note: `retrieve.prepared.e5` does **not** require the E5 model/native runtime, `semantic-selection.md:100`)*.
   - **Qwen / `llama.cpp` (`Qwen3-0.6B-Q8_0.gguf` + `llama-server`):** `choose.criterion.qwen`, `judge.support.qwen`, `text.extract.qwen`, `text.summarize.qwen`, `text.reformulate.qwen`.
   - **Tesseract (`Tess4J` + `tessdata_fast`):** `recognition.ocr.tesseract` (per-language readiness: `en`, `es`, `ca`).
   - **Vosk (`vosk` 0.3.45 + small language models):** `recognition.speech.vosk` (per-language readiness: `en`, `es`, `ca`).
   - **Ranked chooser policies (`choose.ranked.lexical`, `choose.ranked.e5`):** Require configured policy (`minimum`, `lead`, expected measure/profile) (`semantic-selection.md:113`).
   - **OS-specific source (`computer.apps.discover`, `computer.apps.launch`):** `windows-shell` source is Windows-only; `configured-executable` works cross-platform (`computer-interaction.md:52`).

   Per `recognition.md:80`, `semantic-selection.md:78`, and `text-transformation.md:102`, missing or disabled optional resources must exclude those implementations from callable/preference resolution (`invocable = false`), never silently falling back to another algorithm. At the same time, per `PRODUCT.md:21,29`, the owner must understand *why* an optional capability is absent rather than seeing an unexplained blank gap. Therefore, `operation.list` should list both `callable: true` Operations and `availability != AVAILABLE` optional Operations with explicit status (`DISABLED`, `MISSING_RESOURCE`, `MISSING_POLICY`, `PLATFORM_UNSUPPORTED`), human-readable `unavailableReason`, and `supportedLanguages` (for OCR/Vosk), rendered dimmed/non-invocable in discovery with a link/hint to Configuration.

---

## 2. Concrete Input Argument Representation & Validation

### 2.1 Complete Input Type & Shape Catalog (62 Operations + Routines)

Every `operation.invoke` call carries `arguments: {"input": <JSON value>}` (`APPLICATION-TECHNICAL.md:63`). Below is the exhaustive catalog of every actual input shape across all 62 Operations, plus arbitrary Routine signatures.

#### A. Unit & Standalone Scalar Inputs (Non-Object JSON at `arguments.input`)

| Java Input Type `I` | JSON Wire Shape | Operations Using Directly | UI Control & Validation |
|---|---|---|---|
| `NoInput()` | `{}` (empty JSON object) | `computer.apps.discover`, `computer.clipboard.read`, `computer.processes.list` | Zero-field summary card (*"No input required"*); immediate Invoke button. |
| `Path` | JSON string (absolute local path on core OS, incl. UNC) | `files.properties`, `computer.file.open` | Single-line path input + local File/Directory Picker helper + absoluteness/syntax pre-check. |
| `URI` | JSON string (valid absolute URI with scheme) | `computer.uri.open` | Single-line URI field + scheme presence & `URI.create` syntax check. |
| `String` | JSON string (preserves empty `""`, newlines, Unicode) | `computer.clipboard.write` | Multiline text area (with character/UTF-16 length indicator); allows empty string. |
| Routine scalars (`int`, `long`, `double`, `boolean`, `BigDecimal`, `Instant`, `Duration`, `Enum`, `byte[]`) | JSON number / boolean / decimal string / ISO-8601 string / enum name / Base64 string | Arbitrary owner Routines | Same scalar field controls described in §2.2. |

#### B. All Leaf Field Types Inside Records & Collections

| Java Type | JSON Representation | Occurrences Across 62 Operations | Control & Validation Rules |
|---|---|---|---|
| `String` (general / multiline) | JSON string | `WriteTextInput.text`, `TextInput.text`, `EncodeTextRequest.text`, `TextPart.text`, `LineFormatRequest.text`, `ReformulationRequest.text`, `JudgeRequest.evidence`, `EvidenceClaim.evidence`, `LabeledText.text`, `ClassifyExamplesRequest.text`, `ClassifyNbRequest.text`, `OwnerQuestion.prompt`, `OwnerChoiceRequest.prompt` | Single-line or expandable multiline text area; explicit nonblank validation where required (e.g., `query`, `prompt`, `criterion`, `claim`, `id`, `sourceId`, `label`, `TextCandidate.text`, `LabeledText.text`) vs empty-allowed (`WriteTextInput.text`, `SummaryRequest.focus`, `JudgeRequest.evidence`, `Classify*Request.text`). |
| `String` (structured tokens: charset, BCP 47 tag, regex, SHA-256) | JSON string | `ReadTextInput.charset`, `WriteTextInput.charset`, `DocumentTextInput.charset`, `ProgramRequest.charset`, `SummaryRequest.languageTag`, `ReformulationRequest.languageTag`, `TranscribeInput.languageTag`, `OcrInput.languageTags`, `PatternExtractionRequest.regex`, `TextCriterion.expression`, `SparseText.textSha256`, `DenseText.textSha256` | Text field with domain hints: common charset quick-picks (`UTF-8`, `ISO-8859-1`, `US-ASCII`), supported BCP 47 language selector/hints from `operation.list` metadata (`en`, `es`, `ca`), regex syntax preview check, 64-char hex validation for SHA-256. |
| `Path` | JSON string (absolute local path) | `DiscoverFilesInput.root`, `ReadTextInput.path`, `ReadBytesInput.path`, `WriteTextInput.path`, `WriteBytesInput.path`, `TransferFileInput.source`/`destination`, `DocumentTextInput.path`, `RenderPdfPageInput.path`, `ProgramRequest.executable`/`workingDirectory`, `ImageRequest.path`, `SystemRequest.volumes[]`, `TranscribeInput.recording`, `OcrInput` direct `imagePath` | Text field + OS file/folder chooser button (configured as Open File, Save/Destination Path, or Directory per descriptor hint); validate nonblank and absolute path format (no implicit relative-path resolution). |
| `boolean` | JSON boolean | `JudgeRequest.criterion.ignoreCase`, `SystemRequest.includeScreens` | Checkbox / toggle switch. |
| `int` / `long` | Lossless JSON integer number (no float coercion) | `maxDepth` (`>=1`), `maxEntries` (`>=1`), `maxBytes` (`>0`), `maxChars` (`>0`), `pageNumber` (`>=1`), `dpi` (`>0`), `maxPixels` (`>0`), `captureGroup` (`>=0`), `limit` (`>=0`), `timeoutMillis` (`>0`), `maxBytesPerStream` (`>0`), `screenIndex` (`>=0`), `x`/`y`, `width`/`height` (`>0`), `weight` (`1..1,000,000`), `demand` (`>0`), `capacity` (`>=0`), `maxNodes` (`>0`), `maxMillis` (`>0`), `maxDurationSeconds` (`>0`), `MeanState.count` (`>=0`), `NbLabel.documentCount` (`>0`) | Integer spinner/text field; strict integer parsing (reject decimals/NaN/overflow), inline min/max validation. |
| `BigDecimal` | **Plain decimal JSON string** (`"12.5"`, `"-0.01"`), never JSON float/double | `Observations.values[]`, `UpdateMeanRequest.added[]`, `MeanState.sum` | Decimal string input; validate plain decimal syntax (`BigDecimal` parseable, no `Infinity`/`NaN`, precision & absolute scale within configured limits initially 1024). Serialized as JSON string, never JSON number. |
| `float[]` | JSON array of finite numbers | `DenseText.values` (384-dim L2-normalized vector) | JSON array editor / paste / retained-output binder (not 384 separate text boxes by default; displays summary `[384 floats, norm ≈ 1.0]` with expandable JSON view). |
| `Enum` | Exact enum constant name string | `Collision` (`FAIL_IF_EXISTS`, `REPLACE`), `DocumentFormat` (`PLAIN_TEXT`, `PDF`, `DOCX`), `E5Role` (`QUERY`, `PASSAGE`), `TextCriterionMode` (`CONTAINS_LITERAL`, `CONTAINS_REGEX`, `MATCHES_REGEX`), `LineForm` (`BULLETS`, `NUMBERED`, `PARAGRAPH`), `OcrLayout` (`AUTO`, `SINGLE_BLOCK`, `SPARSE_TEXT`) | Dropdown (`ComboBox`) populated exclusively with declared enum constants. |
| `Optional<T>` / nullable field | JSON `null` when absent, else inner value | `ProgramRequest.workingDirectory` (`Optional<Path>`), `ProgramRequest.stdin` (`Optional<String>`), `DocumentTextInput.charset` (`String`, null unless `PLAIN_TEXT`) | Explicit **Present / Absent (`null`)** toggle checkbox paired with the inner `T` control. Distinguishes absent `null` from empty string `""` (critical for `stdin`!). |
| `byte[]` | RFC 4648 standard Base64 JSON string | `WriteBytesInput.bytes` (and arbitrary Routines) | Dual input: **"Load from local file"** button (reads file bytes → Base64, showing byte size + bounded preview) OR Base64 text field with strict RFC 4648 Base64 validation. |
| `BufferedImage` (in-process) vs Direct JSON | Direct JSON path wrapper (`imagePath`) or `UNSUPPORTED` | `recognition.ocr.tesseract` (`OcrInput` in-process → `{"imagePath": Path, "languageTags": [...], "layout": ..., "maxPixels": ...}` in direct JSON) | Uses `directInputType` descriptor from `operation.list` so `recognition.ocr.tesseract` renders an `imagePath` file picker/path field. If an owner Routine declares raw `BufferedImage` without a direct JSON converter, UI disables direct form invocation and explains the type boundary (`APPLICATION-TECHNICAL.md:63`). |

#### C. Collection, Map, Nested & Generic Parameterized Record Inputs

1. **Ordered Scalar Lists (`List<String>`, `List<Path>`, `List<BigDecimal>`):**
   - `TextVersions` (`before`, `after`), `ProgramRequest.arguments`, `OwnerChoiceRequest.alternatives`, `SystemRequest.volumes`, `OcrInput.languageTags`, `WeightedMatchRequest.leftIds`/`rightIds`, `AllocationItem.eligibleDestinations`, `SparseText.terms`.
   - Control: Ordered repeatable list with **Add / Remove / Move Up / Move Down** (preserving exact order and duplicates where valid, e.g. `alternatives`, `before`/`after`) + **"Bulk paste lines"** helper (splits pasted text by lines for `List<String>` or lines/commas for `List<BigDecimal>`).
2. **Structured Record Lists (`List<R>`):**
   - `List<TextCandidate>` (`SelectionRequest`, `RetrievalRequest`, `CriterionChoiceRequest`)
   - `List<TextPart>` (`PatternExtractionRequest`, `EvidenceRequest`, `SummaryRequest`)
   - `List<LabeledText>` (`ClassifyExamplesRequest`, `FitNbRequest`)
   - `List<KeyedItem>` (`MatchKeysRequest`)
   - `List<PairEvidence>` (`WeightedMatchRequest`)
   - `List<AllocationItem>`, `List<AllocationDestination>` (`AllocationRequest`)
   - `List<NbLabel>` (`NbModel`)
   - `List<PreparedCandidate<SparseText>>` (`SparseRetrievalRequest`)
   - `List<PreparedCandidate<DenseText>>` (`DenseRetrievalRequest`)
   - Control: Expandable item cards / compact editable table rendered recursively from the element `TypeDescriptor`, with Add / Remove / Reorder and a per-list **JSON Import/Edit** dialog for larger collections.
3. **Maps (`Map<String, Long>`):**
   - `NbLabel.termCounts` (used inside `NbModel` for `classify.nb.fitted`).
   - Control: Editable 2-column key-value table (`String` term key, positive `long` count) with duplicate-key rejection.
4. **Nested & Generic Parameterized Records:**
   - Nested records: `JudgeRequest.criterion` (`TextCriterion`), `UpdateMeanRequest.previous` (`MeanState`), `ClassifyNbRequest.model` (`NbModel`), `SparseRetrievalRequest.query` (`SparseText`), `DenseRetrievalRequest.query` (`DenseText`). Rendered as nested collapsible fieldsets.
   - Generic parameterized records: `PreparedCandidate<SparseText>` and `PreparedCandidate<DenseText>` require full `java.lang.reflect.ParameterizedType` metadata in `operation.list` (never raw `PreparedCandidate`, per `CALLABLES-TECHNICAL.md:74,83`) so the form factory knows the `representation` field type is `SparseText` or `DenseText`.

#### D. Documented Direct-Call Defaults & Cross-Field Rules

The descriptor metadata surfaces concrete defaults from the domain specs so the owner does not have to guess boilerplate fields:
- `ProgramRequest`: `arguments = []`, `workingDirectory = null`, `stdin = null`, `charset = "UTF-8"`, `timeoutMillis = 60000`, `maxBytesPerStream = 1048576`.
- `ImageRequest` / `ScreenRegion` / `OcrInput` (direct): `maxPixels = 20000000`, `OcrInput.layout = "AUTO"`.
- `SystemRequest`: `volumes = []`, `includeScreens = false` (matches direct `{}` default).
- `AllocationRequest`: `maxNodes = 100000`, `maxMillis = 1000`.
- `ReadTextInput` / `WriteTextInput`: `charset = "UTF-8"` (editable), `WriteTextInput.collision = "FAIL_IF_EXISTS"`.
- `RenderPdfPageInput`: `dpi = 200` (editable, e.g. `150`/`200`/`300`).
- **Cross-field constraint example:** `DocumentTextInput`: when `format == PLAIN_TEXT`, `charset` is required (non-null, default `"UTF-8"`); when `format == PDF` or `DOCX`, `charset` must be `null` (the UI automatically disables/sets `charset` to absent `null` when `PDF`/`DOCX` is selected, while still validating against the descriptor constraint).

### 2.2 Reusable Descriptor-Driven Input Controls, Validation & Retained-Value Binding

Every Operation/Routine invocation form is constructed by a single **Type-Driven Input Form Builder** with three synchronized/accessible entry modes on the same payload:
1. **Structured Form Mode:** Recursively built from `directInputType` (or `inputType`) + `directInputDefaults`.
2. **Raw JSON Mode:** Plain JSON editor for `arguments.input` (invaluable for pasting large `AllocationRequest`, `NbModel`, `DenseText`, or `PreparedCandidate` lists), with live syntax check and bidirectional sync/validation against the descriptor.
3. **Explicit Retained-Value Binding (No Universal Store):**
   - **Load from JSON file:** Reads an owner-chosen JSON file (e.g., saved `NbModel`, `MeanState`, `DenseText` collection, `application-catalog.json` or `LabeledText` JSON/JSONL) into the form or a specific nested field (such as `ClassifyNbRequest.model` or `UpdateMeanRequest.previous`).
   - **Bind from recent execution output:** Offers a picker over recent `execution.inspect` outputs matching the target Java type (or a specific sub-field like `Path` from `files.discover`, `ApplicationRef` from `computer.apps.discover`, `MeanState` from `estimate.mean.update`, `NbModel` from `classify.nb.fit`, `DenseText` from `represent.e5`, or `String` text from `documents.text`/`recognition.*`). This copies the **observed JSON value** into the current invocation form—preserving `APPLICATION-TECHNICAL.md`'s rule that retained data is explicit JSON/files, not an automatic object-handle store.

**Validation Lifecycle:**
- **Pre-submit (client-side):** Type parsing (lossless `int`/`long`, plain decimal `BigDecimal`, RFC 4648 Base64, enum membership), required/nonblank checks, numeric bounds (`min`/`max`), cross-field checks (e.g. `DocumentTextInput.charset`). Invalid fields show inline error messages and prevent sending doomed IPC requests.
- **Pre-execution (core-side, `CALLABLES-TECHNICAL.md:127`, `APPLICATION-TECHNICAL.md:63`):** The core validates JSON-to-Java conversion and runtime domain constraints (absolute path syntax, regex compilation, duplicate IDs, configured ceilings, model profile validation) **before** starting execution. Errors return `{ok: false, error: {code, message, fieldPath?}}`, leaving the owner's form inputs intact for immediate correction.

---

## 3. Implementation & Family Selection on Invocation

To mirror `OperationLookup`'s two Java invocation patterns (`require(id, ...)` and `preferred(Family.class)`), the dashboard and IPC boundary support two explicit invocation modes:

1. **Explicit Operation ID Invocation (Built-in or Routine):**
   - Owner selects a specific built-in Operation (e.g., `text.summarize.extractive`, `choose.ranked.lexical`, `files.discover`) or active Routine (`routineId`).
   - Request sends `{"operationId": "<id>", "arguments": {"input": ...}}`.
   - The owner sees the exact `operationId`, its declared Java `I -> O` types, and (if a family member) which family contract it implements.
2. **Family Preference Invocation (`preferred(Family.class)`):**
   - When the owner selects a **Family** entry (e.g., `SummarizeText`, `ChooseText`, `ClassifyExamples`), the dashboard displays:
     - **Resolution preview** from `operation.list` family metadata: e.g., *"Resolves via preference to `text.summarize.extractive`"* or *"Sole available: `text.line-edits.myers`"* or *"Unresolved: multiple implementations available (`choose.alias`, `choose.ranked.lexical`) and no preference saved"*.
     - A selector allowing the owner to either **Use Family Preference** or **Override with Specific Implementation** (`choose.alias`, etc.) for that run.
   - When **Use Family Preference** is chosen, the dashboard submits `{"family": "<familyInterfaceFqn>", "usePreferred": true, "arguments": {"input": ...}}` (see §6 reconciliation proposal) so the **core** performs authoritative `preferred(Family.class)` resolution at invocation time—eliminating TOCTOU races if preferences or reload state changed since `operation.list` was fetched—and fails cleanly if ambiguous or unavailable (`CALLABLES-TECHNICAL.md:82`).
3. **Verifying Which Implementation Will Run / Actually Ran:**
   - **Pre-run:** Shown in the invocation header (explicit ID or live preference preview).
   - **Post-run (`operation.invoke` response & `execution.inspect`):** The core records and returns both the requested target (`operationId` or `family` preference) and the authoritative resolved `operationId` / `implementationId` on the root call and on every nested `callId` inside a Routine (`CALLABLES-TECHNICAL.md:129`, `APPLICATION-TECHNICAL.md:85`). Thus, when a Routine calls `operations().preferred(ChooseText.class)` internally, the nested call tree shows `ChooseText -> choose.alias` (the actual implementation that executed).

---

## 4. Concrete Output / Result Presentation

### 4.1 Complete Output Type Catalog (62 Operations + Routines)

Every call inspection record separates: **(1) Invocation Identity & Timing** (`operationId`, `implementationId`, `elapsedNanos`, status), **(2) Returned Outcome or Thrown Failure**, **(3) Reported Effects** (`reportEffect` strings), and **(4) Entry Input Snapshot & Deliberate Routine Logs**. Below is the concrete presentation mapping for every output type in the repertoire:

#### A. Scalar & Enum Outputs

| Java Output Type `O` | Operations | Concrete Result Presentation |
|---|---|---|
| `String` | `files.read-text`, `owner.ask` | Exact monospace/plain text viewer preserving newlines & whitespace, showing UTF-16 char count + copy button; explicitly labeled **PARTIAL** if truncated by IPC/log limits. |
| `Path` | `files.write-text`, `files.write-bytes`, `files.copy`, `files.move` | Path chip with copy action + quick-invoke shortcuts (`files.properties`, `computer.file.open`), visually separated from `reportEffect` mutation details. |
| `byte[]` | `files.read-bytes` | Total byte count + Base64 preview + bounded hex/UTF-8 read-only inspector (explicitly labeled **PARTIAL** when over IPC byte cap). |
| `EvidenceVerdict` | `judge.support.qwen` | Semantic badge (`SUPPORTED` / `CONTRADICTED` / `UNDETERMINED`) + reminder that verdict reflects model assessment of supplied text. |

#### B. Files & Documents Outputs

| Java Output Type `O` | Operations | Concrete Result Presentation |
|---|---|---|
| `FileInfo` | `files.properties` | Key-value card: `path`, `kind` badge (`REGULAR_FILE`/`DIRECTORY`/`SYMBOLIC_LINK`/`OTHER`), `sizeBytes` (exact bytes + formatted KB/MB, or `"N/A (non-regular)"` when `null`), `lastModified`, `lastAccess`, `creationTime` (ISO-8601). |
| `DiscoverFilesResult` | `files.discover` | Summary counts (`entries`, `problems`) + explicit warning banner if `limitReached == true` (*"Stopped at entry cap; additional entries may exist"*) + sortable `FileInfo` table + collapsible `FileProblem` table (`path`, `message`). |
| `DocumentTextResult` | `documents.text` | Part navigator listing each `DocumentPart(SourceRef(path, pageNumber), text)` (`"Page 1"`, `"Page 2"`, or `"Unpaginated"`), char count per part, blank-page badge (highlighting OCR candidates), and text viewer. |
| `PageImage` | `documents.render-pdf-page` | Metadata header (`source.path`, `source.pageNumber`, `dpi`, actual pixel dimensions) + shared **Bounded Raster Previewer** (§4.2). |
| `TextEdits` | `text.line-edits.myers` | Summary (*"N edits"* or *"Identical (0 edits)"*) + structured table classifying each `LineEdit` as `INSERTION` (`before` empty), `REMOVAL` (`after` empty), or `REPLACEMENT` (both non-empty) with `[start, end)` line ranges; when entry input `TextVersions` is present in inspection, renders an **inline / side-by-side line diff**! |

#### C. Computer & Owner Interaction Outputs

| Java Output Type `O` | Operations | Concrete Result Presentation |
|---|---|---|
| `ApplicationCatalog` | `computer.apps.discover` | Warning banner if `incompleteSources` non-empty + searchable table (`displayName`, `ref.kind`, `ref.identity`) showing duplicate display names distinctly by `identity` + *"Use in Launch"* action. |
| `LaunchReceipt` | `computer.apps.launch` | `ref.kind`, `ref.identity`, `startedPid` (or `"Not reported (Windows Shell)"` when `null`), explicitly distinguishing dispatch receipt from `reportEffect` and target window readiness. |
| `DispatchReceipt` | `computer.file.open`, `computer.uri.open` | Dispatched `target` string + note distinguishing OS handler dispatch from target loading. |
| `ProgramResult` | `computer.program.run` | Execution header (`pid`, `completion` badge `EXITED`/`TIMED_OUT`, `exitCode` or `"Absent"`, `processAliveAtReturn` warning badge if `true`) + two separate panes for `stdout` and `stderr`, each displaying `CapturedText.text` and explicit status chips for `truncated`, `complete`, and `decodingReplacement`. |
| `ClipboardText` | `computer.clipboard.read` | Explicitly distinguishes `null` (*"Absent (empty clipboard or non-text flavor)"*) from `""` (*"Present (empty string)"*) and populated text. |
| `ClipboardWriteReceipt` | `computer.clipboard.write` | Submitted `utf16Length` count. |
| `BufferedImage` | `computer.image.read`, `computer.screen.capture` | Shared **Bounded Raster Previewer** (§4.2). |
| `ProcessSnapshot` | `computer.processes.list` | `observedAt` timestamp + sortable/filterable process table (`pid`, `command` or `"Unavailable"`, `startTime` or `"Unavailable"`, `totalCpuTime` formatted + ISO-8601). |
| `SystemObservation` | `computer.system.observe` | OS & memory summary (`observedAt`, `osName`, `osVersion`, `architecture`, `availableProcessors`, `totalMemoryBytes`, `freeMemoryBytes` with absent handling) + `volumes` table (`path`, `totalBytes`, `usableBytes`, `problem`) + `screens` table (`index`, `originX/Y`, `width × height`, `scaleX / scaleY`) + `screenProblem` banner if present. |
| `OwnerChoice` | `owner.choose` | 0-based `selectedIndex` (or `"No selection (0 / empty)"` when `null`); cross-references `alternatives[selectedIndex]` text when entry input is available. |

#### D. Semantic Selection Outputs

| Java Output Type `O` | Operations | Concrete Result Presentation |
|---|---|---|
| `Score` | `compare.exact`, `compare.edit`, `compare.tokens`, `compare.e5` | Numeric `value` alongside exact `measure` string (e.g., `lexical-set-jaccard-v1`, `e5-qq-cosine:<profile>`), never labeled as probability. |
| `SparseText` | `represent.lexical` | `profile`, `textSha256`, `terms.size()` + normalized token chip/list view (bounded preview labeled **PARTIAL** if truncated). |
| `DenseText` | `represent.e5` | `profile`, `textSha256`, `role` badge (`QUERY`/`PASSAGE`), dimension (`384`), L2 norm check + bounded/expandable float array preview + *"Save/Reuse JSON"* action. |
| `RetrievedResult` / `RankedResult` | `retrieve.lexical`, `retrieve.e5`, `retrieve.prepared.*`, `rank.lexical`, `rank.e5` | Ordered table (`#`, `id`, `score.value`, `score.measure`) with proportional score bar; explicitly displays empty-list state (`"0 hits"` / `"0 items"`). |
| `ChoiceResult` | `choose.alias`, `choose.ranked.*`, `choose.criterion.qwen` | Selected `selectedId` badge (or `"No selection (empty)"`), cross-referenced to matching candidate `text`/`aliases` from entry input if present. |
| `Judgment` | `judge.text-condition` | `SATISFIED` / `NOT SATISFIED` badge + `TextRange(startInclusive, endExclusive)`; if `JudgeRequest.evidence` is available in entry input, highlights the exact UTF-16 substring `[start, end)` inline! |

#### E. Text Transformation Outputs

| Java Output Type `O` | Operations | Concrete Result Presentation |
|---|---|---|
| `EvidenceResult` | `text.extract.regex`, `text.extract.literal`, `text.extract.qwen` | Table/cards of `TextSpan(sourceId, start, end, text)` + **in-context highlight preview** against entry input `sources` when available. |
| `SummaryResult` | `text.summarize.extractive`, `text.summarize.qwen` | Summary `text` pane (or `"No summary produced"` if empty) + `excerpts` list (`sourceId`, `[start, end)`, `text`), explicitly indicating *"Abstractive output — no verbatim source excerpts"* when `excerpts` is empty on `text.summarize.qwen`. |
| `ReformulationResult` | `text.reformulate.lines`, `text.reformulate.qwen` | Formatted/rewritten `text` pane (preserving line prefixes/breaks). |

#### F. Learning & Quantitative/Structural Outputs

| Java Output Type `O` | Operations | Concrete Result Presentation |
|---|---|---|
| `Classification` | `classify.examples.nearest`, `classify.examples.nb`, `classify.nb.fitted` | Predicted `label` badge or `"No classification (abstained / insufficient evidence)"`. |
| `NbModel` | `classify.nb.fit` | `profile`, label count + expandable per-label accordion/table (`label`, `documentCount`, sorted `termCounts` map, bounded if large) + *"Save/Reuse JSON"* action. |
| `Estimate` | `estimate.mean`, `estimate.median`, `estimate.mean.prepared` | Exact decimal string `value` rendered verbatim (never converted to `double`) or `"Empty sample (no estimate)"`, plus `count`. |
| `MeanState` | `estimate.mean.update` | `count` + exact decimal string `sum` + *"Save/Reuse JSON"* action. |
| `Correspondences` | `match.keys` | Three-section view: `pairs` table (`leftId ↔ rightId`), `unmatchedLeft` list, `unmatchedRight` list. |
| `WeightedMatch` | `match.weighted` | `totalWeight` summary + `Correspondences` three-section view (cross-referencing edge weights from entry input `evidence` when available). |
| `AllocationResult` | `allocate.feasible.search` | Distinct status badge (`FEASIBLE`, `INFEASIBLE` [proven], `NODE_LIMIT` [stopped], `TIME_LIMIT` [stopped]), `visitedNodes` count, `placements` table (`itemId → destinationId`), plus per-destination demand/capacity summary if entry input `AllocationRequest` is available. |

#### G. Recognition Outputs

| Java Output Type `O` | Operations | Concrete Result Presentation |
|---|---|---|
| `OcrResult` | `recognition.ocr.tesseract` | Full recognized `text` viewer + raster dimensions (`imageWidth × imageHeight`) + sortable/filterable `OcrWord` table (`text`, pixel box `[left, top, width, height]`, nullable `confidence`), plus optional bounding-box overlay if a source image preview is available in entry input. |
| `Transcript` | `recognition.speech.vosk` | Full `text` transcript + chronological `SpeechWord` table (`text`, `startSeconds` → `endSeconds`, nullable `confidence`). |

#### H. Arbitrary Routine Outputs & Failures

- **Arbitrary Routine Java outputs:** Rendered recursively by the **Type-Driven Result Renderer** (§5) using the declared `outputType` descriptor and observed JSON/type values (nested property cards for records, tables for lists of uniform records, key-value tables for maps, explicit absent badges for `Optional`).
- **Failures:** Thrown exceptions render an error card displaying exception class/type, message, failing `callId`/`operationId`, elapsed time, and any `reportEffect` entries recorded before the failure.

### 4.2 Explicitly Labeled Partial / Bounded Previews

Per `CALLABLES-TECHNICAL.md:131`, `APPLICATION-TECHNICAL.md:91`, `files-documents.md:129`, `computer-interaction.md:110`, `learning-structural.md:178`, and `recognition.md:96`, non-JSON or oversized values must **never** be silently truncated or presented as complete reconstructed Java objects:

- **Raster (`BufferedImage`, `PageImage.image`):**
  - When within IPC/log byte/pixel limits: render lossless PNG inline with exact `width × height` and image type.
  - When over IPC/log limits: core sends actual `width`, `height`, `imageType`, and an optional bounded/downscaled PNG preview marked `partial: true, omittedReason: "OVER_IPC_LIMIT"`. The dashboard displays a prominent **"PARTIAL / DOWNSCALED PREVIEW — actual raster is W×H (<type>)"** badge and disables pretending the preview is raw pixel data.
- **Bytes (`byte[]`):**
  - When over IPC byte cap: show `originalByteLength`, `partial: true`, and bounded Base64/hex prefix labeled **"PARTIAL PREVIEW (first N of M bytes)"**.
- **Large Strings, Lists, Maps, and Vectors (`float[]`, `NbModel`, `DiscoverFilesResult`, `ProcessSnapshot`):**
  - When over IPC/log element or char limits: core supplies `originalCount` / `originalLength` alongside the bounded slice and `partial: true`; dashboard renders **"Showing first K of N items (PARTIAL)"** so owners never mistake a bounded inspection snapshot for the complete in-process Java result.

---

## 5. Extensibility Without Bespoke UIs or Universal Data Systems

### 5.1 Type-Driven Introspection Architecture

Adding a new built-in Operation or owner-authored Routine (even one introducing brand-new Java records such as `record InvoiceSummary(Path file, BigDecimal total, List<String> items)`) requires **zero** frontend code changes and **zero** universal semantic data schema:

1. **Core Reflection Descriptor Builder (`operation.list`):**
   - For every callable `Operation<I, O>` / `Routine<I, O>` (using reifiable classes or preserved `java.lang.reflect.Type` from `CALLABLES-TECHNICAL.md:74,83`), the core recursively walks `I` and `O`:
     - `Class.isRecord()` → emits `RECORD` descriptor with ordered `RecordComponent` names, declared generic types (`getGenericType()`), and nullability/optionality.
     - `ParameterizedType` → preserves exact type arguments (`List<T>`, `Map<K, V>`, `Optional<T>`, `PreparedCandidate<DenseText>`), rejecting raw generic `Class` exposure.
     - `Class.isEnum()` → emits `ENUM` descriptor with exact `getEnumConstants()` names.
     - Known scalar/value/media types (`String`, `Path`, `URI`, `BigDecimal`, `Instant`, `Duration`, `boolean`/`Boolean`, `int`/`Integer`, `long`/`Long`, `double`/`Double`, `float[]`, `byte[]`, `BufferedImage`, `OptionalInt`, `OptionalLong`) → emits explicit wire-kind tags (`STRING`, `PATH`, `URI`, `BIG_DECIMAL_STRING`, `INSTANT`, `DURATION`, `BOOLEAN`, `INT`, `LONG`, `DOUBLE`, `FLOAT_ARRAY`, `BYTES_BASE64`, `RASTER`, `OPTIONAL_INT`, `OPTIONAL_LONG`).
   - Where an Operation accepts an explicit direct JSON input shape distinct from its in-process `I` (specifically `recognition.ocr.tesseract`'s `imagePath` wrapper over `OcrInput`), its registration supplies `directInputType` explicitly; if an owner Routine uses an unconvertible in-process type like `BufferedImage` as `I` with no direct converter, `directInputMode` is marked `"UNSUPPORTED"`.
2. **Dashboard Type-Driven Input & Output Registries:**
   - **Input Control Factory:** Dispatches strictly on `TypeDescriptor.kind` (scalar leaf controls + recursive combinators for `RECORD`, `LIST`, `MAP`, `OPTIONAL`). Any arbitrary new record automatically receives a structured form, validation, JSON toggle, file-load, and recent-output binder on day one.
   - **Result Renderer Registry:** Dispatches on `TypeDescriptor` (Java type FQN or recursive shape), **not** Operation ID:
     - **Generic fallback combinators** render *any* Java record, collection, map, enum, scalar, or `Optional` cleanly as structured cards/tables/trees.
     - **Type-matched rich views** attach to specific reusable Java contract types (`TextEdits`, `OcrResult`, `Transcript`, `AllocationResult`, `ProgramResult`, `EvidenceResult`, `SummaryResult`, `RankedResult`/`RetrievedResult`, `DiscoverFilesResult`, `SystemObservation`, `ProcessSnapshot`, `BufferedImage`/`PageImage`). Any future Operation or Routine that reuses one of those existing Java record types automatically inherits the rich view without writing per-Operation UI code.

---

## 6. Reconciliation Proposals for Shared Contracts

Investigation 3 preserves the existing IPC envelopes (`request`, `response`, `event`) and callable API (`OperationCall`, `OperationLookup`, `RuntimeBindings`, `Operation`, `Routine`). To support the capabilities above without ad-hoc client guessing, the following concrete additions are proposed for reconciliation with `APPLICATION-TECHNICAL.md` (and Routine metadata in `CALLABLES-TECHNICAL.md`):

### 6.1 `operation.list` Response Additions

Extend `operation.list` result from a flat undocumented list to `{ "operations": [...], "families": [...] }`:

- **Per-Operation Descriptor (`operations[]`):**
  - `id` (string): stable Operation/Routine ID.
  - `kind` (`"BUILTIN"` | `"ROUTINE"`).
  - `displayName` (string): meaningful owner-facing name.
  - `description` (string): concise purpose statement.
  - `domain` (string, nullable): domain group for built-ins (e.g., `"files-documents"`, `"semantic-selection"`) or `"routines"`.
  - `family` (object, nullable): `{ "interfaceName": "<FQN>", "simpleName": "SummarizeText", "isPreferred": boolean }`.
  - `availability`: `{ "status": "AVAILABLE" | "DISABLED" | "MISSING_RESOURCE" | "PLATFORM_UNSUPPORTED", "invocable": boolean, "reason": string|null, "supportedLanguages": [string]|null }`. *(Unavailable optional built-ins have `invocable: false` and cannot be invoked or resolved by `preferred`.)*
  - `hasSideEffects` (boolean / advisory note): whether the Operation documents `reportEffect` mutations.
  - `warnings` (`[string]`): contract limits/caveats (e.g., `"Rejects inputs > 512 tokens"`, `"Windows-only Shell namespace"`).
  - `inputType` (`TypeDescriptor`): declared Java `I` recursive descriptor.
  - `directInputMode` (`"SAME_AS_INPUT"` | `"EXPLICIT_DIRECT"` | `"NO_INPUT"` | `"UNSUPPORTED"`).
  - `directInputType` (`TypeDescriptor`, nullable): recursive descriptor for `arguments.input` when `EXPLICIT_DIRECT` (e.g., `recognition.ocr.tesseract` `imagePath` schema).
  - `directInputDefaults` (JSON object, nullable): default field values for the direct form (e.g., `ProgramRequest`, `maxPixels`, `AllocationRequest`).
  - `outputType` (`TypeDescriptor`): declared Java `O` recursive descriptor.

- **Recursive `TypeDescriptor` Schema:**
  - `kind`: `"RECORD"` | `"LIST"` | `"MAP"` | `"OPTIONAL"` | `"ENUM"` | `"STRING"` | `"PATH"` | `"URI"` | `"BIG_DECIMAL_STRING"` | `"INSTANT"` | `"DURATION"` | `"BOOLEAN"` | `"INT"` | `"LONG"` | `"DOUBLE"` | `"FLOAT_ARRAY"` | `"BYTES_BASE64"` | `"RASTER"` | `"OPAQUE"`.
  - `javaType` (string): full generic Java type name (e.g., `"java.util.List<PreparedCandidate<DenseText>>"`).
  - `nullable` (boolean), `nonBlank` (boolean, for strings), `min`/`max` (for numbers), `multiline` (boolean hint, optional).
  - `components` (for `RECORD`: `[{ "name", "type": TypeDescriptor, "nullable" }]`), `elementType` (for `LIST`/`OPTIONAL`), `keyType`/`valueType` (for `MAP`), `enumConstants` (`[string]` for `ENUM`).

- **Per-Family Summary (`families[]`):**
  - `interfaceName` (FQN), `simpleName`, `description`, `preferredId` (string|null), `resolutionStatus` (`"RESOLVED_PREFERENCE"` | `"SOLE_AVAILABLE"` | `"AMBIGUOUS_NO_PREFERENCE"` | `"PREFERRED_UNAVAILABLE"` | `"NO_AVAILABLE_IMPLEMENTATIONS"`), `resolvedTargetId` (string|null).

### 6.2 `operation.invoke` Request & Error Additions

- Support explicit target **or** family preference resolution on `operation.invoke`:
  - Explicit: `{"operationId": "<id>", "arguments": {"input": ...}}`
  - Family preference: `{"family": "<interfaceFqn>", "usePreferred": true, "arguments": {"input": ...}}` (mutually exclusive with `operationId`).
- Return `{"executionId": "<id>", "resolvedOperationId": "<actual-id>"}` immediately before completion.
- On pre-invocation validation failure (`ok: false`), include optional `error.fieldPath` (e.g. `"arguments.input.maxPixels"`) alongside `error.code` and `error.message` so the form highlights the exact invalid field.

### 6.3 `execution.inspect` Value Envelope for Bounded / Non-JSON Types

For `entryInput` and `exitOutput` in `execution.inspect` (without altering JSON-native values):
- Wrap or annotate non-JSON / bounded values with explicit partial metadata:
  - `{ "javaType": "...", "valueKind": "JSON_NATIVE" | "TEXT" | "BYTES" | "RASTER" | "COLLECTION" | "OPAQUE", "partial": boolean, "omittedReason": string|null, "originalMetrics": {...}, "value": <JSON or preview> }`
  - For `BufferedImage` / `PageImage.image`: `originalMetrics: {"width": w, "height": h, "imageType": "..."}`, `value`: lossless PNG Base64 (when full) or downscaled preview PNG Base64 (when `partial: true`), guaranteeing the frontend never mistakes a partial preview for the full raster.

### 6.4 `routine.save` / `routine.get` Declaration Metadata

Allow optional `displayName` and `description` fields in Routine declaration metadata (`routines/<id>/definition.json`) via `routine.save` and `routine.get` so owner-authored Routines carry meaningful discovery metadata into `operation.list`.
