# Investigation 2 — JavaFX 25 Engineering

**Scope and basis:** Evaluates standard JavaFX 25 LTS facilities, focused Maven dependencies, presentation-component modularity boundaries, and remaining targeted candidate proofs for escorIA's Stage 1 dashboard. Grounded in [TECHNOLOGY.md](../../../documentation/design/TECHNOLOGY.md) (§11), [APPLICATION-TECHNICAL.md](../../../documentation/design/APPLICATION-TECHNICAL.md), [CALLABLES-TECHNICAL.md](../../../documentation/design/CALLABLES-TECHNICAL.md), [STAGE-1.md](../../../STAGE-1.md), [READINESS.md](../../../documentation/design/READINESS.md), [DECISIONS.md](../../pm-peer/stage1/DECISIONS.md), [DRIFT.md](../../DRIFT.md), and the `#19` / `#38` proof reports. Does not prescribe navigation/UX structure, Stage 2 visual polish, or changes to shared core/IPC/callable contracts.

---

## 1. Standard JavaFX 25 LTS Facilities

The selected stack ([TECHNOLOGY.md](../../../documentation/design/TECHNOLOGY.md) §11) fixes **Java 25 LTS (HotSpot)** + **JavaFX** + **Maven** + **`jlink` / `jpackage`**. OpenJFX 25 LTS (`org.openjfx:*:25` / `25.0.5` on Maven Central; Gluon SDK `25.0.5.1` verified on Windows 10 in `#19`) requires `--release 23`+ (JDK 25 satisfies this), removes the legacy `--sun-misc-unsafe-memory-access=allow` flag requirement, and adds CSS media feature queries (`JDK-8345348`), multi-line `TextArea` prompt text (`JDK-8335547`), `Text`/`TextFlow` layout geometry APIs (`JDK-8341670`, `JDK-8357594`), and the incubating `jfx.incubator.richtext` module.

### 1.1 Modular Reusable Presentation Components and View Boundaries

| Mechanism | Engineering characteristics | Fit for Stage 1 Dashboard |
| --- | --- | --- |
| **Programmatic Java `Region` composites** (e.g., `BorderPane`/`VBox`/`GridPane` subclasses or view controllers exposing `Region getRoot()`) | Zero reflection, full compile-time type checking, trivial constructor dependency injection of typed state/callbacks, straightforward generic parameter binding (`ValueEditor<T>`), no `javafx.fxml` module needed. | **Primary choice** for dynamic forms, nested inspection panels, Playground comparisons, and reusable sub-views. |
| **FXML (`javafx.fxml`)** (`FXMLLoader`, `fx:root`, `ControllerFactory`) | Separates static layout XML from controller code, but adds runtime reflection (`opens ... to javafx.fxml` in JPMS), stringly-typed `fx:id` wiring, `javafx.fxml` module weight, and friction for dynamically generated record/list/map forms. | **Optional / limited.** Only worthwhile for static boilerplate shells if desired; programmatic `Region` components are cleaner and faster to refactor in Stage 1. |
| **Custom `Control` + `SkinBase<C>`** | Supports CSS `-fx-skin` swapping, `CssMetaData` styleable properties, and pseudo-classes (`PseudoClass`). Higher boilerplate (`Control`, `Skin`, behavior/input handling). | **Selective.** Reserve for reusable UI primitives that genuinely need custom skinning/CSS pseudo-classes; use lightweight composite `Region` components for domain views. |

**CSS separation for Stage 2 refinement:**
- Attach semantic style classes (`getStyleClass().add("...")`) and custom `PseudoClass` states (e.g., `active`, `stale`, `error`, `pending`) on structural nodes in Java.
- Keep colors, typography, spacing, padding, and borders in external `.css` stylesheets loaded via `Scene.getStylesheets()` / `Parent.getStylesheets()` (and optionally `Application.setUserAgentStylesheet(...)`).
- Avoid hardcoded inline `node.setStyle(...)` in component logic, except where values are inherently data-driven at runtime (e.g., user-controlled companion opacity or dynamic highlight colors not represented as fixed severity classes).
- Note JavaFX 25 `StageStyle.EXTENDED` + `HeaderBar` (`JDK-8313424`) is a **preview** feature; Stage 1 should stay on standard `StageStyle.DECORATED` for the dashboard (and `StageStyle.TRANSPARENT` as already proven in `#19` for the future companion boundary).

