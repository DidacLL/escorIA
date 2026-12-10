# escorIA documentation

The software and its engineering are documented independently of the academic reports and agent contributor instructions. The current technical basis is the engineer-accepted Stage 1 SDD at [5561d74](https://github.com/DidacLL/escorIA/tree/5561d74537659bb94d6bbfbd4cd5253a244a7c93). These documents distinguish intended functionality, accepted design, implementation and observed evidence.

## Product and delivery

| Subject | Document |
|---|---|
| Product and owner experience | [Product](PRODUCT.md) |
| Condensed product reference | [Product map](PRODUCT-MAP.md) |
| Engineering purpose and constraints | [North Star](../NORTHSTAR.md) |
| Delivery scope and Stage 2 boundary | [Stage 1](../STAGE-1.md) |
| Selected initial functionality | [Initial repertoire](design/INITIAL-REPERTOIRE.md) |
| Routine authoring and examples | [Routine authoring](ROUTINE-AUTHORING.md) |

## Software engineering

| View | Owning specification or model |
|---|---|
| Requirements and owner use cases | [Product use cases and Stage 1 owner journeys](design/REQUIREMENTS.md) |
| System context and architectural relationships | [Architecture](ARCHITECTURE.md) |
| Callable abstractions and Java API | [Callable model](design/CALLABLES.md), [technical design](design/CALLABLES-TECHNICAL.md) |
| Processes, protocol, configuration, execution and deployment | [Application model](design/APPLICATION.md), [technical design](design/APPLICATION-TECHNICAL.md) |
| UML class relationships, module dependencies and deployment | [Structural model](design/STRUCTURAL-MODEL.md) |
| Sequences and lifecycles | [Behavioural model](design/BEHAVIOURAL-MODEL.md) |
| Identity, ownership, representation and lifetime | [Information model](design/INFORMATION-MODEL.md) |
| Dashboard interactions and presentation | [Dashboard](design/DASHBOARD.md) |
| Operation signatures, algorithms, settings and dependencies | [Domain specifications](design/operations/README.md), [callable catalog](design/operations/CATALOG.md), [domain class models](design/operations/TYPE-MODELS.md) |
| Selected technologies and alternatives | [Technology evaluation](design/TECHNOLOGY.md) |
| Verification criteria and available evidence | [Readiness and verification](design/READINESS.md) |

The structural, behavioural, information and requirements views describe the accepted design. The owning specifications remain the sources of contractual detail. A diagram does not create another interface, data store or obligation. As production classes and messages become available, reconcile these views with actual code and verification.

## Development

- [Development methodology](DEVELOPMENT-METHODOLOGY.md): engineering process, design decisions, research, integration and verification, with concrete development evidence.
- [Technical development environment](DEVELOPMENT-ENVIRONMENT.md): tooling, working environments, builds, tests, installation and reproduction.
- [AI-assisted collaboration](AI-COLLABORATION.md): the design and experience of the collaboration environment, separate from the application.
- [Agent contributor instructions](../AGENTS.md) and [role workflows](../workflows/): operational sources, not product architecture or human-facing engineering manuals.
- [Continuous integration](../.github/README.md): selective Maven checks, TeX compilation and academic publication.
- [Current development progress](https://github.com/DidacLL/escorIA/pulls): Plan branches and integration status.

Installation, user guidance and production extension instructions must describe the delivered software. Historical witnesses establish feasibility, not a released application or verified production build command.

## Academic work

The [Catalan TFG sources](tex/) and [published PDFs](https://didacll.github.io/escorIA/documentation/) document the academic research and engineering work. They can draw on the software design, development methodology and experimental evidence without governing the product independently. Submitted reports describe their historical cutoffs; the evolving product documentation describes current design and implementation.
