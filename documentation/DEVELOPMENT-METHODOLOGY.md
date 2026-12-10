# Development methodology

escorIA is developed by one engineer with AI assistance. The engineer determines the application, its scope and consequential design choices, and accepts contributions. Software engineering serves the product purpose defined in [North Star](../NORTHSTAR.md), [Product](PRODUCT.md) and [Stage 1](../STAGE-1.md). AI collaboration is a development activity outside the application.

## Requirements and design

Product definition establishes the desired owner experience: useful functionality under owner control, composition of ordinary software with specific computational contributions, and benefit from retained information and work performed before it is needed. Stage 1 selects the application foundation needed for implementation and subsequent experimentation.

| Engineering question | Owning source |
|---|---|
| Product purpose and intended behaviour | [North Star](../NORTHSTAR.md), [Product](PRODUCT.md) |
| Delivery scope | [Stage 1](../STAGE-1.md) |
| System relationships | [Architecture](ARCHITECTURE.md), [callable design](design/CALLABLES.md), [application design](design/APPLICATION.md) |
| Technology selection | [Technology](design/TECHNOLOGY.md) |
| Shared Java contracts, compilation and execution | [Callable technical design](design/CALLABLES-TECHNICAL.md) |
| Process structure, direct invocation, settings and installation | [Application technical design](design/APPLICATION-TECHNICAL.md) |
| Concrete functionality and computation | [Initial repertoire](design/INITIAL-REPERTOIRE.md), [domain designs](design/operations/README.md) |
| Owner interaction and presentation | [Dashboard](design/DASHBOARD.md) |
| Implementation acceptance | [Readiness](design/READINESS.md) |

The technical designs realize the product and delivery needs. They establish shared contracts and decisions where necessary for coherent implementation, while ordinary local implementation choices remain with the contributor. Consequential decisions are resolved with the engineer. The accepted sources supply the context for development and review.

## Engineering investigation and design synthesis

The initial repertoire was selected to offer complementary ordinary and computational functionality. The [accepted repertoire](design/INITIAL-REPERTOIRE.md) and [technology evaluation](design/TECHNOLOGY.md) record the selected contributions, alternatives and suitability considerations. The detailed domain designs connect each selected Operation to its actual Java contract, technique, settings, dependencies and verification cases. They also establish compatible representations and meaningful compositions.

Research and engineering investigation consider the intended task, available techniques, local resources, actual library interfaces and implementation feasibility. A reported benchmark is evidence about its particular task, metric, inputs and execution conditions. The computational contribution of an implementation is evaluated through its actual outputs and the costs of producing them. A valid computation can produce an imperfect answer.

Shared design choices are substantiated by executable feasibility where material uncertainty exists. The [verification basis](design/READINESS.md) records the Java callable, IPC, compiler, desktop and installed Windows evidence used in establishing the current technical design.

## Technical decisions and their verification basis