### 1.2 Structured Value Forms and Editors

Per [APPLICATION-TECHNICAL.md](../../../documentation/design/APPLICATION-TECHNICAL.md) (§ "Local TCP/JSON exchanges"), `operation.list` advertises supported invocation inputs, and `operation.invoke.arguments.input` carries JSON-compatible values converted by the core against the selected registration's Java input type—reporting unsupported types honestly rather than silently coercing. Standard JavaFX 25 controls map cleanly to a small, composable `ValueEditor<T>` hierarchy:

| Java / JSON-compatible type | Recommended JavaFX 25 composition | Engineering notes |
| --- | --- | --- |
| **Java `record` / structured object** | Recursive `GridPane` or `VBox` field-row container delegating each component field to a child `ValueEditor<?>` | Derives directly from `operation.list` field metadata; keeps arbitrary nesting clean inside `TitledPane` or collapsible sections without inventing a custom DSL. |
| **`List<T>`** | Dynamic row list (`VBox` of indexed item rows + `Add` / `Remove` / optional reorder buttons) or inline `ListView` | Avoid nesting `ScrollPane` inside `ScrollPane`; prefer a single outer form `ScrollPane` with expandable `VBox` rows for bounded invocation inputs. |
| **`Map<K, V>`** | Key-value row editor (`VBox` of `KeyEditor` + `ValueEditor` + `Remove`, plus `Add entry`) | Validate duplicate keys inline before enabling submit; emit deterministic JSON object/entry list matching the core contract. |
| **`Path` / `File`** | `HBox` (`TextField` + `Browse...` button triggering `FileChooser` / `DirectoryChooser`, plus optional drag-over `DragEvent` path drop) | Keep `TextField` directly editable so owners can paste Windows paths or UNC/env-expanded strings without forcing modal dialogs. |
| **`BigDecimal` / numeric types** | `TextField` + `TextFormatter<BigDecimal>` with custom `StringConverter<BigDecimal>` and filter | **Critical:** `TextFormatter` separates raw typing buffer from committed typed `valueProperty()`, preventing invalid intermediate keystrokes (e.g., `"12."`, `"-"`) from corrupting the model or throwing on blur. |
| **`Enum`** | `ComboBox<E>` (or `ChoiceBox<E>` for very small fixed sets) with `StringConverter<E>` | Preserve enum constant identity separate from optional display label. |
| **`Optional<T>`** | Explicit presence toggle (`CheckBox` / `ToggleButton`) paired with an inner `ValueEditor<T>` whose disable/visibility binds to presence | **Critical:** distinguishes `Optional.empty()` (omitted/`null`) from a present empty string `""` or `0`. |
| **`boolean` / multiline `String`** | `CheckBox` for boolean; `TextField` for single-line / `TextArea` (or expandable modal/inline toggle) for multiline text | `TextArea` supports multi-line prompt text natively in JavaFX 25 (`JDK-8335547`). |
| **Unsupported / non-JSON-convertible type** | Read-only explanatory indicator (`Label` displaying the declared Java type and non-direct-invocability reason) | Enforces `APPLICATION-TECHNICAL.md`: never silently coerce or accept untrusted class names over IPC. |

### 1.3 Text and Code Editing (Java `execute` Body, Line Numbers, Diagnostics)

[CALLABLES-TECHNICAL.md](../../../documentation/design/CALLABLES-TECHNICAL.md) requires editing the Java `execute` method body (verbatim persistence, separate from the generated surrounding class), presenting `javac` diagnostics, and distinguishing saved vs. active callable definitions.

- **Standard `javafx.scene.control.TextArea`:**
  - *Strengths:* Zero extra dependencies, built-in `UndoManager` (`Ctrl+Z`/`Ctrl+Y`), reliable IME/clipboard/UTF-8 behavior (verified on Windows in `#19` `javafx-windows`).
  - *Limits:* No built-in line-number gutter, no syntax highlighting, no per-line/per-span diagnostic underlines or background error highlighting, no native `(line, column)` API (requires manual offset↔line/column translation over `getText()`), and programmatic scroll-to-line relies on `scrollTop` / `positionCaret` + `selectRange` heuristics that can misalign with wrapped lines.
