# escorIA — Development environment

escorIA is developed and maintained by one engineer assisted by AI services. The development environment combines ordinary software engineering tools, independent AI sessions, shared repository knowledge and execution environments appropriate to the work.

The engineer establishes the product direction, authorizes objectives, decides consequential changes and accepts the resulting work. AI contributors investigate, design, implement, verify and integrate contributions within those objectives.

The development environment is external to escorIA.

## Technical environment

The application uses Java 25, JavaFX and Maven. Git and GitHub provide versioned sources, shared engineering knowledge, contribution history and integration facilities.

The application is cross-platform by design. Windows is the initial implementation and verification platform.

### Reference computer

The following environment was recorded during the November and December 2026 feasibility investigations.

| Resource | Observed environment |
|---|---|
| Computer | MSI P65 Creator 8RD |
| Processor | Intel Core i7-8750H, 6 cores and 12 logical processors |
| Memory | 24 GiB RAM |
| GPU | NVIDIA GTX 1050 Ti, 4 GB |
| Operating system | Windows 10 Pro 22H2 x64, build 19045.7846 |
| Java | Temurin OpenJDK 25.0.5.1+2 |
| JavaFX | OpenJFX 25.0.5.1 |
| Build | Apache Maven 3.9.11 |
| Windows packaging | jlink, jpackage and WiX 3.14.1 |
| Shell | PowerShell 7.6.9 and Windows PowerShell where appropriate |

This is the historical reference environment, not a minimum hardware specification.

The [research record](RESEARCH.md) preserves observations concerning resource consumption, Java compilation, resident execution, desktop behaviour, native libraries and Windows installation. The original reports identify the executed fixtures and reproduction conditions.

### Execution environments

Different engineering activities require different capabilities.

Repository-connected AI sessions can investigate sources, discuss architecture, review changes, prepare documentation and publish authorized contributions.

Local coding sessions can additionally compile and execute software, inspect the filesystem, use development tools and investigate the actual operating environment.

Linux execution is useful for portable Java code, algorithms and other platform-independent investigations. Windows-specific behaviour, interactive desktop functionality, clipboard and screen acquisition, native Windows dependencies and installed application behaviour require the corresponding execution environment.

The engineer can use different AI providers and tools according to their capabilities. A contribution's verification claims concern the environment in which the work was actually performed.

escorIAdev provides convenient access to repository-grounded development knowledge and responsibilities. It is not required for developing escorIA.

## Shared engineering knowledge

The repository provides continuity across contributors, sessions and AI providers.

| Subject | Source |
|---|---|
| Project purpose and engineering principles | [North Star](../NORTHSTAR.md) |
| Product conception | [Product](PRODUCT.md) |
| Application capabilities | [Product map](PRODUCT-MAP.md) |
| Application structure and relationships | [Architecture](ARCHITECTURE.md) |
| Accepted technical refinements | [Technical decisions](TECHNICAL-DECISIONS.md) |
| Delivery objectives | [Delivery stages](../STAGE-1.md) |
| Computational and technical investigations | [Research](RESEARCH.md) |
| Observed development drift | [Drift record](../.agents/DRIFT.md) |
| Academic documentation | [TFG documentation](tex/README.md) |

These sources have different purposes. Research findings, historical implementations, illustrative examples and academic accounts are valuable knowledge without necessarily establishing current product requirements.

Accepted engineering knowledge is maintained in its corresponding source. Temporary working material supports investigations and coordinated contributions. Git history preserves previous decisions, experiments and implementations.

Contributors recover their actual working revision and relevant project knowledge rather than depending on the continuity of a particular conversation or AI service.

## Development methodology

Engineering work begins with the intended functionality and the problem to be solved.

Product requirements describe what escorIA provides. Architecture establishes the relationships and consequential engineering decisions needed to realize it. Implementation uses ordinary software engineering to solve the remaining problems.

Technical design is useful where shared relationships need to be established, alternatives have material consequences or feasibility is uncertain. Ordinary implementation choices belong to the contributor realizing the work.

### Engineering investigation

Investigations can examine existing techniques, libraries, algorithms, models, operating system facilities and alternative implementations.

The original computational investigations demonstrated the value of examining several kinds of computation independently, including conventional algorithms, statistical learning, specialized models and generative computation.

The purpose of investigation is to discover useful possibilities and understand their consequences, not to justify a predetermined implementation.

Independent investigations can explore different approaches to the same objective. Their synthesis compares the actual contributions, limitations, dependencies, computational costs and maintenance implications.

Agreement among AI contributors is not itself evidence of correctness. Contributors can share assumptions or reproduce the same conceptual mistake.

### Feasibility and implementation

Different forms of evidence establish different things.

| Evidence | What it establishes |
|---|---|
| Primary technical sources | Documented capabilities and constraints of a technique or dependency. |
| Isolated executable investigation | Behaviour of a mechanism under specified conditions. |
| Implementation verification | Behaviour of the actual code and its effects. |
| Integrated verification | Behaviour of the application across its interacting components. |
| Computational evaluation | Quality, usefulness and resource costs for the evaluated tasks and techniques. |

A technically feasible mechanism is not necessarily needed by escorIA. A successful implementation check does not establish that its underlying design was appropriate.

Conversely, an unnecessary mechanism can be removed without discarding the functionality, engineering knowledge or experimental evidence associated with it.