| Product or engineering need | Accepted design | Evidence and implementation verification |
|---|---|---|
| Compose owner-authored behaviour | Ordinary Java callable API and compiled Routine bodies | [Java design](design/CALLABLES-TECHNICAL.md); [integrated use and extension](design/READINESS.md#integrated-use-and-extension-verification) |
| Work independently of the visible interface | Independent core and dashboard JVMs, local communication and core-owned execution | [Application design](design/APPLICATION-TECHNICAL.md#processes-and-lifetime); [installed feasibility](design/READINESS.md#installed-windows-feasibility) |
| Use and inspect established functionality | JavaFX dashboard, actual inputs and outcomes, observed constituent calls | [Dashboard](design/DASHBOARD.md); [requirement-to-verification map](design/READINESS.md#requirement-to-verification-map) |
| Combine useful techniques on ordinary hardware | Selected ordinary and computational Operations; optional LLM and appropriate local resources | [Repertoire](design/INITIAL-REPERTOIRE.md); [domain verification](design/operations/README.md) |
| Reuse earlier work | Functionality explicitly retains and reads information meaningful to later computation | [Saved source, settings and retained information](design/APPLICATION-TECHNICAL.md#saved-source-settings-and-retained-information); [advance-preparation verification](design/READINESS.md#integrated-use-and-extension-verification) |
| Deliver and extend a Windows application | Maven JARs, linked runtime with compiler, installed launchers and selected native libraries | [Installation design](design/APPLICATION-TECHNICAL.md#installation-and-verification); [installed Windows acceptance](design/READINESS.md#installed-windows-acceptance) |

The [technical development environment](DEVELOPMENT-ENVIRONMENT.md) documents the actual toolchain, reference platform and reproducible feasibility evidence. Feasibility of a mechanism and acceptance of the completed application are distinct engineering results.

### Observed engineering lessons

The installed Windows witness exercised the compiler, separate launchers and selected native libraries together, beyond isolated checks of their individual capabilities. Its results informed the accepted installer path and native deployment arrangements, as recorded in [installed Windows feasibility](design/READINESS.md#installed-windows-feasibility). The resource measurements also revealed idle frontend CPU use and memory retained after compilation. Such evidence is useful for evaluating actual product suitability, but does not establish additional requirements. In particular, sequential native-load compatibility does not demonstrate concurrent computational performance.

Independent review of the documentation has exposed discrepancies between explanatory representations and the accepted Java and application contracts despite successful document checks. This demonstrates the value of checking semantic relationships and actual examples against their owning sources. The relevant technical definitions remain in the accepted design; verification of explanatory models does not authorize changing those definitions. A successful feasibility proof establishes the exercised behavior, not by itself the necessity of the mechanism.

## Implementation and integration method

The [Stage 1 integration PR](https://github.com/DidacLL/escorIA/pull/84) coordinates the delivery of the accepted design. The individual Plans establish the shared executable foundation, resident core, functional Operations, dashboard, Windows delivery and documentation. Their approved descriptions define their respective outcomes and dependencies.

| Plan | Engineering contribution |
|---|---|
| [A](https://github.com/DidacLL/escorIA/pull/85) | Executable shared foundation |
| [B](https://github.com/DidacLL/escorIA/pull/86) | Resident core and execution |
| [C](https://github.com/DidacLL/escorIA/pull/87) | Computer, documents and recognition |
| [D](https://github.com/DidacLL/escorIA/pull/88) | Semantic, textual and structural computation |
| [E](https://github.com/DidacLL/escorIA/pull/89) | Functional dashboard |
| [F](https://github.com/DidacLL/escorIA/pull/90) | Windows delivery and integrated verification |
| [G](https://github.com/DidacLL/escorIA/pull/91) | Project documentation |

Work uses the relevant accepted contracts and actual revision. Contributions are integrated through Git branches and PRs. Dependencies between contributions are resolved using their actual outputs; independent concurrent edits use isolated working copies when appropriate. Verified intermediate contributions are integrated within the authorized objective. The engineer accepts final delivery. The [AI collaboration document](AI-COLLABORATION.md) describes the environment supporting this engineering work.

## Verification and validation

The [requirement-to-verification map](design/READINESS.md#requirement-to-verification-map) relates the delivery requirements to observable checks. The domain specifications define concrete expected outcomes, input constraints, failure cases and verification fixtures. Dashboard verification exercises the actual owner journeys; installed verification combines the application processes, runtime compiler, local communication and native dependencies.

| Evidence | What it establishes |
|---|---|
| Relevant primary technical sources | Documented capabilities and constraints of a technique or dependency |
| Compilation and representative typed calls | Compatibility of the actual Java declarations and composition paths |
| Executed domain fixtures | Behaviour and effects under specified inputs and conditions |
| Integrated installed verification | Application behaviour across the actual process, UI, compiler and native boundaries |
| Computational comparison | Output quality and resource costs for defined workloads and techniques |

Review compares actual changes and checks with the accepted application and the contribution's objective. CI is itself a software engineering artifact: it should select checks that provide relevant evidence, avoid redundant expensive computation, and preserve the distinction between successful compilation and actual application behaviour. The [10 December CI reconciliation and measurements](DEVELOPMENT-ENVIRONMENT.md#continuous-integration-as-a-development-artifact) document the concrete shortcomings, implementation and limits of this approach. Optimizing feedback is part of supporting concurrent development, not a reason to create a separate review gate. A verified local contribution must remain coherent with its callers, consumers and the integrated product. Findings concern evidenced discrepancies and their engineering consequences. Cohesion, Anti-Drift and Maintenance provide complementary review perspectives where useful; their operational guides are in [workflows](../workflows/).

## Research and academic work

The research investigates useful local assistance, computational alternatives, composition and reuse under resource constraints. Experimental evidence distinguishes actual results, settings, measurement boundaries and limitations. The [experimental Plan I](https://github.com/DidacLL/escorIA/pull/93) and [academic Plan H](https://github.com/DidacLL/escorIA/pull/92) have their own objectives. The academic reports explain the research, engineering process and results; they do not supply a separate product specification. The design and verification of the delivered application are documented in the engineering corpus.
