# Agent drift — historical patterns

Observed AI assumptions that caused incorrect decisions or unnecessary complexity in escorIA. These are precedents, not rules, requirements or evidence that similar changes are defective.

## Product and scope

- **Framework over product:** Reduced the assistant to Operation/Routine primitives, omitting integrated owner functionality, interaction, retained information and independent activity.
- **Invented requirements:** Promoted examples, academic experiments, speculative features, UI layouts or release phases into accepted scope.
- **Mandatory AI:** Assumed conversation, inference or generated responses were prerequisites for functionality.
- **Conflated responsibilities:** Turned UI, interactions, information, computational implementations and Operations into artificial Operation categories.

## Architecture

- **Unnecessary infrastructure:** Introduced generic orchestration, provider/plugin layers, recovery policies, provenance tracking or validation mechanisms without accepted needs.
- **Incorrect composition:** Confused Routine membership with invocation arguments, invented composite categories or assigned generic workflow responsibilities to Routines.
- **Inference authority:** Treated computational results as commands requiring universal approval or validation instead of ordinary results interpreted by their callers.
- **Owner distrust:** Imposed security restrictions on owner-chosen code beyond the established execution model.

## Documentation and development

- **Semantic rewriting:** Lost accepted definitions or introduced unsupported relationships while simplifying, reorganizing or rewriting documents.
- **Rejected-source reuse:** Recycled rejected MVP/SDD drafts as specification baselines instead of deriving requirements from accepted sources.
- **Anchored investigations:** Independent repertoire investigations shared an exploratory capability catalogue, biasing discovery toward already proposed contributions. [PR #18's brief](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/orchestrator/functional-repertoire/BRIEF.md) included the catalogue; [PR #33's brief](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/orchestrator/computational-discovery/BRIEF.md) reserved it for comparison after source-led discovery.
- **Benchmark context loss:** Reused figures without preserving the measured task, metric, language or execution conditions. [PR #33's synthesis](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/orchestrator/computational-discovery/SYNTHESIS.md#evidence-limits-and-decision) distinguishes BGE's English aggregate and retrieval scores and removes incompatible Piper throughput figures without a common benchmark.
- **Additive design obligations:** Extended inherited mechanisms before establishing their necessity. In #57, general codec/reuse machinery and a prototype transport limit generated further representation and inspection requirements. See the [engineer correction](https://github.com/DidacLL/escorIA/pull/57#issuecomment-7256275611).
- **Replacement and feasibility bias:** In #76, removing unnecessary security, conversion and capture obligations led to AF_UNIX, invocation-time Java expression compilation and snapshots. Passing isolated proofs did not establish product need; the orchestrator accepted them before correcting them ([#76](https://github.com/DidacLL/escorIA/issues/76), [correction](https://github.com/DidacLL/escorIA/commit/ac6e92425aba0626ec1ead628d5dada05f6d76b0)). #81's evidenced native/installer fixes are a positive contrast ([witness](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/worker/stage1-recovery-sdd/installed-feasibility/REPORT.md)).
- **Local acceptance and overcorrection:** #70's individually accepted changes did not initially form a complete SDD; simplifying lost module, dependency and integrated verification detail, restored at [dc19f7a](https://github.com/DidacLL/escorIA/commit/dc19f7a0108084bff9f9aa9a4185edfc76ea83bd).
- **Consumed material as active context:** #71 retained completed research, briefs and temporary scripts after incorporating their results. [Closeout](https://github.com/DidacLL/escorIA/commit/3c50bd19beb3c65cad8b0b4399c365746d7be0bd) preserved the evidence at immutable revisions instead.
- **Authority confusion:** Mixed historical notes, academic material, proposals and accepted definitions; failed to propagate accepted decisions into current agent-facing references.
- **Documentation drift:** Duplicated reading paths, repeatedly rewrote accepted Plans or introduced administrative requirements without practical benefit.
- **P3CTeX misuse:** Reintroduced obsolete helpers, duplicated preamble functionality or treated project-specific tooling as generic LaTeX.
- **Superficial architecture:** Produced diagrams or descriptions without meaningful system relationships, responsibilities or engineering rationale.

Historical similarity alone does not establish a defect. Current accepted sources and verified changes determine whether a finding is valid.

## Stage 1 recovery, December 2026

The original callable model expanded ordinary composition into a runtime framework. Discovery research became a compulsory public catalogue, and Dashboard, transport and verification requirements then followed that catalogue. Passing checks confirmed parts of the resulting design while leaving usefulness and actual semantic behaviour unresolved. The failed production design and all its implementations were withdrawn on 12 December. The [research record](../documentation/RESEARCH.md) preserves the observations and original sources. The [architecture decisions](../documentation/ARCHITECTURE.md) describe the application going forward.

| Historical finding | What the recovery established |
|---|---|
| D01–03 · Invocation and Routines | Reifying constituent Operations as a managed structure, indirect lookup and a separate lifecycle replaced ordinary Java composition. A Routine is an Operation composed of other Operations; the Dashboard's Java source editor does not define the Routine model. Saved source, compiler diagnostics and restart activation were the useful behaviours. |
| D04–06 · Supporting code | Mandatory file, clipboard, screen and OS Operations created wrappers, DTOs, settings and views for ordinary software. Reuse shared Java toolkit methods where useful. Expose functionality as an Operation where it has independent callable value. |
| D07 · Owner interaction | A special ask/choose domain grew around the ability to ask and correctly receive an answer while unrelated work continues. The behaviour still matters. |
| D08 · Observation | General interception, conversion and versioned reuse grew from real-value inspection. The 1 MiB proof limit grew into application policy. Useful observation concerns actual Operations, including nested inputs, outputs, errors and elapsed time. |
| D09–11 · Computational contracts | A fixed E5 representation escaped its implementation, supporting algorithms became mandatory Operations and retrieval, evidence and choice were conflated by input shape. Keep real compatibility and genuine task interchangeability. |
| D12–16 · Model-centred design | One prompted generator, shared settings, JSON and fixture thresholds became default premises across unrelated tasks. Wrong valid answers, abstentions, truncation and fidelity failures expose the need for task-level evidence. Useful techniques can use the same resource differently. |
| D17 · Owner restrictions | Proof choices for isolation, path and format gates, local credentials and hardcoded native names became restrictions on normal use. Actual OS permissions, compatible resources, traversal and collision semantics and failure handling still matter. |
| D18–19 · Scope and presentation | Example use cases and research candidates became feature obligations. Arbitrary JSON field names and run-local IDs were treated as semantic facts. Use known contracts, actual values and justified correspondence. |
| D20 · Repeated corrections | Several corrections repaired dependent mechanisms, introduced replacements for withdrawn needs or lost real integration detail. Establish the contribution before testing feasibility. Preserve evidenced detail that serves the required behaviour. |

The November decisions established ordinary trusted Java authoring, owner-editable information where practical, observation of actual Operations and extensions independent of a fixed repertoire. Routine sharing and export were withdrawn as delivery requirements. December's narrower recovery initially retained some earlier implementations. Later correction withdrew that basis while preserving the engineering and experimental record. [November decisions](https://github.com/DidacLL/escorIA/blob/ef9deb33041b3076d7d66e23cba70b91d9952225/.agents/pm-peer/stage1/DECISIONS.md), [#57 correction](https://github.com/DidacLL/escorIA/pull/57#issuecomment-7256275611), [December recovery](https://github.com/DidacLL/escorIA/blob/daa63471ff1b3b4c45a7a84614fbbfb58792b140/.agents/pm-peer/stage1/COMPUTATIONAL-RECOVERY.md), [final correction](https://github.com/DidacLL/escorIA/commit/aed7a6f9cf0ed948696ba5f7bc3be6f48ea9beb7).

The product and architecture reconciliation in [PR #110](https://github.com/DidacLL/escorIA/pull/110) further exposed the loss of the Routine definition through conflation with source authoring, the elevation of reusable helper methods into an independent library, and the treatment of ordinary Java implementation decisions as unresolved product design questions. The engineer separated development of the application from development of computational functionality within Stage 1. Family selection strategies belong to ordinary family code, not an application-wide selection subsystem.

During [PR #112](https://github.com/DidacLL/escorIA/pull/112), the reconciled design itself still prescribed startup instantiation and compilation and assigned class construction to the Dashboard. The implementation and subsequent reviews repeatedly treated these misleading descriptions as architectural questions. The engineer clarified that Operation availability follows class discovery, construction is ordinary Java, and the Core is the resident backend; the interfaces offer actions to the owner rather than implementing the backend's behaviour. The Routine editor supplies editable declarations and method bodies to the Core. The [initial implementation](https://github.com/DidacLL/escorIA/commit/916fc0663154a690c5155d3f4e6f85bff5902292), [discarded startup compilation](https://github.com/DidacLL/escorIA/commit/3488c3e715de041bdaf070e251bc0322d02d2a18) and [Core-side compilation correction](https://github.com/DidacLL/escorIA/commit/d6ee9c01118d55568f4b25cb8f83351e4ddef3b7) preserve the evidence. The documentation correction distinguishes responsibility from the interface through which an action is requested. It does not redefine the Operation model or prescribe a general recovery mechanism.