- **OpenJFX 25 Incubator `jfx.incubator.richtext.CodeArea` (`org.openjfx:jfx-incubator-richtext:25.0.5`):**
  - *Strengths:* Official OpenJFX virtualized paragraph-based code editor (`CodeArea` extends `RichTextArea`, backed by `CodeTextModel`). Natively provides `setLineNumbersEnabled(true)` (via internal `LineNumberDecorator` on `leftDecorator`), `setHighlightCurrentParagraph(true)`, built-in `undo()`/`redo()`, `TextPos(paragraphIndex, offset)` + `Marker` (auto-tracking edit-shifted positions), `SyntaxDecorator` returning `RichParagraph`, and `RichParagraph.Builder.addHighlight(...)` with CSS highlight support added in JavaFX 25 (`JDK-8355774`). Custom error/diagnostic markers can use `rightDecorator` (`SideDecorator`) or replace `leftDecorator` with a combined line-number + diagnostic-gutter `SideDecorator` (since `CodeArea` reserves `leftDecorator` when `setLineNumbersEnabled(true)` is active).
  - *Trade-off:* `jfx.incubator.*` is an incubating module whose API may evolve in future OpenJFX releases, and `CodeArea` does not ship a built-in Java lexer—a small token/regex `SyntaxDecorator` (~150–250 lines for Java keywords, strings, comments, numbers, and diagnostic highlights) is needed.
- **Compiler diagnostic line-offset mapping (editor-agnostic requirement):**
  - `CALLABLES-TECHNICAL.md` generates a complete `.java` compilation unit around the owner's `execute` body (package/imports/class declaration/constructor/`@Override` method signature prologue + body + closing braces). `javac` `Diagnostic` line/column numbers refer to that generated unit.
  - The core should either report body-relative line/column coordinates alongside raw generated-unit coordinates, or supply the exact prologue line count and prologue column indentation in `routine.get`/`routine.save` diagnostic payloads.
  - The editor maps diagnostics where `generatedLine` falls inside `[prologueLines + 1, prologueLines + bodyLineCount]` directly to body `(line, column)` for gutter markers, highlights, and click-to-jump; diagnostics outside that range (e.g., invalid declared signature/family interface or missing import) must be surfaced explicitly as declaration/header diagnostics rather than clamped to line 1 or last line of the body.

### 1.4 Trees, Tables, and Structured Inspection

`APPLICATION-TECHNICAL.md` and `CALLABLES-TECHNICAL.md` expose top-level `Execution` records, nested `CallObservation` trees (`callId`, `parentCallId`, operation/implementation ID, entry input, exit output or failure, elapsed duration, explicit `reportEffect` entries, deliberate logs), and `operation.list` / `interaction.pending` / Playground datasets.

- **`TreeTableView` vs `TreeView` + Detail Pane:**
  - `TreeTableView<CallNode>` naturally aligns hierarchy (nested `CallObservation` parent-child tree) with aligned columns (Operation/impl, status, duration, summary input/output, effect count).
  - `TableView<T>` fits flat lists (recent executions, pending owner interactions, Operation catalog, Playground run comparison table).
  - `TreeView` is simpler when only a single tree label/badge per node is needed alongside a master-detail inspector.
- **Virtualization and Large Text/JSON Payloads (Critical JavaFX Pitfall):**
  - JavaFX's `VirtualFlow` computes scrollbars and layout efficiently **only with fixed row heights** (`setFixedCellSize(double)`). Allowing cells with wrapped multiline `Label`s or large JSON payloads to dynamically resize rows forces `VirtualFlow` to measure variable heights across rows, causing severe scroll stutter and layout thrashing.
  - **Recommended pattern:** Enforce `setFixedCellSize(...)` (e.g., 26–32 px) on `TreeTableView`/`TableView`; render single-line clamped previews in reusable cell factories (using lightweight `javafx.scene.text.Text` or `Label`, resetting `setText(null)`/`setGraphic(null)` when `empty == true`); and inspect full structured JSON/text arguments, results, stack traces, and reported effects in a separate detail pane (e.g., read-only virtualized `CodeArea`/`TextArea` or collapsible JSON `TreeView`) with explicit truncation/lazy formatting for multi-megabyte payloads.
  - Use `TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN` / `TreeTableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN` to avoid phantom horizontal scrollbars.

### 1.5 Images, Overlays, Diffs, and Charts

