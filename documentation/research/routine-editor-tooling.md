# Routine Editor Tooling — Research and Decision

**Date:** 2026-12-21  
**Area:** Dashboard (`stage2-dashboard`)  
**Decision status:** Accepted by the engineer on 21 December 2026.  
**Decision:** Use **RichTextFX `0.11.8`** (JavaFX editor control) + **JavaParser `3.28.x`** (syntax lint on the method body) + **existing DTOs already loaded by `RoutineEditor`** (suggestions for Operations, Families, types, and escorIA helpers). No new Core endpoints.

---

## 1. Product Context and Scope

escorIA is a personal, local, Java 25 + JavaFX 25 application for a single owner on their own computer. A **Routine** is an ordinary Java `execute(input, output)` method body authored in [RoutineEditor.java](../../dashboard/src/main/java/escoria/dashboard/RoutineEditor.java) to compose Operations.

The owner needs a comfortable **single-method JavaFX editor**, not a full IDE inside escorIA:

- Syntax highlighting and line numbers
- Bracket matching and basic auto-indent
- Lightweight linting for obvious syntax mistakes and unclosed braces while editing
- Simple suggestions so the owner knows which Operations, Families, types, fields, and `core.*` / `checkpoint(...)` helpers are available

Explicit scope boundaries:

- **JavaFX only.** Introducing another UI toolkit (Swing or an embedded browser engine) solely for the Routine body editor is out of scope.
- **Not a compiler or IDE.** Authoritative compilation and type-checking already live in Core's [RoutineCompiler.java](../../core/src/main/java/escoria/core/RoutineCompiler.java) via the existing `compileRoutine` request.
- **No classpath or folder scanning from Dashboard.** Dashboard stays decoupled from Core's classpath and communicates through `local-protocol` endpoints when Core interaction is needed.
- **Existing baseline in `RoutineEditor`:** The editor already loads `FamilyDTO`, `OperationDTO` (including `TypeDTO` fields and enum values), and `RoutineSource` from Core via [CoreClient.java](../../local-protocol/src/main/java/escoria/protocol/CoreClient.java), and already jumps the caret to `"Body line X, column Y:"` diagnostics returned by `compileRoutine`.

---

## 2. Decision Summary

| Layer | Selected Solution | Maven Coordinates | Why Selected |
|---|---|---|---|
| **Editor control** | **RichTextFX** | `org.fxmisc.richtext:richtextfx:0.11.8` | Mature JavaFX-native `CodeArea` with explicit JavaFX 25+ compatibility, line numbers, `StyleSpans` highlighting, CSS error/bracket styling, and JavaFX `Popup` compatibility. |
| **Syntax lint** | **JavaParser** | `com.github.javaparser:javaparser-core` (`3.28.x`) | Pure Java, supports `LanguageLevel.JAVA_25`, parses a bare method body directly (`parseBlock("{" + body + "}")`) with no compiler or classpath required. |
| **Suggestions** | **Existing `RoutineEditor` DTOs** | *(none — already in Dashboard)* | Zero new dependencies and zero Core changes; covers escorIA Operations, Families (with auto-import), `input`/`output` fields and enums, `sharedOperations`, `core.*`, and `checkpoint(...)`. |

---

## 3. In-Scope Options Evaluated

### 3.1 JavaFX Editor Control (replacing `TextArea body`)

#### RichTextFX `0.11.8` — *Selected*
- **Role:** Native JavaFX foundation for code editors (`CodeArea` + `VirtualizedScrollPane`).
- **JavaFX 25 compatibility:** Version `0.11.8` or higher is required for JavaFX 25+. Earlier versions throw `IncompatibleClassChangeError` due to `TextFlow.getUnderlineShape` changes in newer JavaFX releases.
- **Capabilities:** Built-in line numbering (`LineNumberFactory`), span-based CSS styling (`StyleSpans`) for syntax highlighting, error underlines, and bracket highlights, plus standard JavaFX caret coordinates for positioning a completion `Popup`.
- **What we implement directly:** Java token/keyword/string/comment highlighter, bracket matching, auto-indent, and a thin JavaFX `Popup` for suggestions.
- **Trade-offs:** Adds `richtextfx` and its transitive FXMisc jars (`reactfx`, `wellbehavedfx`, `undofx`, `flowless`). Must be kept aligned with future JavaFX major upgrades.

