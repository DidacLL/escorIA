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

## Working on an Operation

Start with the input and result types at the top of an Operation, or in its family
under [`escoria.families`](core/src/main/java/escoria/families). For example,
[`TextRank`](core/src/main/java/escoria/families/TextRank.java) ranks passages
you already have. Each match carries the original list index, text and the
chosen method's score.

- Use [`TextRanking`](core/src/main/java/escoria/toolkit/TextRanking.java) or
  [`TextClassification`](core/src/main/java/escoria/toolkit/TextClassification.java)
  for a computation inside your own Java code. Give the method your data and
  use the result immediately.
- Use `core.run(...).await()` inside a Routine when you want an Operation to
  have its own recorded Run. See
  [`ClassifyRetainedTextRoutine`](core/src/main/java/escoria/routines/ClassifyRetainedTextRoutine.java)
  for loading examples and choosing a classifier, and
  [`DocumentQaRoutine`](core/src/main/java/escoria/routines/DocumentQaRoutine.java)
  for feeding a ranked passage into a separate extraction step.

For example, the following statements can go in a Routine body after importing
`TextRanking`, `TextClassify` and `NearestExampleClassifier`. Here `query`
and `passages` come from the Routine's input, and `examples` are the owner's
labeled examples.

```java
var matches = TextRanking.bm25(query, passages, 5);
for (var match : matches) {
    var input = new TextClassify.Input(match.text(), examples);
    var classification = core.run(NearestExampleClassifier.class, input).await();
    // Use match.index() and classification to decide what to do with this passage.
}
```