Evidence from `#38` (`windows-proof/REPORT.md`) confirms real Stage 1 capabilities that produce `BufferedImage`/raster captures, OCR TSV bounding boxes, matching/retrieval scores, and timings:

- **Images and OCR Bounding-Box Overlays:**
  - **IPC / module boundary:** Because the core and dashboard are separate JVM processes (`APPLICATION-TECHNICAL.md`), AWT `BufferedImage` objects do not cross TCP/JSON. Having the core expose raster artifacts as PNG/JPEG file paths or byte streams lets the JavaFX dashboard load them natively via `javafx.scene.image.Image` (`InputStream` or `file:` URI) **without** pulling `javafx.swing` or `java.desktop` into the dashboard `jlink` image. (If an in-process `BufferedImage` were ever needed in a future module, `PixelBuffer<IntBuffer>` backed by `BufferedImage.TYPE_INT_ARGB_PRE` avoids `SwingFXUtils`/`javafx.swing`, though `java.desktop` would still be required for `BufferedImage`.)
  - **Overlay geometry:** Wrap `ImageView` (with `setPreserveRatio(true)`) inside a `Pane`/`StackPane` alongside a transparent `Canvas` (or `Group` of `Rectangle`/`Text` nodes for interactive click/hover selection of individual OCR word boxes). Compute the rendered viewport rectangle from `ImageView.getBoundsInParent()` and scale normalized or pixel-space TSV bounding boxes by `scaleX = renderedWidth / image.getWidth()`, `scaleY = renderedHeight / image.getHeight()` with `viewportOffset` so overlays stay exact across window resizing and HiDPI scaling.
- **Line Diffs (Playground comparison & Saved-vs-Active Routine body diff):**
  - Standard JavaFX has no built-in diff control. Compute line/intra-line deltas via a pure-Java Myers diff library (`java-diff-utils`, or a minimal ~80-line LCS line-diff utility if avoiding automatic modules in `jlink`), and render side-by-side or unified diffs in a fixed-cell-height `ListView<DiffRow>` (for large files, preserving virtualization) or `TextFlow` (for short snippets) using CSS classes for added/deleted/changed lines.
- **Charts (`javafx.scene.chart`):**
  - Built-in `BarChart`, `LineChart`, and `ScatterChart` handle bounded Stage 1 Playground comparisons (e.g., execution durations across implementations, retrieval similarity scores, word/token counts).
  - **Performance rules:** Always call `chart.setAnimated(false)` on live/repeatedly updated charts to prevent timeline/layout churn on the FX thread; reuse `XYChart.Series`/`XYChart.Data` instances when updating in place; avoid attaching `Tooltip` nodes to large point counts (hundreds/thousands); and fall back to `Canvas` only if plotting thousands of continuous points.

### 1.6 Concurrency and IPC Integration

Per `APPLICATION-TECHNICAL.md` (lines 33, 65) and `#19` (`core-ipc/REPORT.md`), the dashboard communicates over local loopback TCP using UTF-8 NDJSON (`one JSON object per newline`), with out-of-order request correlation and advisory server-push events:

- **Off-FX-thread socket I/O:**
  - Run a dedicated virtual (or platform) socket reader thread (`BufferedReader.readLine()`) and a single serialized writer thread draining a bounded `BlockingQueue<String>` (matching `#19` `core-ipc`). Never perform `Socket` connect, `hello` handshake, read, or write on the JavaFX Application Thread.
  - Correlate outbound `request` IDs via `ConcurrentHashMap<String, CompletableFuture<JsonResponse>>` with explicit request timeouts and failure completion on socket disconnect.
- **`Platform.runLater` coalescing and throttling:**
  - High-frequency `execution.changed` events or rapid observation bursts must not enqueue unbounded individual `Platform.runLater(...)` runnables (which can starve input/paint pulses on the FX Application Thread).
  - Coalesce dirty state or incoming event batches in thread-safe buffers (`ConcurrentLinkedQueue` + `AtomicBoolean scheduled`), scheduling at most one `Platform.runLater` drain per batch, or flushing UI view-models on a bounded interval (e.g., 50–100 ms `Timeline` / `AnimationTimer` tick when dirty).
