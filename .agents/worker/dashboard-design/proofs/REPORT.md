# Stage 1 Dashboard — Targeted Candidate Proofs Report (M4)

**Status:** **ALL CANDIDATE PROOFS PASSED** (CP-1, CP-2, CP-3) on Windows 10 x64.  
**Scope:** Resolves the three material Stage 1 dashboard JavaFX 25 engineering uncertainties identified in `../02-javafx-engineering.md` (§4). Full MSI/EXE installer, clipboard, physical mixed-DPI multi-monitor, and end-to-end IPC integration remain out of scope here.

---

## 1. Execution Environment & Resolved Dependencies

| Property | Measured Value |
|---|---|
| **OS** | Microsoft Windows 10 Pro (`10.0.19045`, build `19045`, `amd64`) |
| **CPU** | Intel Core i7-8750H @ 2.20 GHz (6 cores / 12 logical processors) |
| **JDK** | Eclipse Temurin OpenJDK `25.0.5.1+2-LTS` (`C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot`) |
| **Maven** | Apache Maven `3.9.16` (IntelliJ IDEA Ultimate bundled `mvn.cmd`) |
| **OpenJFX Artifacts (Maven Central)** | `org.openjfx:javafx-controls:25.0.5` (`win`), `org.openjfx:javafx-graphics:25.0.5` (`win`), `org.openjfx:javafx-base:25.0.5` (`win`), `org.openjfx:jfx-incubator-richtext:25.0.5` (`win`), `org.openjfx:jfx-incubator-input:25.0.5` (`win`) |
| **Initial `%USERPROFILE%\.m2` Cache** | `org.openjfx` was absent prior to running `pom.xml`; Maven Central resolved and downloaded all `25.0.5` POMs and `win` classifier modular JARs cleanly. |

---

## 2. Reproduction & Commands Executed

