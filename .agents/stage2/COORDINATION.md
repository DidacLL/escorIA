# Stage 2 — coordination and architectural boundaries

This is working guidance for PR #127 and its contributing branches, not a change to the accepted architecture. AGENTS.md remains applicable to everyone. The engineer authorizes objectives, decides product and consequential architecture changes and accepts delivery. A Core contributor can accept, decline or refine a request within that authority; neither a request nor an agent's agreement changes accepted architecture.

## How the areas cooperate

The Companion (#123), Dashboard (#124), Core (#125) and experiments/functionality (#126) are concurrent contributions to one application. Useful assistance emerges from their combined work: functionality can obtain information and context, use ordinary software or computational resources, retain and reuse information, act, and interact through the appropriate surface. Do not invent a separate assistance subsystem, feature catalogue, compulsory scenario or additional approval stage. The areas must actively coordinate; selecting a branch does not give a contribution an isolated private product.

- The Companion supplies an everyday desktop pet experience and can request capabilities or present data appropriate to an interaction. Its form is not its default presence. The current temporary pet and generic form are not product requirements.
- The Dashboard supplies advanced discovery, authoring, configuration, experimentation and observation. It is not the owner of the Core's state or Operation semantics.
- Core owns shared runtime, execution, protocol and application database integration. It responds to concrete needs from all areas and maintains the accepted contracts.
- Experiments/functionality develops useful Operations and Routines, alternative techniques and information handling. Functionality lives in the Core module's functionality packages, but is not a request for Core to implement every Operation. It can use Java, files, libraries, OS facilities and the Core directly where appropriate.
- Integration on stage2 assesses the combined result, actual owner experience, packaging and Windows behaviour. Academic evidence is reused and added where relevant; it does not prescribe the product.

Coordinate with the current PR head and current stage2 branch, not the initial brief or cached snapshots. Each area reads AGENTS.md and its mandatory sources plus its own role contract; role guidance points to the exact shared boundary and is not a substitute for project instructions. Read more of the architecture when a request requires it. Do not require every frontend contributor to reconstruct the whole application before describing an observed need.

## Shared changes and communication

Areas work independently within their scope and communicate directly when their actual work intersects. Use the existing PRs or a scoped handoff to explain the need, current behaviour, relevant evidence and expected result; include affected inputs, outputs, effects and failure or lifecycle behaviour when relevant. No fixed form, approval queue or handoff file is required for ordinary coordination.

When a frontend or other contribution needs a change to the shared Core runtime, local protocol, application Database or schema, bring the concrete need to the Core contribution (#125). The Core contributor can accept, decline or refine the proposed in-scope change, or point to an existing capability. Record the decision, actual contract and revision where the affected contributors can find them. A product or accepted architecture change remains the engineer's decision. Continue independent work while the dependency is resolved; do not bypass the accepted boundary to simulate completion. Integrate and verify the actual producer and consumer together.

Developing and testing Operations and Routines under existing contracts requires no Core request. Functionality can use Java, libraries, local files and computer resources directly where appropriate. There is no assumed request from any area.

## Accepted architecture: non-negotiable implementation boundaries

Use current NORTHSTAR, PRODUCT, PRODUCT-MAP, ARCHITECTURE, TECHNICAL-DECISIONS and INPUTS-OUTPUTS as authoritative; check actual code and engineer decisions when a contradiction appears. Do not rewrite those shared sources from a branch to justify a shortcut. Discuss changes with the engineer.

- Core is resident and independent of frontends; Dashboard and Companion are independent consumers. Closing an interface does not terminate Runs. Use the existing CoreClient/local TCP JSON protocol for shared app actions. Each process may directly use ordinary local files and computer resources where appropriate.
- Every execution is managed by Core and represented by a Run. Run owns its input, intermediate and final outputs, execution thread and status; an Operation owns its computation and any retained computational resources, not per-Run values. Core.run returns the live Run; await returns ordinary Java values in memory. Different Runs can proceed concurrently. Do not reserve a shared Operation until database writes finish or serialize execution around unrelated recording.
- Operations and Routines use the accepted protected execute contract. A Routine is itself an Operation composed of Operations; invoke constituent Operations through Core, not direct execute calls, UUID polling, JSON or SQLite round trips. Do not invent a parent-Run workflow, replay-by-invocation order, universal wrapper or controller. Checkpoint continuation belongs to opt-in ResumableRoutine; recording exists for all Runs independently. Do not infer a blanket ban on an Operation using Core facilities.
- Operation inputs/outputs are concrete Java classes under INPUTS-OUTPUTS; lists can be record fields. The caller's input is not every resource the Operation uses, and output need not be human-facing. Operations can obtain context or perform effects directly. Alternatives share the actual functionality and meaning, not just Java shapes.
- Keep ordinary Java values and normal composition on computational threads. JSON belongs to protocol and database boundaries; Run recording is asynchronous and must not gate computation. Access Run history by ID independently of continuation and use ordinary logs. Do not make logs or model context the sole store of the owner's information.
- SQLite and its application schema are handled through the accepted Core Database and Jdbi; use concrete database methods for evidenced needs and do not open competing escoria.db connections. Ordinary information and configuration files remain directly accessible where appropriate. Do not add a generic storage service or mandatory persistence of everything. Obtain resources independently of a model where required.
- Existing frontend interaction with questions/notifications must not block unrelated work; questions can survive frontend disconnect and Core shutdown handles its own pending questions. A missing frontend is not a reason to interrupt executions. Model resources are optional; no mandatory prompt, model serialization, owner-supervision loop or special security policy.
- Family selection belongs in normal family code. Do not require every capability to have alternatives, every library/OS call to be wrapped as an Operation, or every feature to become a framework. Cross-platform design; Windows is the initial target for integrated behaviour.

## Review and scope coverage

Apply anti-drift and cohesion to actual proposed diffs: what does it accomplish, what need requires each mechanism, what values/effects and responsibilities cross boundaries, and does it preserve established functionality? Verify at the relevant environment and distinguish a defect from an unverified claim or future possibility. Functional checks cannot establish usefulness; a model failure in one formulation cannot establish general incapability.

For whole-stage coverage, assess together: pet and advanced UI; input routes and available context; real useful Operations, Routines and actions; retained and owner-editable information; on-request and autonomous work over time; alternative techniques/resources and experimentation; independent Core execution and interactions; Windows packaging; and appropriate evaluation/TFG evidence. These are product dimensions to investigate and integrate, not a mandatory list of particular implementations or a claim that one example exhausts the stage. Owner decisions about scope and emerging possibilities continue throughout.