- **Cancellation, detachment, and shutdown lifecycle:**
  - Closing the dashboard (`Stage.setOnCloseRequest` / `Application.stop()`) must cancel only client-side UI background tasks (`javafx.concurrent.Task` / `CompletableFuture` polling or image decoding), close the TCP socket cleanly, and terminate the dashboard JVM—**never** sending `core.shutdown` or cancelling running core executions unless the owner explicitly invokes a core-stop action.
  - On reattachment (`hello` succeeded), query authoritative state (`operation.list`, `execution.list`, `interaction.pending`, and inspected executions) via IPC rather than assuming missed events can be replayed.

---

## 2. Focused Dependencies Comparison

All Maven coordinates, versions, licenses, and JPMS descriptors below were verified via Maven Central / OpenJFX documentation (`search_web`) against Java 25 LTS.

| Candidate | Verified Maven Central Coordinates & Version | License | JPMS / `jlink` / `jpackage` Compatibility | Footprint & Transitives | Maintenance & Recommendation for Stage 1 |
| --- | --- | --- | --- | --- | --- |
| **Zero-extra-dep OpenJFX 25** (`javafx-controls`, `javafx-graphics`, `javafx-base`; optional `javafx-fxml`) | `org.openjfx:javafx-controls:25.0.5` (Gluon SDK `25.0.5.1` tested in `#19`) | GPLv2 + Classpath Exception | **Native JPMS modules** (`javafx.controls`, etc.). Full `jlink`/`jpackage` support using OpenJFX `jmods` or `org.openjfx:javafx-maven-plugin:0.0.8`. | Baseline (~JavaFX native libs already required by stack). Avoid `javafx.swing` unless `BufferedImage` bridging is unavoidable (pulls `java.desktop`). | **Active (LTS).** Baseline for all controls, layouts, `ImageView`/`Canvas`, charts, `TableView`/`TreeTableView`. Use `TextArea` only as fallback if `CodeArea` is not chosen. |
| **OpenJFX 25 `jfx.incubator.richtext`** (`CodeArea` / `RichTextArea`) | `org.openjfx:jfx-incubator-richtext:25.0.5` + `org.openjfx:jfx-incubator-input:25` | GPLv2 + Classpath Exception | **Native JPMS modules** (`requires jfx.incubator.richtext;`, `requires jfx.incubator.input;`). Links cleanly with `jlink` alongside OpenJFX 25 modules. | Small; zero third-party transitive dependencies outside OpenJFX. | **Active (OpenJFX 25).** **Preferred code editor candidate** for Java `execute` editing (built-in line numbers, `SyntaxDecorator`, paragraph highlights, `TextPos`/`Marker`). Caveat: incubating API may evolve across major JavaFX releases—isolate behind an editor interface. |
| **RichTextFX** | `org.fxmisc.richtext:richtextfx:0.11.7` (Nov 2025) | BSD-2-Clause | **Friction with `jlink`:** Standard Maven Central JAR uses `Automatic-Module-Name: org.fxmisc.richtext` (no `module-info.class`), which `jlink` rejects without `moditect` patching. Only the GitHub-released `richtextfx-fat` JAR ships `module-info.class`. | Pulls 4 legacy FXMisc transitives (`flowless`, `reactfx`, `undofx`, `wellbehavedfx`). | Maintained for JavaFX compatibility fixes (`0.11.7`), but underlying FXMisc transitives are mostly legacy/inactive. **Skip** in favor of `jfx.incubator.richtext` unless a targeted proof finds an incubator blocker. |
| **ControlsFX** | `org.controlsfx:controlsfx:11.2.7` (Nov 2026) | BSD-3-Clause | Explicit module `org.controlsfx.controls`, **but requires `--add-opens` / `--add-exports`** to `javafx.graphics`/`javafx.controls`/`javafx.base` internals (`com.sun.javafx.*`) in `jlink`/`jpackage` launcher JVM args. | ~1.4 MiB single JAR; couples to internal JavaFX skins across upgrades. | Active, **not recommended** for Stage 1 baseline—adds internal-API JVM flags and skin fragility without solving a gap standard controls cannot cover cleanly. |
| **java-diff-utils** | `io.github.java-diff-utils:java-diff-utils:4.18` | Apache-2.0 | Pure Java (zero JavaFX dep), **but ships `Automatic-Module-Name: io.github.java-diff-utils`** (no `module-info.class`). Needs `moditect` module-info injection or classpath/`jpackage` non-linked app jar if strict `jlink` linking is enforced. | Tiny single JAR, zero transitive dependencies. | Active. Useful for Myers/inline diffs in Playground & Routine comparisons; alternatively, a ~80-line pure-Java LCS line-diff helper avoids automatic-module `jlink` friction altogether. |
| **FormsFX** | `com.dlsc.formsfx:formsfx-core:11.6.0` | Apache-2.0 | Java 11+ / JavaFX 17+ baseline. | Extra form DSL & validation wrapper. | **Not needed** for Stage 1; custom typed `ValueEditor<T>` builders map directly to `operation.list` metadata and Java records/`Optional`/`BigDecimal` with less abstraction overhead. |
| **AtlantaFX** *(deferred to Stage 2)* | `io.github.mkpaz:atlantafx-base:2.1.0` (note: `3.0.0` targets JavaFX 27+) | MIT | Native JPMS (`atlantafx.base`). | CSS/theme stylesheet pack (~single JAR). | **Defer to Stage 2.** Visual polish is out of Stage 1 scope; keeping Stage 1 CSS-separated allows dropping in `atlantafx-base:2.1.0` later via `setUserAgentStylesheet` with zero logic changes. |
| **Ikonli** *(deferred / optional)* | `org.kordamp.ikonli:ikonli-javafx:12.4.0` (+ icon pack) | Apache-2.0 | Native JPMS (`org.kordamp.ikonli.core`, `org.kordamp.ikonli.javafx`), relies on `ServiceLoader` (`requires` per icon pack in `module-info.java` for `jlink`). | Core + font pack `.ttf` resources. | Optional for Stage 2 polish; standard JavaFX `SVGPath` or crisp text/Unicode indicators suffice for Stage 1. |
| **JSON client parsing** (if not reusing zero-dep helper) | `tools.jackson.core:jackson-databind:3.3.0` (native JPMS) or `com.fasterxml.jackson.core:jackson-databind:2.23.0` | Apache-2.0 | Jackson 3.x (`tools.jackson.core`) ships native `module-info.class` (Java 17+) and works cleanly with `jlink`. | ~1.5–2 MiB across core/annotations/databind vs zero-dep `MiniJson`-style parser proven in `#19` `core-ipc`. | Either a shared zero-dependency RFC-8259 parser/serializer (already proven in `#19`) or Jackson 3 (`3.3.0`) works cleanly with `jlink`; keep JSON framing abstracted behind the IPC client interface. |

