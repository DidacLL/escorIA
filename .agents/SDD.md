# escorIA — Spec-driven development (SDD) working agreement

**Status:** Working draft for engineer review; temporary development material, not an accepted engineering standard.  
**Scope:** First usable escorIA release, proposed in [MVP-SCOPE.md](MVP-SCOPE.md).  
**Goal:** Enable independent AI sessions to implement agreed functionality without independently redefining the product, core architecture or MVP.

## 1. What drives implementation

Use these sources in order of authority:

1. [NORTHSTAR.md](../NORTHSTAR.md) for the project's direction and engineering principles.
2. [PRODUCT.md](../documentation/PRODUCT.md) and [ARCHITECTURE.md](../documentation/ARCHITECTURE.md) for accepted product and system definitions.
3. **Engineer-accepted** MVP scope and the **accepted implementation contracts** for the task at hand.
4. [PRODUCT-EXPLORATION.md](PRODUCT-EXPLORATION.md), existing prototypes and academic PAC documents for background, examples and hypotheses, never to silently change decisions.

The documents in this directory are proposals until accepted. An agent must not convert an illustrative use case, a PAC1 research hypothesis, a past AI suggestion or a test convenience into a mandatory product feature. If implementation observations force a design adjustment, present the concrete conflict and propose a minimal amendment to the relevant specification; do not solve it by replacing the scope.

**Definition:** SDD means that the executable work follows a stated behavioral specification and measurable acceptance conditions. It is not a separate framework, repository generator or documentation-driven detour from implementation.

## 2. Specify the product at the correct level

A request can span several layers. Define each once in its own terms rather than turning the layers into competing feature lists.

| Specification subject | Questions to answer | Established relationship |
|---|---|---|
| **Assistant experience** | What does the owner request, see, correct and receive? | Results emerge from available Operations, Routines, information and computation. Natural requests are an interaction path, not an alternative to Routines. |
| **Advanced dashboard** | What can the owner directly inspect, configure, edit and invoke? | Exposes the same underlying capabilities as the assistant. |
| **Core process** | What continues when the frontend closes, and what belongs to the resident process? | Core owns functionality; frontend owns presentation; bidirectional local IPC. |
| **Operations** | What function is exposed, with what input and result? | Each Operation owns its invocation behavior. |
| **Routines** | How are constituent Operations composed into persistent definitions? | Routine is an Operation; transient Operation arguments are not structural composition. |
| **Information** | What is retained, shared and owner-editable for this function? | Ordinary storage appropriate to the task, not compulsory semantic memory. |
| **Owner interaction** | How does an activity ask, notify or wait for an answer? | An interaction is a functional exchange that the frontend renders. |
| **Computation** | Which bounded result is useful, which implementation supplies it, and how is it evaluated? | A computational output is ordinary data used according to the receiving Operation's contract. |

Do not infer a code module or service from every row. Implementation boundaries follow actual dependencies and accepted architectural boundaries, not names invented for diagrams.

## 3. Specification set and decision states

Keep the documentation lean:

- [MVP-SCOPE.md](MVP-SCOPE.md): owner outcomes, initial capability coverage, release boundaries and end-to-end acceptance evidence. This is the **scope baseline candidate**.
- **This file:** rules for deriving implementable specifications and handing work to AI collaborators.
- **Concrete contracts** for the selected stack and operations: add them only when the corresponding implementation work requires a precise interface. Prefer a small number of cohesive Markdown contracts or versioned source-level interface definitions; do not create a framework of empty specification files.

Every requirement or design choice has one clear status:

- **Established:** explicitly accepted in PRODUCT.md, ARCHITECTURE.md or NORTHSTAR.md.
- **Proposed:** a selected first-release behavior or an implementation recommendation awaiting engineer acceptance.
- **Decided for implementation:** engineer-accepted choice in the implementation specification.
- **Implemented / verified:** supported by actual code and tests on the relevant commit.

