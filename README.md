# escorIA

escorIA is an open-source experimental personal assistant and computational playground for one owner's computer. It is also the subject of a Computer Engineering final degree project (TFG) at the Universitat Oberta de Catalunya.

The research asks how much useful assistance ordinary computers can provide by combining conventional software, specific computational techniques, existing applications, retained information and work performed before it is needed. The owner controls the software, information and resources. The application is intended to be useful on ordinary computers, including those without a dedicated GPU, and can exploit CPU, GPU and combined computation. Large language models are possible resources, not a premise of the application.

## Development status

**Stage 1 development baseline, 17 December 2026.** The product, architecture and technical decisions have been reconciled and accepted in [PR #113](https://github.com/DidacLL/escorIA/pull/113). The previous application implementation is historical ([revision](https://github.com/DidacLL/escorIA/tree/336fd1a5842c11d38ce51c3071cf48518757f16e)); it is not the basis for new implementation. Academic work, research and engineering evidence remain available.

Development continues within Stage 1 and the established academic plan. `main` is the accepted baseline; [`plan/stage1`](https://github.com/DidacLL/escorIA/tree/plan/stage1) integrates Stage 1 and [`plan/stage1-application`](https://github.com/DidacLL/escorIA/tree/plan/stage1-application) implements Part 1 (resident Core, `local-protocol`, JavaFX Dashboard, and Windows packaging). Find active Plans in the [open pull requests](https://github.com/DidacLL/escorIA/pulls). Previous closed assignments and other historical branches are evidence, not work to resume. Stage 1 Part 2 (useful Operations, families, Routines, and computational experiments) builds directly on this application base.

[Stage 1 and Stage 2](STAGE-1.md) remain the academic commitments. Stage 1 first develops and verifies the Core and Dashboard independently of their eventual functionality, then develops useful Operations and experiments with the working application. Stage 2 develops the Companion, everyday assistance behaviour and the product UI.

| Start here | What it covers |
|---|---|
| [North Star](NORTHSTAR.md) and [Product](documentation/PRODUCT.md) | Purpose, owner control, retained information and everyday use |
| [Product map](documentation/PRODUCT-MAP.md) | Actual application capabilities and responsibilities |
| [Architecture](documentation/ARCHITECTURE.md) | Operations, families, Routines, execution and application boundaries |
| [Technical decisions](documentation/TECHNICAL-DECISIONS.md) | Accepted refinements of shared Java contracts |
| [Research and historical evidence](documentation/RESEARCH.md) | Computational alternatives, observed results, engineering lessons and historical source revisions |
| [Academic documents](documentation/tex/README.md) | Source history, working memòria and academic preservation |
| [Development environment](documentation/DEVELOPMENT-ENVIRONMENT.md) and [AGENTS.md](AGENTS.md) | How the engineer and AI-assisted sessions work with the repository |

The design selects Java 25 and JavaFX, with local TCP/JSON for live communication with the resident Core. Routines compose Operations through ordinary Java. Operations can use libraries, files and existing tools directly. The application is independent of the particular Operations implemented within it.

[Possible uses](documentation/ideas/POSSIBLE-USES.md) are speculative examples, not product requirements.

### Windows upgrades

Close Core and Dashboard before upgrading. The Windows build script produces
MSI version `1.0.1` by default. It backs up owner files before removing a
previous installation and restores them to the replacement. The recovery copy
is kept under `%LOCALAPPDATA%` in an `escorIA-upgrade-*` folder.
Pass a higher `-AppVersion` to the [build script](distribution/build.ps1) for
a later upgrade package.

Directly uninstalling a package still removes the installation directory.
Before a standalone uninstall, back up owner files outside that directory.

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
`configuration/escoria.properties` under the escorIA installation root. This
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

### Optional document inbox

Set `document.inbox.directory` in `configuration/escoria.properties` to an
existing folder. Relative paths resolve from the escorIA installation root.
Start or restart the installed Core, then move completed PDF or DOCX files
into the inbox from another folder on the same drive. Core runs the existing
Document Text Extract Operation and records the results in Run history.
Files already in the inbox are left alone.
