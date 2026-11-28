# Investigation 6 — Routine Authoring

**Plan:** `plan/stage1-dashboard-design` (Stage 1 Dashboard Design)
**Scope:** Isolated investigation of Java Routine authoring in the Stage 1 dashboard, covering identity and signature declaration, method-body editing and callable reference, save/reopen/compile/activation lifecycle, compiler diagnostic remapping and presentation, reuse of ordinary invocation/inspection/Playground, and contract reconciliation items.
**Sources:** [STAGE-1](../../../STAGE-1.md), [PRODUCT](../../../documentation/PRODUCT.md), [DECISIONS](../../pm-peer/stage1/DECISIONS.md), [DRIFT](../../DRIFT.md), [READINESS](../../../documentation/design/READINESS.md), [CALLABLES-TECHNICAL](../../../documentation/design/CALLABLES-TECHNICAL.md), [APPLICATION-TECHNICAL](../../../documentation/design/APPLICATION-TECHNICAL.md), [Operation designs](../../../documentation/design/operations/README.md), [callable-java proof](../technical-feasibility/callable-java/REPORT.md), [packaged-routine proof](../technical-feasibility/packaged-routine/RESULT.md).

---

## Scope & Design Guardrails

- **Routine authors write Java (`DECISIONS.md`):** No visual node/block wiring, no custom DSL, and no expression builder. The owner edits the Java statements inside `execute`.
- **Owner authority, no sandbox (`DECISIONS.md`, `DRIFT.md`, `CALLABLES-TECHNICAL.md`):** Owner code runs inside the resident core with ordinary owner OS permissions; no permission scheme, AST whitelist, or execution sandbox is imposed.
- **No Routine sharing or export (`DECISIONS.md`, `DRIFT.md`):** Persistence stays local under the current user's application-data directory (`routines/<id>/definition.json` and `routines/<id>/execute.body`).
- **No separate Routine debugger or bytecode instrumentation (`CALLABLES-TECHNICAL.md`, `APPLICATION-TECHNICAL.md`):** Execution observation captures installed Operation `final call` boundaries via `RuntimeBindings.observe`, not line-by-line Java stepping or local variable inspection.
- **Core owns compilation, loading, and persistence (`CALLABLES-TECHNICAL.md`, `APPLICATION-TECHNICAL.md`):** The JavaFX dashboard never invokes `jdk.compiler` or loads Routine classes; it communicates solely over loopback TCP/JSON IPC.

---

## 1. Identity, Naming & Signature Declaration

### 1.1 Stable `routineId` vs. Generated Class Name vs. Human Metadata

| Attribute | Mutability | Owner / Authoring Behavior | Rationale & Source |
|---|---|---|---|
| `routineId` | Immutable once created | Omitted on first `routine.save`; core assigns a stable ID (e.g., `routine.01` or `routine.<slug>`) and returns it. Shown prominently as a read-only, one-click-copyable identifier in the editor header and callable reference. | `CALLABLES-TECHNICAL.md` registers Routines under stable `routineId`, **never** the generated class name (`Routine_42`). `APPLICATION-TECHNICAL.md` specifies `routine.save` omits `routineId` for new Routines and core assigns/returns it. |
| `name` | Mutable | Required nonblank human-readable label (e.g., `"Triage Incoming Invoices"`). Displayed in welcome/preferred views, `operation.list`, and Routine lists so owners invoke Routines without reading raw IDs. | `PRODUCT.md`, `DECISIONS.md` ("meaningful name... without bespoke presentation"). Changing `name` never breaks Routine-to-Routine callers that bind by `routineId`. |
| `description` | Mutable | Optional concise text explaining purpose, expected input semantics, and any effects/retained files. Surfaced in `operation.list` discovery and the callable reference. | `DECISIONS.md`, `STAGE-1.md`. |
| Generated class name | Internal artifact | Core-generated (e.g., `Routine_<sanitizedId>_v<n>` in `escoria.routines.generated`). Never chosen by the author and never exposed as a callable identity. | `CALLABLES-TECHNICAL.md`, `callable-java/REPORT.md` P7b, `packaged-routine/RESULT.md`. |

### 1.2 Input & Output Java Types (`Class<I>`, `Class<O>`)

Every Routine extends `Routine<I, O>` (which extends `Operation<I, O>`) and requires concrete, reifiable `Class<I>` and `Class<O>` declarations:

