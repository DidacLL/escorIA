> **Superseded historical branch — not a development baseline.** The Plan is closed, not completed. Begin new authorized work from [`main`](https://github.com/DidacLL/escorIA/tree/main). The original tree is preserved at [`3d4c14b`](https://github.com/DidacLL/escorIA/tree/3d4c14bc09b516ec49f80c3f05cf33ed6eedaf68). Everything below is historical.

# escorIA

escorIA is an open-source experimental personal assistant and computational playground for one owner's computer. It is also the subject of a Computer Engineering final degree project (TFG) at the Universitat Oberta de Catalunya.

The research asks how much useful assistance ordinary computers can provide by combining conventional software, specific computational techniques, existing applications, retained information and work performed before it is needed. The owner controls the software, information and resources. The application is intended to be useful on ordinary computers, including those without a dedicated GPU, and can exploit CPU, GPU and combined computation. Large language models are possible resources, not a premise of the application.

## Development status

**Stage 1 development baseline, 17 December 2026.** The product, architecture and technical decisions have been reconciled and accepted in [PR #113](https://github.com/DidacLL/escorIA/pull/113). The previous application implementation is historical ([revision](https://github.com/DidacLL/escorIA/tree/336fd1a5842c11d38ce51c3071cf48518757f16e)); it is not the basis for new implementation. Academic work, research and engineering evidence remain available.

Development continues within Stage 1 and the established academic plan. The active development branches are [`plan/stage1`](https://github.com/DidacLL/escorIA/tree/plan/stage1) ([PR #111](https://github.com/DidacLL/escorIA/pull/111), integration) and [`plan/stage1-application`](https://github.com/DidacLL/escorIA/tree/plan/stage1-application) ([PR #112](https://github.com/DidacLL/escorIA/pull/112), Part 1). The default branch carries the accepted baseline; application implementation is not yet delivered. Other existing development branches and closed assignments are historical, not work to resume. Consult open Plans and their current revisions for subsequent authorized work.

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