The [research record](RESEARCH.md) preserves both successful and unsuccessful investigations. Historical implementations provide material for future engineering without governing the current architecture.

### Application and computational functionality

The development sequence is established in the delivery stages.

Stage 1 first develops and verifies the Core and Dashboard independently of particular computational functionality. Simple Java functionality is sufficient to exercise the application.

Once the application works, computational investigation and functionality development use escorIA itself as an experimental environment.

This separation prevents the properties of particular algorithms, models, libraries or experimental workloads from determining the structure of the application.

## AI-assisted collaboration

The engineer can authorize direct contributions or coordinated development Plans.

Responsibilities describe ways of contributing to the project. They are not independent services, mandatory procedural stages or necessarily separate AI agents.

| Responsibility | Purpose |
|---|---|
| PM peer | Discuss product direction, engineering decisions, priorities and project progress with the engineer. |
| Orchestrator | Coordinate the realization of an authorized Plan and take responsibility for its integrated result. |
| Worker | Realize a contribution using the established product and engineering knowledge. |
| Cohesion | Examine shared relationships and combined behaviour across contributions. |
| Anti-Drift | Examine whether the work serves the actual product and whether its mechanisms are proportionate. |
| Repository maintenance | Identify and resolve evidenced defects, regressions, maintainability problems and consumed working material. |
| LaTeX expert | Develop and verify the Catalan academic documentation using P3CTeX. |

The operational instructions are maintained in [AGENTS.md](../AGENTS.md) and the [responsibility guides](../workflows/).

### Coordination

An authorized Plan has an identified objective, branch and pull request. Its contributions can be divided according to their actual responsibilities and dependencies.

Independent contributions can proceed concurrently using isolated working copies where appropriate. Dependent work uses the actual results of preceding contributions.

The coordinating contributor examines and integrates verified work, resolves discrepancies within the authorized objective and advances dependent contributions.

The engineer decides consequential changes and accepts final delivery.

GitHub provides a shared record of the objective, current revision, contributions, findings and integration status. Handoffs locate actual work and evidence rather than reconstructing the conversation that produced them.

### Independent investigation and review

AI contributors can approach the same engineering question from different perspectives.

Earlier escorIA investigations used independent proposals, comparative synthesis, contrarian assessment and specialist review. These approaches were useful when they exposed assumptions, identified neglected alternatives or established meaningful differences between proposals.

Their value comes from the quality and independence of their contributions, not the number of sessions involved.

Cohesion, Anti-Drift and Maintenance address different questions:

- Whether contributions work together and preserve the intended application behaviour.
- Whether the work is necessary and faithful to the actual product.
- Whether the implementation contains evidenced defects or maintainability problems.

A session can perform several responsibilities. Additional investigation or review is useful when it contributes evidence or engineering understanding.

### Engineering judgment

The development experience has shown that AI contributors can produce detailed, internally consistent designs that misrepresent the product.

Subsequent implementation and verification can reinforce the original misconception. More tests, more documentation or agreement among contributors do not necessarily correct it.

The opposite problem also occurred: attempts to simplify the project removed established functionality, useful distinctions and engineering detail.

The project therefore depends on understanding the actual product and exercising independent engineering judgment. Contributors evaluate proposed mechanisms according to their purpose, not merely their consistency with inherited designs.

## Continuous integration

GitHub Actions provides integration feedback for software and academic documentation.

The December 2026 CI investigation identified unnecessary repeated academic compilation and software changes that could receive a successful status without relevant Java verification.

The resulting [CI implementation](../.github/workflows/latex.yml) selects relevant checks and reuses previously compiled academic artifacts when their inputs remain unchanged.

Its original measurements included:

| Executed check | Observed duration or result |
|---|---|
| Stage 1 Maven verification | 7 seconds with warm dependencies |
| Dashboard Maven verification | 33 seconds |
| Documentation-only verification | Expensive application and academic builds skipped |
| Full academic PDF compilation | 142 seconds, followed by successful publication |

These are historical GitHub Actions step observations, not a general performance benchmark.

The maintained [CI documentation](../.github/README.md) describes the actual workflow and publication behaviour.

CI supports development and integration. It does not substitute for target-platform execution, computational evaluation or engineering judgment.

## Academic development

The TFG documents the research, engineering decisions, development process, experimental evidence and limitations of escorIA.

Academic writing uses Catalan, LaTeX and [P3CTeX](https://github.com/DidacLL/P3CTeX). Local builds and GitHub Actions provide compilation and publication facilities.

The [academic documentation record](tex/README.md) distinguishes milestone submissions, working revisions and the historical development account.

Academic documents preserve the state and evidence available at their respective moments. Subsequent product decisions and engineering corrections are explained prospectively rather than retroactively rewriting the historical work.

## Evaluation of the development approach

The AI-assisted development environment is itself part of the project's engineering experience.

Shared repository knowledge, independent investigations, coordinated implementation and complementary review can help one engineer work with multiple AI services.

The experience also exposes limitations: contextual misunderstanding, correlated assumptions, unnecessary complexity, loss of knowledge, misplaced confidence in verification and differences between execution capabilities.

The effectiveness of the approach must be evaluated through actual development outcomes. No quantified productivity improvement, provider superiority or reduction in engineering effort is assumed.
