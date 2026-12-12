# escorIA

escorIA is an open-source experimental personal assistant and computational playground for one owner's computer. It is also the subject of a Computer Engineering final degree project (TFG) at the Universitat Oberta de Catalunya.

The research asks how much useful assistance ordinary computers can provide by combining conventional software, specific computational techniques, existing applications, retained information and work performed before it is needed. The owner controls the software, information and resources. CPU-only machines are a meaningful target, and the complete application can work without a large language model.

## Development status

**Baseline reconciliation, 12 December 2026.** The previous Stage 1 software design description (SDD) has been withdrawn. All production implementations from that effort have been discarded as a development basis. The project retains the academic work, accepted product and architecture decisions, and the technical and experimental evidence. A conforming Stage 1 application and its detailed design are still pending.

[Stage 1 and Stage 2](STAGE-1.md) remain the academic commitments. Stage 1 delivers an extensible resident Core, functional Dashboard and versatile initial repertoire. Stage 2 develops the Companion, everyday assistance behaviour and the product UI.

| Start here | What it covers |
|---|---|
| [North Star](NORTHSTAR.md) and [Product](documentation/PRODUCT.md) | Purpose, owner control, retained information and everyday use |
| [Architecture](documentation/ARCHITECTURE.md) | Accepted decisions about Operations, Routines, the Developer Toolkit and application boundaries |
| [Research and historical evidence](documentation/RESEARCH.md) | Computational alternatives, observed results, engineering lessons and historical source revisions |
| [Academic documents](documentation/tex/README.md) | Source history, working memòria and academic preservation |
| [Development environment](documentation/DEVELOPMENT-ENVIRONMENT.md) and [AGENTS.md](AGENTS.md) | How the engineer and AI-assisted sessions work with the repository |

The accepted design selects Java 25 and JavaFX, with local TCP/JSON for live communication with the resident Core. In that design, Java Routines can combine Operations with libraries, files and existing tools, and remain usable with no developer-authored computational implementation. The [product map](documentation/PRODUCT-MAP.md) describes the functionality of the application itself.
