# escorIA

**A personal assistant that makes computational intelligence useful on your own computer.**

escorIA is an open-source personal assistant in development as a Computer Engineering final degree project (TFG) at the Universitat Oberta de Catalunya (UOC).

Its central question is how much useful assistance can be achieved on ordinary computers by combining specific computational techniques, conventional software, existing applications and retained information, rather than relying on a single powerful AI model.

The owner controls the application's behaviour, information and computational resources. CPU-only operation is a design target; a large language model is optional.

## What makes escorIA different?

escorIA is designed to combine three aspects of personal computing:

- **Everyday assistance:** a desktop companion gives the owner convenient access to useful functionality and its outcomes.
- **Programmable behaviour:** reusable functions, called **Operations**, can perform ordinary computer actions or computational tasks. Owners can combine them into **Routines** using Java and expose the resulting functionality as another Operation.
- **Experimentation:** an advanced dashboard makes it possible to run, compose and inspect Operations, compare compatible implementations and examine their actual results and execution measurements.

Different algorithms and models can provide the same functional contribution. For example, a Routine could resolve an application mentioned in a request using an alias, a lexical comparison or a suitable semantic model, then launch the chosen application through ordinary OS functionality.

A resident core can continue work independently of the visible interface. Information prepared in one execution can be retained and reused in another, improving later results or reducing waiting. Intelligence is therefore a property we seek through the combination of computational contributions, software and work performed at appropriate times.

These are design objectives, not claims about features already available.

## Development status

**The Stage 1 SDD has been accepted and production implementation is organized into Plans A–G. There is not yet a complete application to install or run.**

| Stage | Objective |
| --- | --- |
| [Stage 1](STAGE-1.md) | Build a working resident core and functional dashboard, with a versatile initial repertoire of real Operations, editable Java Routines and inspectable execution. |
| Stage 2 | Develop the everyday companion experience and explore, evaluate and select useful behaviours using the Stage 1 application. |

The Stage 1 SDD was accepted in [PR #71](https://github.com/DidacLL/escorIA/pull/71). Isolated experiments and a per-user Windows installation witness have exercised the selected mechanisms. Verification of the completed application and its computational performance follows implementation. [Stage 1 design and verification](documentation/design/READINESS.md)

The selected foundation is Java 25, JavaFX, local TCP/JSON communication and ordinary Java concurrency and runtime tooling. Windows is the initial implementation and verification platform; the common application design is intended to remain independent of platform-specific implementations.

Follow the [open pull requests](https://github.com/DidacLL/escorIA/pulls) for current progress.

## Explore the project

The [documentation index](documentation/README.md) provides the complete product, engineering and development reading paths.

| Document | What it explains |
| --- | --- |
| [Product](documentation/PRODUCT.md) | Intended functionality and owner experience |
| [Project direction](NORTHSTAR.md) | Research motivation, design principles and constraints |
| [Architecture](documentation/ARCHITECTURE.md) | Resident core, interfaces, callable functionality and composition |
| [Engineering models](documentation/design/STRUCTURAL-MODEL.md) | UML, component and deployment structure; linked behavioral and information models |
| [Callable catalog](documentation/design/operations/CATALOG.md) | Stable IDs, Java signatures, families and domain specifications |
| [Initial repertoire](documentation/design/INITIAL-REPERTOIRE.md) | Selected ordinary and computational contributions |
| [Technology selection](documentation/design/TECHNOLOGY.md#11-final-technology-selection--accepted) | Accepted stack and rationale |
| [Verification](documentation/design/READINESS.md) | Stage 1 completion checks and their relationship to the design |
| [Technical feasibility](https://github.com/DidacLL/escorIA/pull/19) | Executable experiments, results and limitations |

## Research and development

escorIA is developed by one engineer with the assistance of independent AI sessions. Git, GitHub, versioned decisions, bounded assignments, technical experiments and independent reviews coordinate the work. The engineer retains authority over scope and integration.

This development environment is itself an example of applying system engineering to the use of AI. It is separate from the architecture of the personal assistant.

- [Development methodology](documentation/DEVELOPMENT-METHODOLOGY.md): engineering process, design decisions and evidence.
- [Technical development environment](documentation/DEVELOPMENT-ENVIRONMENT.md): toolchains, build, platform and reproduction.
- [AI-assisted collaboration](documentation/AI-COLLABORATION.md): external collaboration architecture and experience.
- [AGENTS.md](AGENTS.md): repository instructions and authoritative reading paths for AI collaborators.
- [Academic documents](documentation/tex/): TFG sources in Catalan, including the [original research framing](documentation/tex/PAC0/DidacLlorens_TFG_PAC0.tex), [work plan](documentation/tex/PAC1/DidacLlorens_TFG_PAC1.tex), [architecture report](documentation/tex/architecture/InformeDissenyEscorIA.tex) and [development-environment report](documentation/tex/development/InformeEntornDesenvolupament.tex).

Academic documents use [P3CTeX](https://github.com/DidacLL/P3CTeX). GitHub Actions compiles affected LaTeX documents; successful compilation is not verification of application behaviour.