These states cannot be inferred from confident prose or a completed AI chat. A merged PR is evidence of a merged change; test results determine which implemented behavior was actually verified.

## 4. Contract format for every implementation task

An implementation task must point to a small, coherent specification with the following information:

| Field | Required content |
|---|---|
| **ID and scope** | The MVP requirement(s) served and the owner-visible behavior, if any |
| **Established constraints** | Relevant product and architecture references; avoid copying entire source documents |
| **Observable behavior** | What must happen from invocation to outcome; direct and UI paths where applicable |
| **Interface** | Concrete input, output, callable operation or IPC exchange and ownership of the contract |
| **State** | What is retained or modified, when, and where the owner can inspect it |
| **Failure / unavailability** | Only behavior justified for this operation; unresolved computation is a normal possibility |
| **Verification** | Executable checks and app-level acceptance evidence; expected outcomes |
| **Open decisions** | Unresolved choices that block **this** implementation, not every speculative future concern |
| **Out of scope** | Nearby tempting features that would change the accepted behavior or enlarge the task |

For a source-level contract, specify types and data structure only once the target runtime is selected. Avoid invented universal envelopes, plugin descriptors or a mandatory serialized schema for every internal helper function.

A contract is ready for code when independent contributors can implement and test it without inventing the meaning of the requirement. Small implementation details may remain with the implementer if they do not change interfaces or user behavior.

## 5. Open decisions to close before their dependent work

These are genuine implementation choices. They remain **open**, not agent defaults:

| Decision | What the choice must satisfy | Blocked work |
|---|---|---|
| Core runtime and language | Local resident process; portable ordinary operations; modest hardware | Core source bootstrap |
| Frontend stack and packaging | Assistant and advanced dashboard using one frontend/core model | UI implementation |
| Local IPC transport/protocol | Bidirectional exchanges, request/response and core-initiated interactions, reconnection | Core/frontend integration |
| Elementary Operation invocation/discovery | Callable operations, introspection where needed and composition | Operation library and dashboard |
| Routine definition format | Persistent, portable, editable nested composition; invocation arguments distinct from structural constituents | Routine editor/executor |
| Retained information representation | Ordinary owner-controlled records plus appropriate handling of routine/activity definitions | Persistence |
| Owner-interaction continuation | A routine can ask for input and receive it without blocking unrelated direct use | Interaction between activities and frontend |
| Initial operation inventory | Useful breadth without monolithic scenario implementations | First release functional coverage |
| Bounded local inference | An available engine and selected useful contribution on target hardware; measurable actual behavior | Computational integration and evaluation |

Resolve these decisions **just before the affected work**, while maintaining compatible interfaces. Do not require the full future product to be designed before starting a supported vertical slice. Conversely, agents may not privately choose conflicting interface technologies on separate branches.

The academic PAC1 experiments are evidence for selecting computational approaches only to the extent their raw results have been verified. No semantic accuracy threshold is a pre-existing MVP acceptance criterion.

## 6. Development sequence is dependency-driven, not scenario-driven

A practical sequence is:

1. **Scope acceptance:** review/accept or amend [MVP-SCOPE.md](MVP-SCOPE.md), including UI assistant, dashboard, core, operation repertoire and release-level acceptance. This prevents later contributors from selecting a one-off demonstration as the MVP.
2. **Implementation boundary decisions:** choose the core/frontend technology, IPC approach and initial storage/routine representation sufficiently to write working contracts. Document trade-offs only where they actually affect escorIA.
3. **Runnable shared foundation:** launch resident core and frontend, exchange a real invocation/result and expose it in the assistant/dashboard. This is the first integrated executable result, not the final product.
4. **Useful ordinary functionality:** implement the selected elementary Operations, retained information and direct UI access using those contracts; add tests per Operation.
5. **Composition and continuity:** provide owner-editable persistent Routines, nested invocation and activity/interaction continuation needed by the selected scope.
6. **Computational contribution and evaluation:** integrate at least one local bounded implementation as an Operation, compare its real behavior and preserve ordinary functionality without it.
7. **Acceptance of the usable application:** verify the MVP's cross-domain E2E criteria, inspect failures and update the next increment based on real results.

