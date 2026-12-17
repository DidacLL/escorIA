> **Historical branch — not an active development baseline.** The material below belongs to withdrawn or completed work. Preserve it as evidence, not current instructions. Start from the [current repository baseline](https://github.com/DidacLL/escorIA/tree/main) and the open Plans [#111](https://github.com/DidacLL/escorIA/pull/111) / [#112](https://github.com/DidacLL/escorIA/pull/112). The original historical tree is preserved at [`b7f59eb`](https://github.com/DidacLL/escorIA/tree/b7f59eb484553277985934fdd27fec57641b3953).

# escorIA

**A personal assistant that makes computational intelligence useful on your own computer.**

escorIA is an open-source personal assistant in development as a Computer Engineering final degree project (TFG) at the Universitat Oberta de Catalunya (UOC).

Its central question is how much useful assistance can be achieved on ordinary computers by combining specific computational techniques, conventional software, existing applications and retained information, rather than relying on a single powerful AI model.

The owner controls the application's behaviour, information and computational resources. CPU-only operation is a design target; a large language model is optional.

## What makes escorIA different?

escorIA is designed to combine three aspects of personal computing:

- **Everyday assistance:** a desktop companion gives the owner convenient access to useful functionality and its outcomes.
- **Programmable behaviour:** selected independently useful capabilities, called **Operations**, coexist with ordinary Java and libraries. Owners write **Routines** as raw Java method bodies, callable like built-ins, using Operations wherever they contribute value.
- **Experimentation:** an advanced dashboard makes it possible to run, compose and inspect Operations, compare compatible implementations and examine their actual results and execution measurements.

Different algorithms and models can provide the same functional contribution; ordinary Java composes their results and performs the required effects.

A resident core can continue work independently of the visible interface. Information prepared in one execution can be retained and reused in another, improving later results or reducing waiting. Intelligence is therefore a property we seek through the combination of computational contributions, software and work performed at appropriate times.

These are design objectives, not claims about features already available.

## Development status

**Stage 1 development is paused while its engineering foundations are corrected.** The current design and status are on the [Stage 1 branch](https://github.com/DidacLL/escorIA/tree/stage-1). Existing implementations have not yet been reconciled with the correction; there is not yet a complete application to install or run.

| Stage | Objective |
| --- | --- |
| [Stage 1](STAGE-1.md) | Build a working resident core and functional dashboard, with a versatile initial repertoire of real Operations, editable Java Routines and inspectable execution. |
| Stage 2 | Develop the everyday companion experience and explore, evaluate and select useful behaviours using the Stage 1 application. |

The [current design](documentation/design/CALLABLES.md) separates useful exposed capabilities from ordinary Java and libraries. Earlier feasibility experiments do not establish conformity to the corrected design. [Stage 1 design and verification](documentation/design/READINESS.md)

The selected foundation is Java 25, JavaFX, local TCP/JSON communication and ordinary Java concurrency and runtime tooling. Windows is the initial implementation and verification platform; the common application design is intended to remain independent of platform-specific implementations.

Follow the [open pull requests](https://github.com/DidacLL/escorIA/pulls) for current progress.

## Explore the project

| Document | What it explains |
| --- | --- |
| [Product](documentation/PRODUCT.md) | Intended functionality and owner experience |
| [Project direction](NORTHSTAR.md) | Research motivation, design principles and constraints |
| [Architecture](documentation/ARCHITECTURE.md) | Resident core, interfaces, callable functionality and composition |
| [Initial repertoire](documentation/design/INITIAL-REPERTOIRE.md) | Selected useful initial capabilities |
| [Technology selection](documentation/design/TECHNOLOGY.md#11-final-technology-selection--accepted) | Accepted stack and rationale |
| [Verification](documentation/design/READINESS.md) | Stage 1 completion checks and their relationship to the design |
| [Technical feasibility](https://github.com/DidacLL/escorIA/pull/19) | Executable experiments, results and limitations |

## Research and development

escorIA is developed by one engineer with the assistance of independent AI sessions. Git, GitHub, versioned decisions, bounded assignments, technical experiments and independent reviews coordinate the work. The engineer retains authority over scope and integration.

This development environment is itself an example of applying system engineering to the use of AI. It is separate from the architecture of the personal assistant.

- [Development environment](documentation/DEVELOPMENT-ENVIRONMENT.md): how collaboration and verification are organized.
- [AGENTS.md](AGENTS.md): repository instructions and authoritative reading paths for AI collaborators.
- [Academic documents](https://didacll.github.io/escorIA/documentation/): browser-readable compiled TFG documents in Catalan; [sources](documentation/tex/).

Academic documents use [P3CTeX](https://github.com/DidacLL/P3CTeX). [CI](.github/README.md) selects software and academic checks independently; compiled PDFs are published through GitHub Pages.