---

## 3. Modularity and Extensibility Boundary

To keep Stage 1 presentation components replaceable for Stage 2 visual refinement and enable future companion reuse of core/session models without coupling companion UI into Stage 1:

1. **Zero-JavaFX Core Client & Session Layer (`escoria.client` / non-UI package):**
   - Owns the loopback TCP/NDJSON transport, `hello` handshake, request correlation, reconnect state resynchronization, and immutable Java snapshot/DTO types (`OperationDescriptor`, `RoutineDraftState`, `ExecutionSummary`, `CallObservation`, `PendingInteraction`, `DiagnosticItem`).
   - **Hard rule:** Zero `javafx.*` imports in this layer. Both the Stage 1 Dashboard and Stage 2 Companion depend on this exact client layer; companion-specific stage/opacity/topmost behavior never leaks into Stage 1 views.
2. **FX Thread State Adapter (`Platform.runLater` Coalescing Bridge):**
   - Adapts immutable core-client snapshots and advisory events into JavaFX `ObservableList` / `Property` state on the FX Application Thread, using coalesced batch updates so view components never manage sockets, threads, or raw JSON.
3. **Self-Contained, Navigation-Agnostic Presentation Components:**
   - Package each functional capability as an independent `Region` (or `Node`-returning interface) driven by typed view-models and action callbacks (`Consumer<...>` / `Function<..., CompletableFuture<...>>`), never by static singletons or direct references to the top-level window/navigation shell:
     - `ValueEditor<T>` (typed invocation & configuration inputs, shared across direct Operation calling, Playground inputs, and Settings)
     - `RoutineBodyEditor` (interface wrapping `CodeArea` or `TextArea`, exposing `setBody`, `getBody`, `setDiagnostics`, `jumpToDiagnostic(DiagnosticItem)`—making the `jfx.incubator.richtext` vs `TextArea` choice a single replaceable adapter!)
     - `ExecutionCallInspector` (reusable `TreeTableView` + detail pane for live activity, historical logs, Playground runs, and nested Routine inspection)
     - `OutcomeRenderer` / `ImageOverlayPane` / `DiffComparisonView` / `MetricChartView` (pluggable output views selected by observed result/representation type, without inventing a universal data schema or bespoke per-Operation UI framework)