These are **dependencies and candidate integration checkpoints**, not separate research phases, mandatory PR counts or new permanent project modules. Work may proceed in parallel once the relevant shared contract is accepted. Never spend the entire release on step 3 and call the plumbing an MVP.

## 7. How AI collaborators receive and deliver work

A bounded agent task should identify:

- The accepted scope/contract IDs it implements.
- Existing files and interfaces to use, the base branch and ownership of the change.
- The expected executable result and acceptance tests.
- Explicit exclusions where previous drift is likely.
- Any decision still open that must be resolved by the engineer before coding.

A worker should read the relevant specification rather than reconstruct project requirements from its conversation. Implement the smallest complete behavior satisfying the contract, exercise it, and report actual files, tests and limitations.

GitHub branches, commits, PRs and CI are the collaboration record under [AGENTS.md](../AGENTS.md). Use an existing Plan PR when one exists; do not create additional process artifacts merely to coordinate agents. The engineer approves integration. A draft or unverified test must not be presented as accomplished product functionality.

### Change control and contract conflicts

If a task encounters an undefined or contradictory case:

1. Check the accepted sources and the exact behavior being implemented.
2. Determine whether the choice is an internal implementation detail or changes an externally used contract.
3. Implement the internal detail if it stays inside accepted boundaries; otherwise present the minimal decision with alternatives and impact.
4. Update the **relevant** draft/contract after acceptance; avoid rewriting the whole architecture.
5. Update tests with the accepted behavior, then resume coding.

Do not silently turn a speculative shortcut into a global product requirement.

## 8. No-drift checks

Before work is accepted, verify:

- [ ] The change contributes a real MVP capability or its directly necessary shared infrastructure.
- [ ] Owner experience, UI channels, Operations, Routines and computation have not been conflated.
- [ ] Assistant and dashboard use the same core functionality; no parallel ad-hoc business implementations.
- [ ] Routine remains an Operation, and passing an Operation as an argument is not mistaken for composition.
- [ ] Ordinary functionality does not depend on correct LLM reasoning or available remote services.
- [ ] Owner access and direct invocation exist for functionality available to automation.
- [ ] No new subsystem, framework, status store, permission hierarchy or universal failure policy was added without demonstrated need.
- [ ] The behavior is backed by executable tests and, when relevant, by a running app flow.
- [ ] The accepted source definition and implementation status are accurately reflected.

**Specific drift to avoid:** (a) reinterpreting the MVP as one managed-folder or capture demo; (b) transforming the scope into an exhaustive feature list with no shared application; (c) calling UI surfaces, natural-language requests and Routine separate competing product features; (d) overengineering deferred work, retries, provenance or synchronization before an actual operation requires it; (e) treating PAC1's research assumptions or an apparently valid model response as established semantic competence.

## 9. What this draft resolves — and what it does not

**Resolved as working direction:** The MVP targets a coherent, useful assistant with an assistant UI, advanced dashboard, independent core and extensible elementary functions; SDD will use accepted behavior and shared contracts rather than arbitrary single-scenario demonstrations.

**Still awaiting engineer approval:** Precise first-release scope and initial operation inventory. The assistant/dashboard behavior in MVP-SCOPE.md is a proposed acceptance target, not yet a declared production capability.

**Still awaiting implementation decisions:** Runtime, frontend, IPC, routine representation, storage and individual operation signatures. They are not silently selected here.

**Already implemented:** Repo collaboration workflow, academic documentation and CI only. No escorIA application implementation is claimed by these files.

**Next handoff:** Engineer reviews [MVP-SCOPE.md](MVP-SCOPE.md) and this SDD draft, resolves scope differences, and accepts the working baseline. The first implementation-spec task then finalizes only the contracts and stack choices needed for an integrated, runnable core/frontend/operation path. 