1. **Selectable Signature Categories (Closed Callable-API Type Set):**
   - **No-argument input:** `NoInput` (`NoInput.class`, JSON `{}`), shared with `computer.apps.discover`, `computer.clipboard.read`, and `computer.processes.list`.
   - **Reifiable JDK value types:** `String`, `java.nio.file.Path`, `java.net.URI`, `byte[]`, `java.awt.image.BufferedImage`.
   - **Built-in Operation public records & enums:** All reifiable public records and enums defined on the shared callable API classpath across the 6 Operation specs (`files-documents.md`, `computer-interaction.md`, `semantic-selection.md`, `text-transformation.md`, `learning-structural.md`, `recognition.md`), grouped by domain in the type picker (e.g., `DocumentTextInput`, `DocumentTextResult`, `SelectionRequest`, `ChoiceResult`, `EvidenceRequest`, `EvidenceResult`, `SummaryRequest`, `SummaryResult`, `ProgramRequest`, `ProgramResult`, `OcrInput`, `OcrResult`, `TranscribeInput`, `Transcript`, `AllocationRequest`, `AllocationResult`).
   - **Non-generic composite records:** E.g. `SparseRetrievalRequest` and `DenseRetrievalRequest` (`semantic-selection.md`), which wrap `PreparedCandidate<SparseText>` / `PreparedCandidate<DenseText>` inside concrete reifiable record types specifically so they work with `require(id, Class<I>, Class<O>)`.

2. **Routine-Local Types vs. Signature Types:**
   - As verified in `callable-java/REPORT.md` P7d (`compare-text-routine.body`), authors **can** declare local `record`s, local classes, and lambdas *inside* the `execute` method body for internal helper structures.
   - However, because the author edits only the `execute` method body and not top-level shared API classes (`CALLABLES-TECHNICAL.md`), a Routine-local `record` declared inside `execute` is block-scoped and **cannot** serve as `I` or `O` in `extends Routine<I, O>`, nor can it be referenced by another Routine or converted at the IPC boundary (`APPLICATION-TECHNICAL.md`).
   - Consequently, `I` and `O` in the Routine declaration form are selected from the core-advertised set of public reifiable callable-API types (with an inline note explaining that local `record`s are supported inside `execute` for internal computation, while cross-Routine and IPC contracts use public callable-API types or `String` JSON).

3. **Direct-Invocation Compatibility Indicator:**
   - When the author chooses an in-process-only type such as `BufferedImage` (or a record containing `BufferedImage`, like `PageImage` or `OcrInput`) as `I`, the declaration form surfaces a clear non-blocking notice: *"`BufferedImage` inputs are valid for Routine-to-Routine calls (`operations().require(...)`), but cannot be invoked directly from the JSON dashboard form unless an explicit JSON path converter exists."* This honors `APPLICATION-TECHNICAL.md` (explicit limit reporting rather than silent coercion) without forbidding valid in-process Routines.

### 1.3 Optional Family Interface Declaration & Rejection Rules

The declaration form includes an optional **Family** selector (`None — Standalone` or one of the 10 concrete Stage 1 family interfaces):

| Family Interface | Fixed Signature (`OperationCall<I, O>`) | Defining Spec |
|---|---|---|
| `IdentifyLineEdits` | `TextVersions -> TextEdits` | `files-documents.md` |
| `RetrieveText` | `RetrievalRequest -> RetrievedResult` | `semantic-selection.md` |
| `RankText` | `SelectionRequest -> RankedResult` | `semantic-selection.md` |
| `ChooseText` | `SelectionRequest -> ChoiceResult` | `semantic-selection.md` |
| `ExtractEvidence` | `EvidenceRequest -> EvidenceResult` | `text-transformation.md` |
| `SummarizeText` | `SummaryRequest -> SummaryResult` | `text-transformation.md` |
| `ReformulateText` | `ReformulationRequest -> ReformulationResult` | `text-transformation.md` |
| `ClassifyExamples` | `ClassifyExamplesRequest -> Classification` | `learning-structural.md` |
| `RecognizeImageText` | `OcrInput -> OcrResult` | `recognition.md` |
| `TranscribeSpeech` | `TranscribeInput -> Transcript` | `recognition.md` |

