# Stage 2

**Objective:** Develop escorIA's product experience and useful functionality through design, use and experimentation with the application. Experimentation is part of the product and helps features emerge; it is not a fixed feature catalogue or a prerequisite to development.

## Domain areas (1 branch / 1 PR per area)

Each contribution stays on its domain branch until verified by green Windows CI (`java.yml`) and accepted by the engineer. Do not push directly to `stage2` or split one domain into micro-PRs.

| Domain area | Owns | Active branch & PR |
|---|---|---|
| **Core** | `local-protocol/`, `core/` (`core`, `application`, `toolkit`) | `stage2-core` · [PR #190](https://github.com/DidacLL/escorIA/pull/190) — Toolkit retention (#172), caller-defined forms (#174), background Routine activation (#156), ongoing-Run termination (#175), and notification publisher control (#176). Prior Core increments (#125, #164, #165, #167–#170) are merged on `stage2`. |
| **Functionality** | `escoria.operations`, `escoria.families`, `escoria.routines` | `stage2-functionality` · [PR #191](https://github.com/DidacLL/escorIA/pull/191) — Resource-aware `adaptive(Core)` selectors (#162) and everyday assistance Routines composing context, retained information, shipped Operations/families, and owner interaction. |
| **Dashboard** | `dashboard/` | `stage2-dashboard` · [PR #192](https://github.com/DidacLL/escorIA/pull/192) — Routine authoring & direct-use refinements (#129, #132, #134, #145–#147, #150, #151, #155) and established assistance configuration (#171, #130, #131, #139). Prior Dashboard #124 is merged on `stage2`. |
| **Companion** | `companion/` | `stage2-companion` · [PR #187](https://github.com/DidacLL/escorIA/pull/187) — Procedural geometry, radial unfolding, `companion.properties` settings/shortcuts (#161), and functionality around assigned Routines (#154). |
| **Product design** | `.agents/stage2/design/` | `stage2-design` · [PR #128](https://github.com/DidacLL/escorIA/pull/128) — Brand direction, visual identity, and owner-facing Dashboard/Companion design studies with the engineer. |
| **Distribution** | `distribution/`, installer docs | `stage2-distribution` · [PR #188](https://github.com/DidacLL/escorIA/pull/188) — Installed behaviour, installer design, and resource-adapted default models (#144, #160). |
| **Experiments** | `experiments/`, `mcp/` | `stage2-experiments` · [PR #126](https://github.com/DidacLL/escorIA/pull/126) (and active `stage2-mcp-experiments`) — Computational experimentation paired with the engineer (#173, #141), independent of other development. |

The areas jointly produce assistance through actions, available context, information retained over time and interactions. Integrate verified increments onto `stage2` once accepted by the engineer; evaluate combined owner journeys on Windows, including discovery, authoring, activation, interaction, history and recovery.

## Current work

**Open issues are not a mandatory release checklist, a fixed feature catalogue or a blanket authorization to implement everything in Stage 2.** They include actionable gaps, investigations, and ideas of potential value. Select coherent contributions within the agreed objective and applicable contracts; satisfy the selected assignment's own outcome. Unselected or unresolved findings may remain open on delivery. The engineer accepts delivery based on the agreed outcome and the application’s actual behavior, not the number of closed issues.

Make ordinary Java engineering decisions directly (for example: a plain trigger–Operation association class analogous to `Run`, thread interruption to stop ongoing looping Runs on shutdown or deactivation, returning notification IDs for publisher control). Escalate to the engineer only for changes to product intent, accepted architecture, or CI.

Prioritize:
1. **Core activation & lifecycle (`#190`):** trigger–Operation association class, owner-editable configuration, within-session enable/disable, concrete plain-Java triggers starting from `DocumentInbox` (#156), clean ongoing-Run termination (#175), and minimal notification publisher control (#176).
2. **Dashboard assistance configuration (`#192`):** viewing and configuring active Routine associations, inputs, and enable/disable state (#171, #130, #131, #139), built on `#190`'s association model.
3. **Companion functional layer (`#187`):** settings/shortcuts (#161), process-alive check, assigned Routines (#154), and expressive contextual selection (§12.1) without adding Companion semantics to Core.
4. **Everyday assistance Routines (`#191`):** compositions of context acquisition, retained information, shipped Operations/families, and owner interaction activated through `#190`.

**Development and experimentation proceed independently.** Do not wait for, or launch speculative experiments as a prerequisite to, ordinary implementation. Conduct open-ended computational exploration (`#126`) paired with the engineer.

## Context and decisions

The engineer accepted the [Stage 2 product expansion interview](../../documentation/STAGE-2-PRODUCT-EXPANSION.md). Consult the relevant sections for the agreed product clarifications, reasoning and implementation evidence; its examples and unresolved decisions are not assigned requirements. The established architecture remains applicable. [Follow-up illustration §12.1](../../documentation/STAGE-2-PRODUCT-EXPANSION.md#121-expressive-contextual-assistance--follow-up-illustration) connects contextual expression, inexpensive response selection and overlapping further computation to the Companion's geometric direction; not a new architecture or assigned feature.

The engineer accepted the [Routine editor tooling decision](../../documentation/research/routine-editor-tooling.md) for Dashboard #124 and confirmed that the [Windows product review](https://github.com/DidacLL/escorIA/blob/c0cd6ca3e0b3983c1eb10763fd32819ea9c69837/.agents/stage2/design/PRODUCT-REVIEW.md) used the current version.

Keep the application useful without a mandatory LLM or dedicated GPU. Operations and Routines can use ordinary Java, libraries and computer resources; functionality can obtain information or act independently of its output. Retained information, logs and Run records serve different purposes. Ordinary established behaviour need not be supervised.

[Open findings](https://github.com/DidacLL/escorIA/issues?q=is%3Aissue%20is%3Aopen) track work across areas; [coordination and shared boundaries](COORDINATION.md) covers concrete cross-area dependencies. README status for `main` is tracked separately in [PR #163](https://github.com/DidacLL/escorIA/pull/163). The TFG uses existing evidence and further results where relevant; it does not define the whole product.
