# escorIA development methodology

## Engineering purpose and approach

escorIA is developed by one engineer assisted by independent AI sessions. The product is an experimental personal assistant, not a framework for coordinating those sessions. The engineer determines intended behavior, accepts consequential design decisions and integrates contributions. The project applies software engineering to a novel design problem: useful local assistance must arise from complementary software and computational techniques, not an assumed omnipotent model. The same system-thinking principle informs the engineering process, but the development environment is external to the application.

Development is incremental, evidence-driven and deliberately allows investigation and correction. A feature idea is not automatically a requirement; a feasible mechanism is not automatically a necessary design choice. The accepted product, delivery scope, architecture and detailed contracts are distinct sources. Decisions are made at the level where the required behavior is established, and implementation resolves ordinary local choices without asking the engineer to prescribe every class. A Plan represents a concrete coordinated outcome, not a fixed sequence of prompts or a permanent service.

## Requirements and design progression

The [original product definition](https://github.com/DidacLL/escorIA/blob/dbe722f1a7ced69a8231bc5a7c6f766d1d583186/documentation/PRODUCT.md) used 16 exploratory situations to express the desired owner experience, including direct use, context, prior preparation and information reuse. These were illustrations, not selected delivery features. The initial engineering difficulty was to translate that intent into a useful repertoire and a realizable architecture without simply choosing an arbitrary minimal demonstration. Early proposals repeatedly treated exploratory examples and plausible abstractions as accepted obligations. The unsuccessful design iterations [#8](https://github.com/DidacLL/escorIA/pull/8) and [#9](https://github.com/DidacLL/escorIA/pull/9) were closed without merge. The [#10](https://github.com/DidacLL/escorIA/pull/10) and [#12](https://github.com/DidacLL/escorIA/pull/12) work separated the initial experimental foundation from subsequent feature selection. The subsequent [consolidation #13](https://github.com/DidacLL/escorIA/pull/13) separated current definitions from rejected drafts and established a bounded Stage 1. This was refined through [#17](https://github.com/DidacLL/escorIA/pull/17): the foundation must be sufficiently versatile for subsequent experimentation, not a minimal architecture demonstration or an exhaustive capability catalog. A stakeholder interview in the consolidation recovered the engineer's own descriptions of the intended behavior instead of using successive AI-generated drafts as substitutes for elicitation. The [engineer decision record](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/pm-peer/stage1/DECISIONS.md) preserves the rationale.

The current source hierarchy reflects this work:

| Engineering question | Owning result |
|---|---|
| Why the application exists and which qualities matter | [NORTHSTAR](../NORTHSTAR.md) and [product](PRODUCT.md) |
| What the first delivery must accomplish | [STAGE-1](../STAGE-1.md) and its [requirements view](design/REQUIREMENTS.md) |
| How functionality, independent execution and interfaces relate | [Architecture](ARCHITECTURE.md) and logical callable/application designs |
| Which mechanisms and technologies realize those relationships | [Technology evaluation](design/TECHNOLOGY.md), technical callable/application specifications |
| What concrete functionality is sufficient and technically useful | [Selected repertoire](design/INITIAL-REPERTOIRE.md) and six domain designs |
| How the owner actually uses it | [Dashboard functional design](design/DASHBOARD.md) |
| How the integrated product is demonstrated | [Readiness](design/READINESS.md) and executable domain/installed checks |

The logical and technical architecture work in [#15](https://github.com/DidacLL/escorIA/pull/15) selected Java/JavaFX after comparing runtimes, OOP and native-code authoring, concurrency, desktop UI, OS access, packaging and local computation. This was a whole-application choice, not a choice based on language popularity or one synthetic benchmark. The selection left particular optional computational libraries to the repertoire design. Technical feasibility then tested the questions that could invalidate it.

## Discovery and comparative engineering research

The first repertoire research [#18](https://github.com/DidacLL/escorIA/pull/18) used independent investigations of classical, specialist neural, generative and computer functionality. A shared exploratory catalogue could anchor investigations despite explicit instructions that it was not a constraint. It nevertheless produced useful findings, including algorithms that did not become part of the initial synthesis. The complementary [#33](https://github.com/DidacLL/escorIA/pull/33) started from existing software, algorithms, statistical techniques and actual model capabilities instead, reserving the first proposal for comparison. This separated discovery from evaluation of the existing selection.

The [comparative synthesis](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/orchestrator/computational-discovery/SYNTHESIS.md) retained useful earlier results and added text-version edits and feasible allocation, and strengthened fitted classification and prepared numerical estimation. Selection considered complementarity, composability, resource fit, implementation cost, ordinary owner functionality and research value. Not every capable algorithm warrants a shipped Operation. Benchmark scores were qualified by task, metric, language and execution conditions; aggregate and retrieval scores could not be substituted, and incompatible speech throughput figures were removed. The observed selection supports the value of independent starting questions; it is not a controlled experiment isolating the effect of prompts or provider diversity.

The [six-domain detailed design #38](https://github.com/DidacLL/escorIA/pull/38) then defined real Java request/results, algorithms, failure/absence semantics, direct acquisition, settings and concrete verification cases. The designs were reconciled across domains, for example actual Path and ApplicationRef identity, source spans, raster handoff, compatible retained representations and shared lexical/encoder/generator dependencies. Detailed design did not create an Operation taxonomy or require families for all callables. [Windows proof results](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/worker/operation-design/windows-proof/REPORT.md) informed changes to Windows reparse-point behavior, audio resampling, native loading and algorithm verification. Imperfect semantic results remained useful experimental evidence rather than motivating a generic correctness layer.

## Engineering decisions and their evidence

An architectural decision is valuable because of what it makes possible for the product. The selected choices below are examples of how a product need, an engineering decision and its concrete evidence differ. The exact accepted solution belongs to the linked specification, not this retrospective.

| Need or engineering question | Accepted realization and trade-off | Relevant evidence |
|---|---|---|
| Compose owner-authored functionality without inventing a language or interpreting workflow definitions | Ordinary Java Operations and Routines, a shared typed API, compilation with the bundled JDK and normal class loading | [Callable model](design/CALLABLES-TECHNICAL.md); [Java feasibility](https://github.com/DidacLL/escorIA/issues/24); [installed compiler witness](https://github.com/DidacLL/escorIA/issues/81) |
| Work while the visible interface is closed; deliver answers to the call that needs them | Independent resident core and frontend processes, ordinary local TCP/JSON, asynchronous top-level invocation and synchronous in-process composition | [Application design](design/APPLICATION-TECHNICAL.md); [IPC experiment](https://github.com/DidacLL/escorIA/issues/26) |
| Present useful functionality to ordinary owners and expose detail to experimenters | Functional JavaFX dashboard with shared invocation/inspection surfaces, plain Java body editor and contract-specific controls; companion presentation remains Stage 2 | [Dashboard design](design/DASHBOARD.md); [JavaFX experiment](https://github.com/DidacLL/escorIA/issues/27) |
| Enable useful work on modest hardware without making an LLM mandatory | Ordinary algorithms and focused local techniques; optional compatible model-backed Operations; retain useful intermediate values where their consuming computation needs them | [Repertoire](design/INITIAL-REPERTOIRE.md); [domain proof](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/worker/operation-design/windows-proof/REPORT.md) |
| Verify actual direct and nested contributions | Common final Java call boundary records entry, outcome, measurements and reported effects; observation is independent of direct argument acquisition | [Callable observation](design/CALLABLES-TECHNICAL.md#invocation-and-inspection); [installed witness](https://github.com/DidacLL/escorIA/issues/81) |
| Deliver a usable application rather than a developer-only proof | Ordinary Maven outputs, linked Java runtime with compiler, per-user MSI and separate writable data; native dependencies staged for the actual implementation | [Installation design](design/APPLICATION-TECHNICAL.md#installation-and-verification); [installed witness](https://github.com/DidacLL/escorIA/issues/81) |

The selected stack is a solution to these combined engineering questions; it is not itself the product's purpose. Its [technology evaluation](design/TECHNOLOGY.md) preserves the considered alternatives and material trade-offs. Earlier proofs are useful for choosing and checking mechanisms, but the installed product has its own acceptance.

## Feasibility as engineering evidence

A feasibility question should identify the property that matters and an observation that can distinguish success from a plausible but false claim. [PR #19](https://github.com/DidacLL/escorIA/pull/19) exercised typed Java composition, runtime compilation/loading, independent processes, local messages, actual JavaFX interaction and resource use. It did not implement the application. In the IPC investigation [#26](https://github.com/DidacLL/escorIA/issues/26), the initial result did not actually assert reverse response arrival even though it claimed out-of-order correlation. The [corrected executable proof](https://github.com/DidacLL/escorIA/commit/c54d397170109a16bdc3a7e436639b58b0a62273) sends slow then fast requests, observes reverse completion and asserts matching IDs. The correction strengthened the evidence without introducing a production transport feature.

The [installed Windows witness #81](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/worker/stage1-recovery-sdd/installed-feasibility/REPORT.md) addressed interactions between otherwise feasible mechanisms: packaged JDK compiler and shared API classpath, two launchers, file lock and reattachment, direct acquisition and actual call inspection, and OCR, Vosk and E5 running within the installed process in both tested native-load orders. A WiX ICE64 failure demonstrated a concrete installer-path defect. Native payload extraction conflicted when Vosk and OCR resources shared locations. The final tested packaging arrangements informed the owning application and dependency specifications. These are engineering decisions derived from actual behavior, not a general-purpose installation manager.

The [technical environment](DEVELOPMENT-ENVIRONMENT.md) records toolchains and evidence. Exact commands, configurations, fixtures and measured results remain recoverable at their tested revisions. The integrated acceptance of production functionality is a separate task.

## Design review and recovery

Design review has two questions: does the design satisfy the product, and does the proposed mechanism deserve to exist? Checking correctness within a mechanism does not establish its necessity. The history provides several specific examples.

| Evidence | Actual issue and engineering response |
|---|---|
| [#8](https://github.com/DidacLL/escorIA/pull/8), [#9](https://github.com/DidacLL/escorIA/pull/9) | Unaccepted Operation taxonomies and conflated responsibilities survived successive local revisions. Rejected baselines were retained as history rather than reused as specifications; the next design was grounded in accepted intent. |
| [#15 review verdict](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/maintenance/pr15-audit/VERDICT.md) | Five perspectives identified three material issues: bypass of observable owner-input Operation, unnecessary live activation/version lifecycle, and ambiguous incompatible-core startup. The [corrected revision](https://github.com/DidacLL/escorIA/commit/cc9038d78e30f4738a0c2b9f5c6b353104437205) retained the architecture and bounded the corrections. Later accepted SDD decisions supersede intermediate transport and reload details. |
| [#51](https://github.com/DidacLL/escorIA/pull/51), [#57](https://github.com/DidacLL/escorIA/pull/57) | Local integration and dashboard reviews found genuine input/observation/presentation issues. Subsequent integration overgeneralized direct/observed-value representation, reusable codecs and bounded retrieval. A 1 MiB fixture line limit was promoted into a product constraint, leading to pagination and additional protocol obligations. The [engineer's correction](https://github.com/DidacLL/escorIA/pull/57#issuecomment-7256275611) and [actual removal](https://github.com/DidacLL/escorIA/commit/eec7da915c2063e4d7387034b698b7cf9e2b20e0) preserved real argument acquisition, observations and presentation without the generalized machinery. |
| [#65 investigation](https://github.com/DidacLL/escorIA/blob/e9a98fbab5e23c0a4389827b57937b9dd4e7f1fe/.agents/orchestrator/stage1-redirection/HARNESS.md) | The problem was not simply that individual AI workers violated instructions. The choice of premises and downstream acceptance could propagate speculative mechanisms through apparently coherent contributions. Compare the earlier repertoire discovery and executable proofs with the failed integration. |
| [#76](https://github.com/DidacLL/escorIA/issues/76), [correction](https://github.com/DidacLL/escorIA/commit/ac6e92425aba0626ec1ead628d5dada05f6d76b0) | Removal of excessive obligations initially led to replacement mechanisms: AF_UNIX, invocation-time Java expression compilation and snapshots. Passing demonstrations did not justify the new mechanisms. The recovery returned to the functional need and ordinary TCP, direct argument conversion and actual logging. |
| [#70 integration](https://github.com/DidacLL/escorIA/commit/dc19f7a0108084bff9f9aa9a4185edfc76ea83bd), [#71 closeout](https://github.com/DidacLL/escorIA/pull/71) | Individually accepted simplifications had lost module, dependency and integrated verification details. Recovery restored those details, completed the installed witness and removed consumed working material while preserving immutable evidence. |

The five #15 reports were an application-level ensemble of independent review perspectives with an integrating judgment, informally called MoE during development; this is not a neural-network mixture-of-experts architecture. Their value included rejecting unsupported recommendations and retaining the useful design, not just discovering issues. The [verdict and underlying reports](https://github.com/DidacLL/escorIA/tree/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/maintenance/pr15-audit) record the actual case. The lesson is not to maximize review volume or automatically reject complex functionality. A finding must connect an actual specification or behavior to an accepted need and an observable consequence. Independent perspectives can identify discrepancies, but their conclusions need integrative judgement. A correction must preserve the useful behavior and detail of the whole system. The accepted Stage 1 SDD at [5561d74](https://github.com/DidacLL/escorIA/tree/5561d74537659bb94d6bbfbd4cd5253a244a7c93) resulted from this recovery and engineer acceptance. It is the basis for implementation, not a mandate to revisit rejected alternatives.

## Implementation and integration method

The [Stage 1 integration PR](https://github.com/DidacLL/escorIA/pull/84) decomposes delivery around concrete shared artifacts. Plan A establishes the production Maven modules, public Java API, protocol and initial real invocation. Plans B–E consume that foundation: resident execution and Routines, computer/document/recognition functionality, computational functionality, and JavaFX dashboard. Independent work is possible only where dependencies and write scopes permit it. Plan F assembles and verifies the installed application, including native dependencies and complete owner journeys. Plan G supplies the project documentation and practical guidance as implementation becomes available.

Implementation evidence must follow the actual code. The callable API is a shared contract, not a temporary witness API. A core registration, frontend editor and domain implementation must agree on actual accepted values, and the final invocation path must preserve the defined call boundary. In-process composition and direct acquisition differ intentionally. Settings, source compilation and inspection cross multiple component boundaries, so local unit success is insufficient to establish the combined owner behavior.

The [accepted implementation roadmap](https://github.com/DidacLL/escorIA/blob/6a8dfca463217c8052bd8bf9d617de9528236dfe/.agents/pm-peer/stage1/ROADMAP.md) defines the relationships between delivery Plans. The following diagram represents that decomposition at preparation time, not the current status of each branch.

~~~mermaid
flowchart LR
    S["Accepted Stage 1 SDD"]
    A["A: production shared foundation"]
    B["B: resident core and execution"]
    C["C: computer, documents, recognition"]
    D["D: semantic, textual and structural computation"]
    E["E: dashboard"]
    F["F: Windows delivery and integration"]
    G["G: project documentation"]
    H["H: academic reports"]
    I["I: experimental work"]
    Delivery["Integrated Stage 1 delivery"]
    S --> A
    A --> B
    A --> C
    A --> D
    A --> E
    A --> F
    B --> F
    C --> F
    D --> F
    E --> F
    S --> G
    S --> H
    S --> I
    F -->|"verified delivery evidence"| G
    F --> Delivery
    G --> Delivery
    F -. "installed verification evidence" .-> H
    B -. "relevant actual functionality" .-> I
    C -. "relevant actual functionality" .-> I
    D -. "relevant actual functionality" .-> I
    I -. "experimental results" .-> H
~~~

A–G have their own integration branches targeting the Stage 1 branch. The integration PR targets main; F verifies the integrated application. H and I have separate PRs targeting main and are not software merge prerequisites. G, H and I can prepare work from the accepted design before implementation completes; their implementation-dependent claims use the relevant actual revisions, including available A–E contributions before F's complete delivery. F can prepare packaging after A supplies real build outputs, while final acceptance needs B–E integrated. This graph expresses those dependencies without making the individual experimental or academic work wait for the full delivery. Actual progress is recoverable from the [open PRs](https://github.com/DidacLL/escorIA/pulls).

The Git and AI-session coordination mechanisms are described separately in [AI-assisted collaboration](AI-COLLABORATION.md). They are not additional product design components.

## Verification and validation

| Evidence kind | What it establishes | What it does not establish |
|---|---|---|
| Primary API/library documentation | Supported interfaces and documented mechanisms | Actual compatibility, target installation or quality |
| Compiled declarations and representative calls | Type correctness and available composition paths | Functional correctness or full application behavior |
| Isolated executable fixture | Behavior of a mechanism on specified inputs/environment | Integrated application completion |
| Domain functional verification | Concrete outcomes, invariants, failure and actual effects | Full owner journey or broad semantic quality |
| Integrated installed verification | Real product behavior through its UI/core and native/runtime boundaries | Performance across untested hardware or every OS |
| Controlled computational comparison | Outcomes and costs under defined cases/settings and measured boundaries | Universal superiority or correctness |
| Academic document build | TeX construction, references and rendered artifact availability | Engineering correctness or runtime behavior |

The existing [requirement-to-verification map](design/READINESS.md#requirement-to-verification-map) traces delivery capabilities to observable tests. Domain specifications supply expected results and difficult cases: Unicode and actual file effects, source offsets and line reconstruction, choice and score semantics, numerical precision, matching/allocation oracles, and raster/audio coordinates. Dashboard journeys exercise discovery, authoring, use, inspection and interaction. Tests that need a real Windows desktop or installed package require that environment. Semantic quality must be measured independently of execution success.

## Research and academic relation

Product engineering validates the selected application and its actual usefulness. Research compares concrete techniques, compositions and preparation/reuse under limited resources, preserving inputs, versions, settings, measurements and negative findings. The experimental Plan I and academic Plan H have separate objectives and integration from the Stage 1 product delivery. Academic documents report the development process, research, actual results and deviations from earlier plans; they do not reinstate superseded engineering scope.

The history shows real engineering progress and real failures in AI-assisted design. It does not establish a quantified gain in productivity, token efficiency, cost or provider superiority. Any such claim requires suitable evidence. The collaboration method remains subject to improvement through observed development outcomes.