**Declaration & Lookup Rejection Rules (`CALLABLES-TECHNICAL.md`, `callable-java/REPORT.md` P5):**
- **Family-locks-signature rule:** Choosing any family interface automatically sets and locks `inputType` and `outputType` to that family's exact `I` and `O` types, and displays the family's functional semantics note (e.g., `ChooseText` requires returning an original candidate ID or `Optional.empty()`, never invented text — semantic agreement is required in addition to Java signature agreement).
- **Raw-generic family rejection (`P5b`):** Any interface with `getTypeParameters().length > 0` (e.g., a generic `Compare<T>` raw token `Compare.class`) is excluded from the family selector and rejected at declaration validation, core registration, and `OperationLookup.require`/`preferred` (preventing runtime `ClassCastException`). Only concrete non-generic subinterfaces (`getTypeParameters().length == 0`) are valid.
- **Non-reifiable & parameterized standalone rejection (`P5d`):** Raw generic classes (`List`, `Map`, `Optional`, `PreparedCandidate`) and parameterized type expressions (`List<String>`, `Optional<String>`) are rejected for standalone `I` or `O` declarations both in dashboard validation and on the core `routine.save` / `OperationLookup.require(id, Class<I>, Class<O>)` boundary (mirroring `javac` 25's rejection of `OperationCall<List<String>, Optional<String>>` from `List.class, Optional.class`, and core `getGenericSuperclass()` checks). If the author needs an optional result at a standalone boundary, the UI recommends a concrete record wrapper (e.g., `ChoiceResult`, `Classification`, `Judgment`) rather than raw `Optional.class`.
- **Signature edit impact warning:** When editing an already-activated Routine, changing `inputType`, `outputType`, or removing a `familyInterface` triggers a clear warning that existing Routines calling this `routineId` will fail compilation or lookup until updated (`CALLABLES-TECHNICAL.md`).

---

## 2. Method-Body Editing & Accessible Callable Reference

### 2.1 Editor Surface: Body-Only Editing + Read-Only Wrapper Preview

Per `CALLABLES-TECHNICAL.md` and `STAGE-1.md`, the author edits **only** the verbatim `execute` body persisted in `routines/<id>/execute.body`. The editor presents three clearly separated zones:

1. **Declaration & Signature Header (form controls + locked signature bar):**
   - `routineId` (read-only badge once assigned), `name`, `description`, optional `familyInterface`, `inputType`, `outputType`.
   - Directly above the code editor, a non-editable signature header bar renders the exact method signature currently in effect:
     ```java
     @Override
     protected <O> execute(<I> input) throws Exception {
     ```
     and a non-editable closing `}` footer below the editor. This keeps the parameter name (`input`) and return type (`O`) continuously visible without polluting `execute.body`.

2. **Java Body Code Editor (`execute.body`):**
   - Plain monospaced Java text editor with line numbers matching `1..N` of `execute.body` verbatim (no hidden wrapper lines), brace/bracket matching, undo/redo, tab/indentation handling, and inline diagnostic gutter markers (see §4).
   - **Authoring constraints hint strip** (collapsible, grounded in `callable-java/REPORT.md` P7):
     - Helper methods (`private Foo helper()`) cannot be declared inside `execute`; use **local `record`s, local classes, or lambdas**.
     - Never override `final call(...)`; call nested Operations via `operations().require(...)` / `operations().preferred(...)` so observation records every nested call.
     - External mutations should be announced explicitly with `reportEffect("...")`; ordinary Java calls/helpers are not automatically observed.

3. **Read-Only "Generated Class & Imports" Preview Drawer (collapsed by default, toggleable):**
   - Shows the exact Java compilation unit produced by the core generator (fetched via `routine.get` / `routine.save` preview, never synthesized independently by the UI):
     - Isolated package declaration (`package escoria.routines.generated;` — distinct from `Operation`'s package to prevent `VerifyError` under child `URLClassLoader`, `callable-java/REPORT.md` P7b).
     - Complete fixed import list (e.g., `java.util.*`, `java.nio.file.*`, `java.math.*`, callable interfaces, and Operation record packages) so authors immediately know which short names resolve vs. require fully qualified names (`callable-java/REPORT.md` P7e).
     - Generated `public final class Routine_<...> extends Routine<I, O> [implements Family]`.
     - Generated constructor `public Routine_<...>(RuntimeBindings bindings) { super(bindings); }`.
     - Generated line numbers alongside body line numbers for inspecting `GENERATED_WRAPPER` diagnostics.

### 2.2 Accessible Callable Reference Panel

Positioned directly beside the editor (split pane or toggleable side drawer) so the author can inspect contracts and insert snippets without leaving the Routine being edited:

1. **Live Operation & Routine Catalog (fed by `operation.list`):**
   - Search/filter by ID, name, domain, or family (`All`, `Built-in`, `Routines`, `Family: ...`).
   - Each entry displays: `operationId`, `name`, `kind` (`Built-in` vs `Routine`), `I -> O`, optional `familyInterface`, availability state (e.g., `Available` vs `Optional — unconfigured/unavailable` when local E5/Qwen/Tesseract/Vosk resources are not enabled), and `description`.
   - Clicking an entry expands its detail card:
     - **Input & Output Record / Enum Definitions:** Full Java declaration of `I`, `O`, and referenced nested records/enums (field names, exact types, nullability/bounds notes, e.g., `TextSpan(String sourceId, int start, int end, String text)` with half-open UTF-16 offset note).
     - **Copy / Insert Java Snippets** (inserted at editor caret or copied to clipboard):
       - **Standalone typed call (`require(id, I.class, O.class)`):**
         ```java
         var result = operations()
                 .require("documents.text", DocumentTextInput.class, DocumentTextResult.class)
                 .call(new DocumentTextInput(path, DocumentFormat.PDF, null, 1_000_000));
         ```
         *(Uses `new NoInput()` for `NoInput`-typed Operations.)*
       - **Specific family call (`require(id, Family.class)`):**
         ```java
         var chooser = operations().require("choose.alias", ChooseText.class);
         ChoiceResult choice = chooser.call(new SelectionRequest(query, candidates));
         ```
       - **Owner-preferred family call (`preferred(Family.class)`):**
         ```java
         var chooser = operations().preferred(ChooseText.class);
         ChoiceResult choice = chooser.call(new SelectionRequest(query, candidates));
         ```
         *(Notes that `preferred` fails if multiple eligible implementations exist with no saved owner preference, and fails rather than falling back if none is available.)*
       - **Owner interaction (`owner.ask` / `owner.choose`):**
         ```java
         String answer = operations()
                 .require("owner.ask", OwnerQuestion.class, String.class)
                 .call(new OwnerQuestion("Confirm target directory?"));
         ```
         *(Explicitly notes Routines call `owner.ask`/`owner.choose` through `operations().require`, never `requestOwner` directly.)*
       - **Effect reporting (`reportEffect`):**
         ```java
         reportEffect("Wrote summary file to " + outputPath);
         ```

---

## 3. Save, Reopen, Compile & Activate/Reload Lifecycle

### 3.1 Core Operations and Separation of Concerns

Per `CALLABLES-TECHNICAL.md` and `APPLICATION-TECHNICAL.md`:
- **Saving** (`routine.save`) writes `routines/<id>/definition.json` + `routines/<id>/execute.body` atomically in per-user application data and does **not** activate or replace the live callable. Compilation check during save (when `compileCheck=true`) validates syntax/types and returns diagnostics without mutating the active registry; a compile error is a **successful IPC save (`ok: true`)**, never a failed request, so broken drafts are never lost.
- **Reopening** (`routine.list` + `routine.get`) retrieves all persisted metadata, verbatim `execute.body`, active callable identity/metadata (if any), `savedMatchesActive`, `activationStatus`, and the latest diagnostics so an author can resume editing any saved Routine — including unactivated or broken drafts — across dashboard closes or core restarts.
- **Activating** (`routine.activate`, child `URLClassLoader` reload):
  1. Reads persisted `definition.json` + `execute.body` for `routineId` (after verifying `expectedSavedDigest` if supplied).
  2. Generates the complete `.java` source in isolated package `escoria.routines.generated`.
  3. Compiles with `jdk.compiler` (`JavaCompiler` + `DiagnosticCollector` + standard file manager) against the packaged callable API JAR/modules and deliberate dependencies (no external JDK required, as proved in `packaged-routine/RESULT.md`).
  4. On compilation error: records remapped diagnostics, leaves `operation.list` untouched (retaining any prior active version, as exercised in `packaged-routine/RESULT.md`), and returns `activated: false` with the updated `activationStatus`.
  5. On compilation success: loads the compiled class through a **fresh child `URLClassLoader(parent = appClassLoader)`** so it shares the exact `Routine`, `Operation`, record, and family `Class` objects with the core (`CALLABLES-TECHNICAL.md`, `callable-java/REPORT.md` P3/P7b). Validates superclass `Routine`, declared `familyInterface`, and constructor `(RuntimeBindings)`, instantiates the Routine, and atomically registers/replaces it under `routineId` in the core registry.
  6. Existing in-flight executions that already resolved the prior `OperationCall` instance complete cleanly on their existing object/classloader; subsequent `operation.invoke` and `operations().require(...)` / `preferred(...)` calls resolve the newly activated instance.
- **Core Restart Fallback:** On core startup, the core loads previously activated Routines from `routines/<id>/` into a fresh classloader. Explicit `routine.activate` via fresh child `URLClassLoader` is the primary Stage 1 activation path because it applies edits immediately without terminating in-flight background executions or pending owner interactions (`APPLICATION-TECHNICAL.md`).

### 3.2 Exact Saved-vs-Active Status State Machine

The UI tracks one local editor flag (`unsavedEditorChanges`: local JavaFX buffer differs from last saved snapshot) plus five authoritative core states (`RoutineActivationStatus`) returned by `routine.get`, `routine.save`, and `routine.activate`:

| Core State (`activationStatus`) | `hasActiveCallable` | `savedMatchesActive` | Last Compile/Load Result | Presence in `operation.list` | Dashboard Badge & Primary Action |
|---|---|---|---|---|---|
| `DRAFT_NEVER_ACTIVATED` | `false` | `false` | Not yet compiled or last compile-check clean without activation | **Absent** (not callable) | Badge: **Draft (not active)** · Actions: `Save`, `Save & Activate` |
| `ACTIVE_MATCHES_SAVED` | `true` | `true` | Succeeded | **Present** (active callable matches saved source) | Badge: **Active (up to date)** · Actions: `Run / Test`, `Open in Playground` |
| `ACTIVE_DIFFERS_FROM_SAVED` | `true` | `false` | Saved edits not yet activated (or compile-check clean, activation pending) | **Present** (exposes **prior** active version & signature) | Badge: **Saved edits pending activation** (warns `Run` executes prior version) · Primary action: `Activate Saved Version` |
| `INVALID_NO_ACTIVE` | `false` | `false` | Failed (`ERROR` diagnostics or load error) | **Absent** (not callable) | Badge: **Compile error (inactive)** · Shows clickable diagnostic list; `Run` disabled until fixed & activated |
| `INVALID_PRIOR_ACTIVE_RETAINED` | `true` | `false` | Failed (`ERROR` diagnostics or load error) | **Present** (retains **prior** working callable) | Badge: **Compile error (prior active retained)** · Shows diagnostics + clear warning that callers still execute the prior version |

**Authoring Flow Trace (Save -> Reopen -> Edit -> Activate):**
1. **Create:** Author fills `name`, `I`, `O`, optional `family`, writes `execute` body, clicks **Save**. Dashboard sends `routine.save` (`routineId: null`). Core assigns `routineId`, saves files, runs compile-check (`compileCheck: true`), returns `routineId`, `DRAFT_NEVER_ACTIVATED` (or `INVALID_NO_ACTIVE` if compile-check found errors), and diagnostics.
2. **Activate:** Author clicks **Save & Activate** (or **Activate**). Dashboard sends `routine.save` (if `unsavedEditorChanges`) then `routine.activate`. Core compiles, loads via fresh child `URLClassLoader`, registers under `routineId`, and returns `ACTIVE_MATCHES_SAVED`. `operation.list` now includes `routineId`.
3. **Edit & Invalid Save:** Author introduces a typo, saves or closes/reopens dashboard. On reopen, dashboard queries `routine.list` and `routine.get(routineId)`, restoring the exact verbatim `execute.body` and diagnostics in `INVALID_PRIOR_ACTIVE_RETAINED` state while the prior valid Routine remains callable in `operation.list`.
4. **Fix & Reload:** Author fixes the typo and clicks **Save & Activate**. Core recompiles, loads into a new child `URLClassLoader`, replaces the instance at `routineId`, and transitions to `ACTIVE_MATCHES_SAVED`.

---

## 4. Compiler Diagnostics & Body Line Mapping

### 4.1 Line/Column Remapping (`callable-java/REPORT.md` P7c, `packaged-routine/RESULT.md`)

In `callable-java/REPORT.md` P7c, a type error on line 2 of the verbatim body was reported by `javac` 25 at generated source line 17 (`+15` offset). Because header length varies (e.g., whether `implements <Family>` is emitted, package/import layout), the core generator must **compute and track exact generation geometry** per compilation rather than hardcoding `+15`:

- `bodyStartLine`: 1-based line number in the generated `.java` file where line 1 of `execute.body` begins.
- `bodyEndLine`: 1-based line number in the generated `.java` file where the last line of `execute.body` ends (`bodyStartLine + bodyLineCount - 1`).
- `bodyIndentWidth`: **0** (recommended — emit `execute.body` lines verbatim without prepending extra indentation spaces so column numbers and character offsets inside `execute.body` need no column adjustment; if indentation is prepended, record exact `bodyIndentWidth` and subtract it clamped to `>= 1`).
- `bodyStartCharOffset`: exact UTF-16 character offset in the generated `.java` string where `execute.body` starts, allowing direct remapping of `Diagnostic.getStartPosition()` and `Diagnostic.getEndPosition()` (`bodyStartOffset = max(0, diag.getStartPosition() - bodyStartCharOffset)`).

**Scope classification rule for each `Diagnostic` from `DiagnosticCollector`:**
- If `generatedLine != Diagnostic.NOPOS` and `bodyStartLine <= generatedLine <= bodyEndLine`:
  - `scope = "BODY"`
  - `bodyLine = generatedLine - bodyStartLine + 1` (e.g., `17 - 16 + 1 = 2`)
  - `bodyColumn = max(1, generatedColumn - bodyIndentWidth)`
  - `bodyStartOffset`, `bodyEndOffset` computed when `getStartPosition()`/`getEndPosition()` lie within the body span.
- Otherwise (`generatedLine < bodyStartLine`, `generatedLine > bodyEndLine`, or `NOPOS`):
  - `scope = "GENERATED_WRAPPER"`
  - `bodyLine = null`, `bodyColumn = null`, `bodyStartOffset = null`, `bodyEndOffset = null`
  - `generatedLine` and `generatedColumn` are preserved as reported by `javac`.
  - *Practical boundary case:* An unclosed `{` or missing `;` at the end of `execute.body` frequently causes `javac` to report `reached end of file while parsing` or `';' expected` on `bodyEndLine + 1` (the generated closing `}` line). Labeling `scope = "GENERATED_WRAPPER"` with `generatedLine` lets the UI point cleanly to the closing `}` in the Generated Wrapper Preview and display a helper hint (*"Error occurred at generated wrapper line N — check for missing `;` or unmatched `{`/`}` at the end of your method body"*).
- Post-compile load/verification failures (`VerifyError`, `NoClassDefFoundError`, superclass/family/constructor check failure) emit a `RoutineDiagnostic` with `scope = "LOAD_VALIDATION"`, `severity = "ERROR"`, and `bodyLine = null`.

### 4.2 Exact Diagnostic Record Structure

Each item in `diagnostics` (returned by `routine.get`, `routine.save`, and `routine.activate`):

| Field | Type | Description |
|---|---|---|
| `severity` | `String` enum | `"ERROR"`, `"WARNING"`, `"MANDATORY_WARNING"`, `"NOTE"`, or `"OTHER"` (from `Diagnostic.Kind`). |
| `scope` | `String` enum | `"BODY"`, `"GENERATED_WRAPPER"`, or `"LOAD_VALIDATION"`. |
| `code` | `String` (nullable) | Compiler diagnostic key (e.g. `"compiler.err.cant.resolve.location"`) or load error identifier. |
| `message` | `String` | Human-readable compiler or loader diagnostic text (`Diagnostic.getMessage(Locale.ENGLISH)`). |
| `bodyLine` | `Integer` (nullable) | 1-based line in `execute.body` when `scope == "BODY"`, else `null`. |
| `bodyColumn` | `Integer` (nullable) | 1-based column in `execute.body` when `scope == "BODY"`, else `null`. |
| `bodyStartOffset` | `Integer` (nullable) | 0-based UTF-16 start offset in `execute.body` when `scope == "BODY"` and valid position exists, else `null`. |
| `bodyEndOffset` | `Integer` (nullable) | 0-based UTF-16 end offset in `execute.body` when `scope == "BODY"` and valid position exists, else `null`. |
| `generatedLine` | `Integer` (nullable) | Raw 1-based line in generated `.java` (`null` if `NOPOS` or `LOAD_VALIDATION`). |
| `generatedColumn` | `Integer` (nullable) | Raw 1-based column in generated `.java` (`null` if `NOPOS` or `LOAD_VALIDATION`). |

### 4.3 Editor Presentation & Navigation

- **Diagnostic Panel (docked below editor):**
  - Displays error/warning counts and lists all diagnostics sorted by `scope` (`BODY` first, sorted by `bodyLine`, `bodyColumn`) then `GENERATED_WRAPPER` / `LOAD_VALIDATION`.
  - Each row renders: severity icon/tag, scope tag (`Body` / `Wrapper` / `Load`), location (`L2:C20` or `Gen L17`), and `message`.
- **Click-to-Navigate:**
  - Clicking a `BODY` row moves the caret to `(bodyLine, bodyColumn)`, scrolls the editor viewport to center that line, highlights `[bodyStartOffset, bodyEndOffset)` (or the whole line if offsets are absent/zero-length), and focuses the editor.
  - Clicking a `GENERATED_WRAPPER` row expands/focuses the read-only **Generated Class & Imports** preview, jumps to `generatedLine`, and highlights it.
- **Editor Gutter & Inline State:**
  - Gutter icons mark `bodyLine` errors/warnings; lines with `[bodyStartOffset, bodyEndOffset)` receive an underline/highlight style.
  - When the author edits `execute.body` after diagnostics were produced (`unsavedEditorChanges == true`), existing diagnostic markers remain clickable for reference but are visually flagged as *from last compile check* until the next `routine.save` (`compileCheck`) or `routine.activate`.

---

## 5. Reusing Ordinary Invocation & Inspection

No separate Routine debugger, step-through interpreter, or Routine-specific inspection view is created (`DECISIONS.md`, `STAGE-1.md`, `CALLABLES-TECHNICAL.md`):

1. **Ordinary Direct Invocation (`operation.invoke`):**
   - From the Routine editor, **"Test / Run Routine"** opens the dashboard's standard Operation Invocation panel pre-selected to `routineId`.
   - If `activationStatus` is `ACTIVE_DIFFERS_FROM_SAVED` or `INVALID_PRIOR_ACTIVE_RETAINED` (or `unsavedEditorChanges == true`), the panel shows an inline banner: *"Running active version (`<activeDigest>`); your newer edits are not yet activated"* with a direct **"Save & Activate"** button.
   - Input forms, JSON conversion, validation errors (invalid input rejected before starting execution), and async `executionId` return behave identically to built-in Operations.
   - If the Routine declares an in-process-only `inputType` (e.g., `BufferedImage`), the invocation panel honestly reports that direct JSON invocation is unavailable for that input type and directs the author to invoke it from a wrapper Routine that acquires the raster first (`documents.render-pdf-page`, `computer.image.read`, or `computer.screen.capture`).

2. **Routine-Calling-Routine & Nested Call Inspection (`execution.inspect`):**
   - When an outer Routine invokes an inner Routine (`operations().require("inner-routine-id", ...)` or `operations().preferred(Family.class)`) and built-in Operations (including `owner.ask` / `owner.choose`), `Operation.call` (`final`) records every boundary through `RuntimeBindings.observe` (`CALLABLES-TECHNICAL.md`, `APPLICATION-TECHNICAL.md`).
   - Clicking **"Inspect Run"** on the test execution opens the standard **Execution Inspection** console/tree for that `executionId`, displaying:
     - Full `parentCallId` hierarchy across built-ins and nested Routines (`outerRoutine -> innerRoutine -> builtIn`).
     - Both `operationId` (the stable Routine ID or built-in ID) and `implementationId` (showing which Routine or built-in `preferred(Family.class)` resolved to).
     - Pre-mutation entry `input` and exit `output` or thrown `failure` (verbatim exception class/message for missing references, `IllegalArgumentException`, `IOException`, etc.), with explicit **partial/textual** labeling when bounded (`APPLICATION-TECHNICAL.md`).
     - Exact elapsed time (`System.nanoTime()`) per call.
     - Explicitly reported `reportEffect(String)` descriptions scoped to the exact `callId`, and deliberate Routine log entries (plus `<unbound-thread>` marker if an owner-spawned `new Thread` lacked propagated context, `callable-java/REPORT.md` P6c).
   - If the tested Routine calls `owner.ask` or `owner.choose`, the pending question appears in the ordinary dashboard **Interactions** surface (`interaction.pending` / `interaction.reply`) and resumes the waiting call transparently.

3. **Playground Reuse (`STAGE-1.md`, `PRODUCT.md`, `DECISIONS.md`):**
   - **"Open in Playground"** pre-loads `routineId` into the dashboard's Playground using the same invocation and inspection components:
     - **A/B across Routine revisions:** Run input before an edit, `routine.activate` the new version, re-run with identical input, and compare the two `executionId`s side-by-side (returned outcome, nested call tree, durations, reported effects).
     - **A/B Routine vs. Built-in Family Implementation:** Run a custom Routine implementing e.g. `ChooseText` or `SummarizeText` side-by-side against a built-in implementation (`choose.alias`, `text.summarize.extractive`) on the same input.

---

## 6. Reconciliation Items (`APPLICATION-TECHNICAL.md` & `CALLABLES-TECHNICAL.md`)

The following concrete contracts and schema details should be reconciled into their owning documents during design integration:

### 6.1 Reconcile with `APPLICATION-TECHNICAL.md` (IPC Methods, Events & Lifecycle)

1. **Add `routine.list` IPC method (gap in current IPC table):**
   - *Reason:* `operation.list` exposes only active callable definitions. A dashboard reopening after shutdown needs `routine.list` to discover unactivated drafts (`DRAFT_NEVER_ACTIVATED`) and failed drafts (`INVALID_NO_ACTIVE`).
   - *Request:* `{"kind":"request","id":"...","method":"routine.list","params":{}}`
   - *Response `result`:*
     ```json
     {
       "routines": [
         {
           "routineId": "routine.triage-invoices",
           "name": "Triage Invoices",
           "description": "Classifies invoice PDFs and moves matches.",
           "inputType": "escoria.operations.files.DiscoverFilesInput",
           "outputType": "escoria.operations.files.DiscoverFilesResult",
           "familyInterface": null,
           "activationStatus": "ACTIVE_DIFFERS_FROM_SAVED",
           "hasActiveCallable": true,
           "savedMatchesActive": false,
           "errorCount": 0,
           "updatedAt": "2026-11-28T20:50:00Z"
         }
       ]
     }
     ```

2. **Specify concrete `routine.get` response schema:**
   - *Request:* `{"routineId": "<string>"}`
   - *Response `result`:*
     - `routineId`, `name`, `description`, `inputType`, `outputType`, `familyInterface` (nullable), `executeBody` (verbatim string), `savedDigest` (SHA-256 hex), `activationStatus` (5-state enum), `savedMatchesActive` (boolean),
     - `activeCallable` (`null` or `{"operationId", "activeDigest", "activeClassName", "activatedAt", "inputType", "outputType", "familyInterface", "directInputSupported"}`),
     - `generatedSourcePreview` (`{"source", "packageName", "className", "bodyStartLine", "bodyEndLine", "bodyIndentWidth"}`),
     - `diagnostics` (`List<RoutineDiagnostic>`).

3. **Specify concrete `routine.save` request & response schema:**
   - *Request:* `{"routineId": <string|null>, "name": "<string>", "description": "<string>", "inputType": "<fqcn>", "outputType": "<fqcn>", "familyInterface": <fqcn|null>, "executeBody": "<verbatim string>", "compileCheck": true}`
   - *Validation boundary:* Reject unknown types, raw-generic types (`getTypeParameters().length > 0`), parameterized non-reifiable types, or `familyInterface` vs `I`/`O` mismatches as IPC request errors (`INVALID_SIGNATURE`), while `executeBody` compile errors always succeed as a source save (`ok: true`) with `diagnostics`.
   - *Response `result`:* `routineId`, `savedDigest`, `activationStatus`, `hasActiveCallable`, `savedMatchesActive`, `activeCallable`, `generatedSourcePreview`, `diagnostics`.
   - *Decision to confirm:* Confirm whether `routineId` is always core-generated when omitted on first save (`APPLICATION-TECHNICAL.md`), or whether an optional validated `requestedId` slug may be supplied by the author on creation so Routine-to-Routine calls can use memorable IDs.

4. **Add explicit `routine.activate` IPC method & `operation.list.changed` advisory event:**
   - *Request:* `{"routineId": "<string>", "expectedSavedDigest": "<optional sha256>"}`
   - *Behavior:* Compiles saved source with `jdk.compiler`, loads via fresh child `URLClassLoader(parent = appClassLoader)`, validates `Routine` subclass / family / `(RuntimeBindings)` constructor, and registers/replaces `routineId` in the live registry. On compile/load failure, **retains any prior working callable** (`INVALID_PRIOR_ACTIVE_RETAINED`) and returns `activated: false` with remapped diagnostics (never fails the IPC call on a Java compile error).
   - *Response `result`:* `{"routineId", "activated": <boolean>, "activationStatus", "savedMatchesActive", "activeCallable", "diagnostics"}`.
   - *Advisory event:* Emit `operation.list.changed` (same advisory semantics as `execution.changed`) on successful activation so attached views refresh their catalog.
   - *Lifecycle questions to confirm:*
     - Confirm **core startup policy** for `routines/<id>/`: load only Routines previously marked activated (storing an activation manifest/digest per routine) so unactivated drafts are not silently activated on core restart.
     - Reconcile whether Stage 1 includes **`routine.delete` / `routine.deactivate`** (removing an active callable from `operation.list` and/or deleting `routines/<id>/` while letting in-flight calls complete).
     - Reconcile **`core.shutdown`** (and owner-triggered core restart) in `APPLICATION-TECHNICAL.md` as already noted by the `core-ipc` proof.

5. **Extend `operation.list` / callable type discovery metadata for the authoring reference:**
   - Ensure each entry in `operation.list` includes: `operationId`, `name`, `description`, `kind` (`"builtin" | "routine"`), `inputType`, `outputType`, `familyInterface` (nullable), `available` (boolean, with `unavailableReason` for unconfigured optional native/model Operations), and `directInputSupported` (boolean, `false` when `inputType` requires an in-process value like `BufferedImage` with no JSON converter).
   - Add a read-only discovery endpoint (e.g., `callable.types` or a `types` / `families` section on `operation.list`) returning the core's authoritative reifiable types (records + field names/types, enums + constants, scalars, and the concrete family interfaces with their fixed `I`/`O`) so the dashboard never hardcodes a stale copy of Java record definitions.

### 6.2 Reconcile with `CALLABLES-TECHNICAL.md` (Compilation, Diagnostics & Retention)

1. **`RoutineDiagnostic` canonical schema & line-mapping contract:**
   - Reconcile the 10 diagnostic fields (`severity`, `scope`, `code`, `message`, `bodyLine`, `bodyColumn`, `bodyStartOffset`, `bodyEndOffset`, `generatedLine`, `generatedColumn`) and the `BODY` vs. `GENERATED_WRAPPER` vs. `LOAD_VALIDATION` classification rule derived from `callable-java/REPORT.md` P7c.
   - Standardize generator formatting with `bodyIndentWidth = 0` (emitting `execute.body` lines verbatim between `bodyStartLine` and `bodyEndLine`) so both line numbers and column/UTF-16 offsets align 1:1 with the editor buffer without per-line offset math bugs.
2. **Retention policy on invalid activation (`CALLABLES-TECHNICAL.md`, `packaged-routine/RESULT.md`):**
   - `CALLABLES-TECHNICAL.md` leaves retaining a prior working callable on invalid edit optional; `packaged-routine/RESULT.md` demonstrated retaining the prior working callable. Reconcile **retain prior working callable on invalid `routine.activate`** as the standard Stage 1 behavior so a failed edit never unexpectedly breaks unrelated active Routines calling that `routineId`, while surfacing `INVALID_PRIOR_ACTIVE_RETAINED` prominently in the UI.
3. **Authoritative generator package & fixed import list:**
   - Document the exact isolated generated package (e.g., `escoria.routines.generated`) and the exact default imports provided by the Routine class generator in `CALLABLES-TECHNICAL.md` (mirroring `callable-java/REPORT.md` P7b/P7e) so the dashboard's preview and reference match compilation behavior exactly.
4. **Raw-generic & non-reifiable validation consistency:**
   - Confirm `definition.json` persistence and `OperationLookup.require`/`preferred` enforce the same `getTypeParameters().length == 0` and non-`ParameterizedType` checks proven in `callable-java/REPORT.md` P5.