#### JavaFX 25 `CodeArea` (`jfx.incubator.richtext`) — *Not selected*
- **Role:** OpenJFX's built-in incubating code editor control backed by `CodeTextModel` and `SyntaxDecorator`.
- **Advantages:** Zero third-party dependencies, virtualized rendering, built-in `setLineNumbersEnabled(true)`.
- **Why not selected:**
  - Marked as an **incubator** API in JavaFX 25 (package names and SPIs may change across releases).
  - `SyntaxDecorator` is a one-way text-to-paragraph transformer: it provides syntax coloring, **not** native wavy error underlines or per-span hover tooltips (those require manual mouse-coordinate hit-testing and overlays).
  - Requires adding `org.openjfx:jfx-incubator-richtext` (and its incubator module) alongside `javafx.controls`.

### 3.2 Lightweight Syntax Lint

#### JavaParser `3.28.x` (`LanguageLevel.JAVA_25`) — *Selected*
- **Role:** Pure-Java AST parser for fast syntactic feedback on the method body while editing.
- **Fit for a single method body:** Can parse the body directly with `parseBlock("{" + body + "}")` without wrapping it in a full class or providing a classpath.
- **What it catches:** Missing semicolons, unmatched braces/parentheses, malformed syntax, and simple structural checks (e.g., `checkpoint(...)` placed inside a nested block instead of top-level).
- **Known limitation:** Syntax only. It does not resolve Core or JDK types, missing imports, or method signatures—full semantic checking remains the job of `RoutineCompiler` on explicit Compile.

### 3.3 Class, Operation, and Helper Suggestions

#### Existing `RoutineEditor` DTOs — *Selected*
- **Role:** Lightweight JavaFX `Popup` suggestions powered by the `FamilyDTO`, `OperationDTO`, `TypeDTO`, `sharedOperations`, and `resumable` data `RoutineEditor` already holds.
- **What it suggests:**
  - Available Operations and Families (with automatic import insertion into `imports`)
  - `input` and `output` record fields and enum values from `TypeDTO`
  - Declared `sharedOperations` field names
  - escorIA authoring helpers: `core.run(...)`, `Run.await()`, `output.accept(...)`, `core.askOwner(...)`, `core.notifyOwner(...)`, and `checkpoint(...)` when `resumable` is checked
- **Known limitation:** Does not infer arbitrary JDK or local-variable types (for example, completing methods on an arbitrary local `var x = ...; x.`).

---

## 4. Out-of-Scope Alternatives Considered

The following options were researched and explicitly marked **out of scope** for escorIA's Routine editor:

| Candidate | Category | Why Out of Scope |
|---|---|---|
| **RSyntaxTextArea `4.1.0` + `RSTALanguageSupport` (`languagesupport:4.0.0`)** | Swing code editor via `SwingNode` | Requires a second UI toolkit (Swing/AWT) and `javafx-swing`. Introduces Windows HiDPI fractional-scaling blurriness inside nested `SplitPane`s (`JDK-8252255`, `JDK-8211294`), Swing `PopupFactory` layering/dismissal bugs affecting completion popups and tooltips, and EDT-to-FX thread/focus friction across `TabPane` switches and modal `Alert` dialogs. |
| **Monaco Editor / CodeMirror via JavaFX `WebView`** | Embedded browser editor | Pulls in `javafx-web` (WebKit engine), adds high memory overhead and a JS-to-Java bridge purely to edit one Java method body. |
| **Core `checkRoutine` endpoint (`jdk.compiler` / `JavacTask` dry-run)** | Compiler-backed live diagnostics | Over-scoped for lightweight editing help. Also introduces socket contention on `CoreClient`'s single synchronized loopback connection (shared by polling views) and lock contention on `RoutineCompiler.compile(...)`, while `javac` produces cascading errors on incomplete lines mid-typing. |
| **`jdk.jshell.SourceCodeAnalysis` (via Core endpoint)** | Snippet autocomplete engine | Adds `jdk.jshell` to the runtime and a new Core endpoint for latency-sensitive completion over `CoreClient`'s single synchronized socket. Requires stateful snippet seeding (imports, `core`, `input`, `output`, `sharedOperations`, body prefix) that mismatches `ResumableRoutine` and `return` semantics. |
| **Eclipse JDT Core (`org.eclipse.jdt:org.eclipse.jdt.core:3.48.0`, `AST.JLS25`)** | Standalone compiler / AST / completion | Heavy dependency footprint and complex standalone `setEnvironment(...)` setup for JDK 25 modules and JARs; disproportionate for editing a single method body. |
| **External LSP (`eclipse.jdt.ls`, `georgewfraser/java-language-server`)** | Language Server Protocol | Requires spawning and managing a separate language server process plus synthetic project/file layout to represent a wrapped method body. |
| **PMD** | Static analyzer | Rule/bug-suite framework designed for full source files/codebases; unnecessary dependency weight for experimental personal Routines. |
| **Checkstyle** | Style linter | File-oriented API requiring temporary files for in-memory strings and aimed at project style enforcement rather than authoring help. |
| **Error Prone** | `javac` bug-checker plugin | Requires full `javac` compilation, classpath, and `--add-exports` into `jdk.compiler` internals. |
| **`jtreesitter` (`io.github.tree-sitter:jtreesitter:0.27.0`)** | Native incremental parser (Java FFM) | Overkill for a single method body; requires bundling native `libtree-sitter` and Java grammar binaries for Windows. |
| **`google-java-format` (`1.27.0+` / `2.0.0`) / `palantir-java-format` (`2.50.0+`)** | Code formatters | Opinionated formatters tied to `jdk.compiler` internals (`--add-exports`); outside the requested authoring/linting scope. |
| **Local JAR / classpath scanning inside Dashboard** | In-process duplicate compiler | Fragile coupling to development vs installed folder layouts and duplicates `RoutineCompiler`'s wrapping logic inside Dashboard. |

---

## 5. Implementation Notes

- Replace `private final TextArea body` in [RoutineEditor.java](../../dashboard/src/main/java/escoria/dashboard/RoutineEditor.java) with RichTextFX `CodeArea` wrapped in `VirtualizedScrollPane`, attaching a stylesheet for Java tokens and error/bracket markers.
- Run JavaParser (`LanguageLevel.JAVA_25`) asynchronously/debounced on body edits so typing is never blocked; do not route live lint through `RoutineEditor.request(...)` (which disables the editor while a Core request is in flight).
- Keep `compileRoutine` in Core unchanged as the single authoritative compilation step.
- Note for future packaging: [distribution/build.ps1](../../distribution/build.ps1) currently copies `core` runtime dependencies and `dashboard`'s `org.openjfx` dependencies, so any non-OpenJFX jars added to [dashboard/pom.xml](../../dashboard/pom.xml) (`richtextfx`, `javaparser-core`) must be included when packaging a standalone build.

---

## 6. References

- RichTextFX (JavaFX 25 compatibility in `0.11.8`): https://github.com/FXMisc/RichTextFX
- OpenJFX Incubator RichText (`jfx.incubator.richtext`, `CodeArea`, `SyntaxDecorator`): https://openjfx.io/
- JavaParser (`3.28.x`, `ParserConfiguration.LanguageLevel.JAVA_25`): https://github.com/javaparser/javaparser
- RSyntaxTextArea & RSTALanguageSupport: https://github.com/bobbylight/RSyntaxTextArea
- `SwingNode` HiDPI / `SplitPane` rendering issues: `JDK-8252255`, `JDK-8211294`, `JDK-8089499`
- `jdk.jshell.SourceCodeAnalysis` API: https://docs.oracle.com/en/java/javase/25/docs/api/jdk.jshell/jdk/jshell/SourceCodeAnalysis.html
- `jtreesitter`: https://github.com/tree-sitter/java-tree-sitter
- Eclipse JDT Core (`AST.JLS25`): https://projects.eclipse.org/projects/eclipse.jdt.core
