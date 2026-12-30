# escorIA

escorIA is an open-source experimental personal assistant and computational playground for one owner's computer. It is also the subject of a Computer Engineering final degree project (TFG) at the Universitat Oberta de Catalunya.

The research asks how much useful assistance ordinary computers can provide by combining conventional software, specific computational techniques, existing applications, retained information and work performed before it is needed. The owner controls the software, information and resources. The application is intended to be useful on ordinary computers, including those without a dedicated GPU, and can exploit CPU, GPU and combined computation. Large language models are possible resources, not a premise of the application.

The product being developed in Stage 2 is a playful, animated desktop creature: the Companion is escorIA's visible face, the Dashboard its control panel and Core its independent engine. Owners can shape its behaviour through configurable interactions and Routines, including Routines developed with external AI assistance. Shipped Operations do not integrate third-party AI services. See the [product direction](documentation/PRODUCT-MAP.md#companion).

## Development status

**Stage 1 is merged into `main`.** [Stage 1 integration (#117)](https://github.com/DidacLL/escorIA/pull/117) brings together the [Windows application foundation (#118)](https://github.com/DidacLL/escorIA/pull/118) and the [computational functionality (#120)](https://github.com/DidacLL/escorIA/pull/120) built on it.

**Stage 2 is active.** Work integrates on [`stage2` (#127)](https://github.com/DidacLL/escorIA/pull/127). The [current Stage 2 work plan](https://github.com/DidacLL/escorIA/blob/stage2/.agents/stage2/PLAN.md) is the authoritative entry point for active contributions and their scope. Ordinary development and collaborative computational experimentation proceed independently. [AGENTS.md](https://github.com/DidacLL/escorIA/blob/stage2/AGENTS.md) guides AI contributors. [Open findings](https://github.com/DidacLL/escorIA/issues?q=is%3Aissue%20is%3Aopen) are not a mandatory release checklist.

[Stage 1 and Stage 2](STAGE-1.md) describe the delivery stages. Historical designs, branches and research are evidence, not current assignments.

| Start here | What it covers |
|---|---|
| [North Star](NORTHSTAR.md) and [Product](documentation/PRODUCT.md) | Purpose, owner control, retained information and everyday use |
| [Product map](documentation/PRODUCT-MAP.md) | Actual application capabilities and responsibilities |
| [Architecture](documentation/ARCHITECTURE.md) | Operations, families, Routines, execution and application boundaries |
| [Technical decisions](documentation/TECHNICAL-DECISIONS.md) | Accepted refinements of shared Java contracts |
| [Research and historical evidence](documentation/RESEARCH.md) | Computational alternatives, observed results, engineering lessons and historical source revisions |
| [Academic documents](documentation/tex/README.md) | Source history, working memòria and academic preservation |
| [Development environment](documentation/DEVELOPMENT-ENVIRONMENT.md) and [AGENTS.md](AGENTS.md) | How the engineer and AI-assisted sessions work with the repository |

The design selects Java 25 and JavaFX, with local AF_UNIX/JSON for live communication with the resident Core. Routines compose Operations through ordinary Java. Operations can use libraries, files and existing tools directly. The application is independent of the particular Operations implemented within it.

[Possible uses](documentation/ideas/POSSIBLE-USES.md) are speculative examples, not product requirements.

### Code entry points

- [Core](core/src/main/java/escoria/core/Core.java) owns the resident application. [Run](core/src/main/java/escoria/core/Run.java) holds one execution and its values.
- [CoreClient](local-protocol/src/main/java/escoria/protocol/CoreClient.java) is the local client used by the independent frontends. Start at [Dashboard](dashboard/src/main/java/escoria/dashboard/Dashboard.java) for the advanced interface.
- [Families](core/src/main/java/escoria/families) describe interchangeable functionality. [Operations](core/src/main/java/escoria/operations) perform computations or actions, and [Routines](core/src/main/java/escoria/routines) compose them. The [Developer Toolkit](core/src/main/java/escoria/toolkit) provides shared Java helpers.

### Windows application

Open `escorIA.exe` from the Start menu or its shortcut. It starts the resident Core when needed and opens the Dashboard. On supported desktops, minimizing or closing the Dashboard hides it in the notification area while Core continues running. Select the escorIA tray icon to reopen the same Dashboard. The tray also opens the Companion independently and offers **Exit escorIA** to close the frontends and stop Core.

`escorIA.exe --core-only` starts resident assistance without opening the Dashboard. `escorIA.exe --companion` opens the Companion. The Windows installer publishes the single escorIA Start menu entry and optional desktop shortcut. The resident engine and frontend executables are internal application launchers.

### Command-line and MCP access

With Core running, `escorIA-cli.exe` in the installation directory provides local JSON commands. Run `escorIA-cli.exe help` to see discovery, execution, Routine authoring, Trigger and configuration commands. For example, `escorIA-cli.exe operations` lists available functionality; `escorIA-cli.exe runs --session --limit 10` examines recent activity. Supply `--root <directory>` to connect to a different escorIA instance. Pass complex JSON inputs as `@input.json` or `-` (standard input) to avoid shell quoting differences on Windows.

To connect an external MCP client, choose `mcp.enabled=true` in the owner's `escoria.properties` and configure the client to launch the installed `escorIA-cli.exe` with argument `mcp` over stdio. Core must be running. This consumer provides discovery, invocation and authoring through the existing Core protocol. It does not configure or provide a third-party inference service for escorIA's Operations.

### Local resource setup

Open escorIA after installation. The first application launch offers the local resource setup. It obtains the existing Core resource snapshot and suggests usable model sizes for text embeddings, evidence evaluation, extractive question answering, OCR and speech recognition. Choose the recommended downloads, alternative models, existing local resources or Skip. The owner can reopen the setup from Dashboard **Configuration → Resource setup…** or `escorIA.exe --setup`.

The Windows package includes the CPU ONNX Runtime, Tesseract and Vosk runtime libraries. Setup can obtain a compatible ONNX CUDA runtime and NVIDIA redistributable libraries on Windows x64 under `tools/onnx-cuda` in `ApplicationPaths.ROOT`, guided by observed GPU and driver support without locking out explicit owner installation. Setup checks actual CUDA execution in an isolated Core process before selecting them. Existing compatible native libraries can also be reused. Restart escorIA to activate a changed runtime selection.

Model and language data are acquired when selected in setup. Downloaded non-LLM resources are stored under `resources` in `ApplicationPaths.ROOT` and selected in `configuration/escoria.properties`. The owner-editable `resource-recommendations.json` records source URLs, licenses, CPU/GPU memory and disk estimates and settings for the suggested artifacts.

The optional local language-model section detects existing `llama.cpp` binaries (honoring explicit binary selections) and can download an official Windows CPU, Vulkan or CUDA build when host architecture and backend-specific hardware and driver evidence support it (defaulting to CPU otherwise). It also links existing GGUF models (recording the configured path after checking the GGUF header without claiming full inference verification) or uses `llama download` when supported by the selected binary to acquire a selected Hugging Face model in `llama.cpp`'s ordinary cache. Runtime binaries and selected model paths are recorded in `escoria.properties`, with suggestions in `configuration/llama-recommendations.json`. Local language-model resources are available for owner Routines and subsequent integrations.

### Windows upgrades

Use **Exit escorIA** from the tray before upgrading or uninstalling, or close the frontends and stop Core explicitly. The Windows build script produces a standard per-user MSI (`1.0.2` by default). Installed application binaries, runtime, JavaFX modules and static Javadoc live in `%LOCALAPPDATA%\escorIA` (`ApplicationPaths.launcherDirectory()`), while writable owner data (`configuration/`, `information/`, `classes/`, `resources/`, `tools/`, `logs/`, `escoria.db`) live separately under `ApplicationPaths.ROOT` (defaulting to `%APPDATA%\escorIA` on packaged Windows installs, overridable via `-Descoria.root` or `ESCORIA_ROOT`).

Because owner data lives outside `%LOCALAPPDATA%\escorIA`, standard MSI upgrades and standalone uninstalls preserve owner files in `ApplicationPaths.ROOT` without installer backup or restore scripts. Pass a higher `-AppVersion` to the [build script](distribution/build.ps1) for a later upgrade package. The build script creates fresh output when a previous build directory exists; `-OutputDirectory` can select an explicit new output directory.

## Working on an Operation

Implementations are grouped into capability packages such as
[`escoria.operations.ranking`](core/src/main/java/escoria/operations/ranking) and
[`escoria.operations.classification`](core/src/main/java/escoria/operations/classification).

Start with the input and result types at the top of an Operation, or in its
[family](core/src/main/java/escoria/families). A Routine invokes the selected
implementation through `core.run(...).await()`. For example, callers can use
[`Rank`](core/src/main/java/escoria/families/Rank.java) with
`LexicalRank.class`, `FuzzyRank.class`, `VectorRank.class` or `HybridRankRoutine.class`.
The match index identifies the original passage and the selected implementation
defines the score. Call `Rank.best()` when the Routine should prefer
the configured encoder for semantic coverage and use lexical ranking when no
encoder files are available.

```java
var rankingInput = new Rank.Input(query, passages, 5);
Rank.Result ranking = core.run(LexicalRank.class, rankingInput).await();
```

The [Developer Toolkit](core/src/main/java/escoria/toolkit) provides shared
support such as reading documents, tokenizing text and comparing vectors.
Each built-in implementation owns its computational behaviour.

### Local model settings

For built-in model-backed Operations, editable settings are in
`configuration/escoria.properties` under the escorIA data root
(`ApplicationPaths.ROOT`, defaulting to `%APPDATA%\escorIA` on packaged Windows
installs or `./.escoria` during development runs). This
UTF-8 file also holds shared desktop settings such as overlay text style.
Dashboard shortcuts are stored separately in `configuration/dashboard.properties`.

To reuse model settings from a Stage 1 installation, copy the keys you want
from its `models.properties` into `escoria.properties`.
The model and tokenizer paths select files. Options such as the encoder's
output name and pooling or the QA export's no-answer token describe how
that specific model is used. See
[`OnnxTextEncoder`](core/src/main/java/escoria/operations/support/OnnxTextEncoder.java),
[`OnnxNliJudge`](core/src/main/java/escoria/operations/evidence/OnnxNliJudge.java) and
[`OnnxQaExtract`](core/src/main/java/escoria/operations/extraction/OnnxQaExtract.java).
New Operation instances read the settings when they open their resources.

### Background document processing

Core supports persisted directory Triggers and named-event Triggers, with an
independent Operation or Routine binding and enabled state for each Trigger.

In Dashboard Configuration, select Assistance / Triggers to create or edit an assignment. The declared events are available when the Companion has connected to Core.

For example, configure a directory Trigger bound to Document Text Extract,
with the desired directory and PDF/DOCX extensions. Leave its input unset so
the arrival supplies the file path. Relative directories resolve from the
escorIA data root (`ApplicationPaths.ROOT`). Move a completed document into that
directory. The resulting
Run is visible in Dashboard Activity. Existing files are left alone.

The former fixed `document.inbox.directory` setting was replaced by these
configurable Triggers.