From `v:\SCVRI\Documents\GitHub\escorIA\.agents\worker\dashboard-design\proofs\`:

```powershell
powershell -ExecutionPolicy Bypass -File .\run.ps1
```

Pass `-KeepImages` to retain the generated `target\jlink-*` runtime images after verification. Pass `--interactive` directly to any of the three proof `Application` main classes (`Cp1CodeAreaProofApp`, `Cp2TreeTableProofApp`, `Cp3ValueEditorOverlayProofApp`) to keep its JavaFX window open for manual inspection.

| Step | Command Summary | Exit Code |
|---|---|---|
| Maven build | `mvn.cmd -B clean package` | `0` (5.391 s, 0 compiler warnings) |
| CP-1 (Maven module-path) | `java --enable-native-access=javafx.graphics --module-path <app+win-jars> -m escoria.dashboard.proofs/escoria.proofs.cp1.Cp1CodeAreaProofApp` | `0` |
| `jlink` frontend (`CodeArea`) | `jlink --module-path <jmods>;<jlink-modules> --add-modules java.base,javafx.controls,jfx.incubator.richtext,jfx.incubator.input ...` | `0` |
| `jlink` frontend (`TextArea` baseline) | `jlink --module-path <jmods>;<jlink-modules> --add-modules java.base,javafx.controls ...` | `0` |
| `jlink` CP-1 runnable image | `jlink --module-path <jmods>;<jlink-modules> --add-modules escoria.dashboard.proofs,java.base,javafx.controls,jfx.incubator.richtext,jfx.incubator.input,java.compiler,jdk.compiler ...` | `0` |
| CP-1 inside `jlink` image (`JAVA_HOME` unset) | `target\jlink-cp1-image\bin\java.exe --enable-native-access=javafx.graphics -m escoria.dashboard.proofs/escoria.proofs.cp1.Cp1CodeAreaProofApp` | `0` |
| CP-2 (Maven module-path) | `java --enable-native-access=javafx.graphics --module-path <app+win-jars> -m escoria.dashboard.proofs/escoria.proofs.cp2.Cp2TreeTableProofApp` | `0` |
| CP-3 (Maven module-path) | `java --enable-native-access=javafx.graphics --module-path <app+win-jars> -m escoria.dashboard.proofs/escoria.proofs.cp3.Cp3ValueEditorOverlayProofApp` | `0` |

---

## 3. Candidate Proof Results

### CP-1: `CodeArea` (`jfx.incubator.richtext:25.0.5`) + `jdk.compiler` Line Mapping + `jlink` Packaging

**Files:** `src/main/java/escoria/proofs/cp1/{RoutineCompiler.java,DiagnosticMapping.java,Cp1CodeAreaProofApp.java}`

1. **In-process compilation & exact body diagnostic mapping (Case A):**
   - `RoutineCompiler` wraps a 35-line `execute` body in `escoria.routines.generated.Routine_Proof01` with `bodyIndentWidth = 0`, computing exact generation geometry: `bodyStartLine = 18`, `bodyEndLine = 52`, `bodyStartCharOffset = 408`.
   - Deliberate error on body line 32 (`String broken = normalized.nonExistentMethod(42);`) reported by `jdk.compiler` at generated line `49`:
     - Mapped to `scope = BODY`, `bodyLine = 32`, `bodyColumn = 27`, `bodyStartOffset = 1229`, `bodyEndOffset = 1257`, `spanSnippet = "normalized.nonExistentMethod"`.
     - `CodeArea` (`setLineNumbersEnabled(true)`, `setHighlightCurrentParagraph(true)`, custom `SyntaxDecorator` + `rightDecorator` error gutter) jumped caret via `codeArea.select(TextPos.ofLeading(31, 26))` to `TextPos{index=31, offset=26, charIndex=26, leading=true}` across `35` paragraphs, and `JavaDiagnosticSyntaxDecorator` recorded `HighlightRecord[paragraphIndex=31, localStart=16, localLength=28, snippet=normalized.nonExistentMethod]`.
2. **Out-of-body / closing-brace diagnostics (Cases B1 & B2):**
   - **B1 (unclosed `{` in body):** `javac` reported `reached end of file while parsing` at `generatedLine = 21` (`bodyEndLine = 19`). Classified as `scope = GENERATED_WRAPPER` with `bodyLine = null`, preserving `generatedLine = 21` rather than clamping to body line 1 or last body line.
   - **B2 (invalid header return type `MissingReturnType`):** `javac` reported `cannot find symbol` at `generatedLine = 13` (`bodyStartLine = 18`). Classified as `scope = GENERATED_WRAPPER` with `bodyLine = null`, `generatedLine = 13`.
3. **Valid compile + child `URLClassLoader` invocation (Case C):**
   - Valid `execute` body compiled with 0 diagnostics, loaded through child `URLClassLoader`, and returned `"OK:ESCORIA"`.
4. **`jlink` packaging & engineering findings:**
   - **Empty Maven POM-wrapper JARs:** `maven-dependency-plugin` resolves both empty platform-neutral JARs (e.g., `javafx-base-25.0.5.jar`, 302 bytes, `Automatic-Module-Name: javafx.baseEmpty`) and populated classifier JARs (`*-win.jar`). Filtering `jlink --module-path` to the `*-win.jar` modular JARs allows `jlink` to link cleanly with exit code `0` directly from Maven Central artifacts (no external SDK download needed).
   - **Image sizes & module graph:**
     - `javafx.controls` baseline (`java.base,javafx.controls`): **56.00 MB** (`javafx.graphics` itself pulls `java.desktop`, `java.datatransfer`, `java.prefs`, `java.xml`, `jdk.unsupported`).
     - `javafx.controls` + `jfx.incubator.richtext` + `jfx.incubator.input`: **56.27 MB** (**+0.27 MB** delta; no new JDK modules beyond what `javafx.graphics` already pulls).
     - Runnable CP-1 image (`escoria.dashboard.proofs` + `jdk.compiler` + `javafx.controls` + `jfx.incubator.*`): **69.77 MB**. Launching `target\jlink-cp1-image\bin\java.exe` with `JAVA_HOME` unset ran all CP-1 assertions (`CP1_JAVA_HOME=...target\jlink-cp1-image`, `CP1_JDK_COMPILER_AVAILABLE=true`, `JLINK_CP1_RUN_EXIT=0`).
   - **Incubator API findings:**
     - JVM emits two stderr lines at startup: `WARNING: Using incubator modules: jfx.incubator.richtext` and `jfx.incubator.input`.
     - `RichParagraph.Builder.addHighlight(int start, int length, ...)` and `addWavyUnderline(int start, int length, ...)` take **`(start, length)`** (verified via `javap -c`), not `(start, end)`.
     - **Decision:** Keep `jfx.incubator.richtext.CodeArea` as the preferred Stage 1 Routine editor wrapped behind the `RoutineBodyEditor` interface (`02-javafx-engineering.md` §3), retaining `TextArea` as an easy drop-in fallback if future OpenJFX upgrades break incubator APIs.

---

### CP-2: Virtualized `TreeTableView` + Coalesced FX Updates + Bounded Detail Pane

**Files:** `src/main/java/escoria/proofs/cp2/{CallObservationNode.java,UpdateCoalescer.java,Cp2TreeTableProofApp.java}`

1. **Tree scale, `<unbound-thread>` handling, and fixed virtualization:**
   - Populated `TreeTableView<CallObservationNode>` (`setFixedCellSize(28.0)`, `CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN`) with **1,030 initial nodes** (4 multi-level execution trees of depth 4 + 6 explicit `<unbound-thread>` top-level items with `parentCallId = null`) and **56,398-char** (~55 KB) JSON payloads on nodes.
   - Cell factories render single-line metadata previews only; full payload inspection uses a separate bounded `CallDetailInspectorPane` capping initial `TextArea` rendering at **4,096 chars** with an explicit `PARTIAL TEXT — showing 4,096 of 56,398 UTF-16 chars` banner.
2. **Coalesced off-FX-thread burst measurement:**
   - 4 background platform threads submitted **600 concurrent updates** (400 in-place status/outcome updates + 180 nested child additions + 20 `<unbound-thread>` top-level additions) into `UpdateCoalescer` (`60 ms` batch window using `ConcurrentLinkedQueue` + `AtomicBoolean` + `Platform.runLater`).
   - **Measured metrics:**
     - `CP2_INITIAL_NODES`: `1030` → `CP2_FINAL_NODES`: `1230` (including `26` `<unbound-thread>` top-level nodes)
     - `CP2_UPDATES_SUBMITTED`: `600` | `CP2_UPDATES_DRAINED`: `600`
     - `CP2_FX_RUNNABLES`: **`4`** (`CP2_COALESCING_RATIO`: **`150.00x`**)
     - `CP2_BURST_ELAPSED_MS`: `382 ms` | `CP2_TOTAL_FX_APPLY_MS`: **`5.88 ms`** across all 4 FX batches
     - `CP2_FX_PULSES_OBSERVED`: `7` | `CP2_MAX_FX_PULSE_GAP_MS`: `144.00 ms`
     - `CP2_FIXED_CELL_SIZE`: `28.0` | `CP2_DETAIL_PREVIEW_CHARS`: `4096`
     - Zero uncaught exceptions; programmatic `scrollTo(650)` and selection of a 56,398-char node updated the bounded detail pane cleanly.

---

### CP-3: Recursive `ValueEditor` Controls + `ImageView`/`Canvas` OCR Overlay Scaling

**Files:** `src/main/java/escoria/proofs/cp3/{SampleInputs.java,ValueEditor.java,ValueEditors.java,OcrOverlayPane.java,Cp3ValueEditorOverlayProofApp.java}`

1. **Recursive `ValueEditor<T>` assertions (`SampleInvocationInput`):**
   - **`Optional<String>`:** Unchecked → `Optional.empty()`; checked with empty text field → `Optional.of("")`; checked with `"UTF-8"` → `Optional.of("UTF-8")`. Absent vs. present-empty are cleanly distinct.
   - **`BigDecimal` `TextFormatter`:** Intermediate typing `"12."` was accepted by the field buffer (`text == "12."`, `valid == false`) without throwing or corrupting the committed model value (`"0.75"`); committing `"12.50"` updated the model to exact `BigDecimal("12.50")` (`toPlainString().equals("12.50")`).
   - **`List<TagEntry>`:** Dynamic `Add` (2 → 3 items) and `Remove` (3 → 2 items) updated the parent `SampleInvocationInput` cleanly inside a single outer `ScrollPane`.
   - **`Map<String, Long>`:** Adding duplicate key `"invoice"` invalidated both `MapStringLongEditor` and the root `SampleInvocationInputEditor` (`error = "Duplicate key: 'invoice'"`); renaming the key to `"subtotal"` restored `valid = true` with `subtotal = 99L`.
   - **`Path`:** Direct edit to `C:\escoria\samples\page2.png` validated syntax and updated `DocumentSpec.sourcePath()` alongside the `Browse...` (`FileChooser`) button.
2. **`ImageView` / `Canvas` OCR overlay scaling (`800×600` `WritableImage`, zero `javafx.swing` / `java.desktop` imports in CP-3):**
   - Verified across three container aspect ratios (`400×300`, `960×600`, and `500×700`) with known OCR boxes `Box 1 (100, 80, 200, 60)` and `Box 2 (450, 320, 250, 140)`:

   | Container Size | Measured Scale | Measured `ImageView` Bounds `(x, y, w, h)` | Box 1 Viewport `(x, y, w, h)` | Box 2 Viewport `(x, y, w, h)` |
   |---|---|---|---|---|
   | `400 × 300` | `0.5000` | `(0.00, 0.00, 400.00, 300.00)` | `(50.00, 40.00, 100.00, 30.00)` | `(225.00, 160.00, 125.00, 70.00)` |
   | `960 × 600` | `1.0000` | `(80.00, 0.00, 800.00, 600.00)` | `(180.00, 80.00, 200.00, 60.00)` | `(530.00, 320.00, 250.00, 140.00)` |
   | `500 × 700` | `0.6250` | `(0.00, 163.00, 500.00, 375.00)` | `(62.50, 213.00, 125.00, 37.50)` | `(281.25, 363.00, 156.25, 87.50)` |

   - **Important layout detail discovered during proof:** At `500×700`, analytical centering gives `offsetY = (700 - 375) / 2 = 162.50`, whereas JavaFX `StackPane` (`snapToPixel = true` by default) snaps `ImageView` to `minY = 163.00`. Reading `imageView.getBoundsInParent()` when laid out keeps `OcrOverlayPane`'s `Canvas` overlay within `0.00 px` (`< 1e-6`) of the rendered image and round-trips `viewportToImage(imageToViewport(box))` within `1e-6`.

---

## 4. Honest Limitations

1. **Automated vs. manual visual inspection:** All three proofs executed real JavaFX `Stage`/`Scene` rendering in an interactive Windows desktop session and closed via `Platform.exit()` after automated assertions; subjective visual aesthetics (font anti-aliasing, scrollbar polish, interactive drag/hover feel) were not manually graded via screenshots here (`--interactive` is available for manual inspection).
2. **Single-host Windows test:** Verified on one Windows 10 Pro x64 machine at a single display DPI; mixed-DPI multi-monitor moves, Linux/macOS, and `jpackage` MSI/EXE installers are out of scope for M4.
3. **Simulated async burst & standalone Routine class:** CP-2's 600-update burst is generated in-process rather than over loopback TCP/NDJSON, and CP-1 compiles a standalone `escoria.routines.generated` class against `java.base` rather than the full Stage 1 core `Routine` module.
4. **Incubator lifecycle caveat:** `jfx.incubator.richtext` and `jfx.incubator.input` are incubating modules in OpenJFX 25 (`WARNING: Using incubator modules`), so keeping `CodeArea` behind a `RoutineBodyEditor` interface remains important for future JavaFX LTS upgrades.