4. **CSS-First Visual Boundary:**
   - Components declare semantic style classes and `PseudoClass` states, while all colors, fonts, and spacing live in replaceable `.css` stylesheets. Stage 2 can introduce a custom theme or `AtlantaFX` user-agent stylesheet without touching component logic.
5. **Module Boundary Alignment for `jlink` / `jpackage`:**
   - Keep the frontend and core-client modules strictly JPMS-clean (`module-info.java` without automatic modules in the core link graph), so `jlink` produces deterministic Windows `app-image` / installer bundles alongside the core's `jdk.compiler` runtime image.

---

## 4. Candidate Proof Recommendations

Prior proofs `#19` (`javafx-windows`, `core-ipc`, `packaged-routine`, `resources`) and `#38` (`windows-proof`) already verified: basic `TextArea` UTF-8 editing/reopen on Windows, transparent/topmost `Stage` mechanics, independent core `FileLock`/ACL/NDJSON out-of-order correlation/virtual-thread `owner.ask`, `jlink` + `jpackage --type app-image` Routine compilation with `jdk.compiler`, baseline core+JavaFX RSS/CPU, and actual Operation codecs/inference.

**Only the following three material JavaFX technical uncertainties are NOT resolved by `#19` or `#38` and warrant targeted candidate proofs:**

| Candidate Proof | Material Uncertainty to Resolve | Minimal Scope & Pass Criteria |
| --- | --- | --- |
| **CP-1: `jfx.incubator.richtext` `CodeArea` + Diagnostic Line-Offset Mapping + `jlink` Packaging** | Whether `org.openjfx:jfx-incubator-richtext:25.0.5` (`CodeArea`) + `jfx-incubator-input:25` link cleanly via `jlink`/`jpackage` on Java 25, render Java syntax + error highlights + gutter markers cleanly on Windows, and map generated-unit `javac` diagnostics accurately back to body `(line, column)` (including out-of-body signature errors). | Small Maven/JavaFX 25 harness compiling a wrapped `execute` body with `jdk.compiler`, mapping body-relative and prologue diagnostics, jumping caret/scroll to the error line, and building a linked runtime image via `jlink`. Compare fallback ergonomics if `TextArea` is needed. |
| **CP-2: Virtualized `TreeTableView` + Coalesced Async IPC Updates + Large Payload Detail Pane** | Whether nested `CallObservation` trees (1,000+ nodes, multi-level nesting, large multiline JSON/text payloads) stay responsive under high-frequency simulated `execution.changed` bursts without `VirtualFlow` scroll stutter or FX thread starvation. | Fixed-cell-height `TreeTableView` + coalesced `Platform.runLater` batching (50–100 ms / dirty-flag drain) + bounded detail inspector pane; measure FX pulse responsiveness and scroll behavior during burst updates. |
| **CP-3: Representative Complex `ValueEditor` Controls + `ImageView`/`Canvas` OCR Overlay Scaling** | Whether recursive `record` / `List` / `Map` / `Optional<T>` (present vs. empty) / `BigDecimal` `TextFormatter` / `Path` editors compose cleanly without nested-scroll friction, and whether OCR bounding-box `Canvas`/shape overlays stay pixel-aligned over a resized `preserveRatio` `ImageView` at Windows DPI scaling. | Single harness exercising one representative nested record + `Optional` + `BigDecimal` + `List` form and rendering a sample image with known box coordinates overlaid via `ImageView` + `Canvas` across window resizes. |

**Observed local build/tooling constraint for proofs:**
- Verified locally on `plan/stage1-dashboard-design`: `openjdk version "25.0.5.1" 2026-11-17 LTS` (`Temurin-25.0.5.1+2-LTS`) is installed, local `mvn.cmd` resides in IntelliJ IDEA, and `$env:USERPROFILE\.m2\repository\org\openjfx` does **not** exist (`Test-Path` returned `False`—OpenJFX is not pre-cached offline). Running Maven-based JavaFX proofs therefore requires either online access to Maven Central (and OpenJFX `jmods` for `jlink`) or pre-staging the OpenJFX artifacts/SDK locally as done in `#19`.
