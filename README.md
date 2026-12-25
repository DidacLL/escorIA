# escorIA

escorIA is an open-source experimental personal assistant and computational playground for one owner's computer. It is also the subject of a Computer Engineering final degree project (TFG) at the Universitat Oberta de Catalunya.

The research asks how much useful assistance ordinary computers can provide by combining conventional software, specific computational techniques, existing applications, retained information and work performed before it is needed. The owner controls the software, information and resources. The application is intended to be useful on ordinary computers, including those without a dedicated GPU, and can exploit CPU, GPU and combined computation. Large language models are possible resources, not a premise of the application.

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

The design selects Java 25 and JavaFX, with local TCP/JSON for live communication with the resident Core. Routines compose Operations through ordinary Java. Operations can use libraries, files and existing tools directly. The application is independent of the particular Operations implemented within it.

[Possible uses](documentation/ideas/POSSIBLE-USES.md) are speculative examples, not product requirements.

### Code entry points

- [Core](core/src/main/java/escoria/core/Core.java) owns the resident application. [Run](core/src/main/java/escoria/core/Run.java) holds one execution and its values.
- [CoreClient](local-protocol/src/main/java/escoria/protocol/CoreClient.java) is the local client used by the independent frontends. Start at [Dashboard](dashboard/src/main/java/escoria/dashboard/Dashboard.java) for the advanced interface.
- [Families](core/src/main/java/escoria/families) describe interchangeable functionality. [Operations](core/src/main/java/escoria/operations) perform computations or actions, and [Routines](core/src/main/java/escoria/routines) compose them. The [Developer Toolkit](core/src/main/java/escoria/toolkit) provides shared Java helpers.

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
`configuration/models.properties` under the escorIA installation root.
The model and tokenizer paths select files. Options such as the encoder's
output name and pooling or the QA export's no-answer token describe how
that specific model is used. See
[`OnnxTextEncoder`](core/src/main/java/escoria/operations/support/OnnxTextEncoder.java),
[`OnnxNliJudge`](core/src/main/java/escoria/operations/evidence/OnnxNliJudge.java) and
[`OnnxQaExtract`](core/src/main/java/escoria/operations/extraction/OnnxQaExtract.java).
New Operation instances read the settings when they open their resources.
