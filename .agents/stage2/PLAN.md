# Stage 2

**Objective:** Develop escorIA's product experience and useful functionality through design, use and experimentation with the application. Experimentation is part of the product and helps features emerge; it is not a fixed feature catalogue or a prerequisite to development.

## Work

| Area | Contribution and development path |
|---|---|
| [Product design #128](https://github.com/DidacLL/escorIA/pull/128) | Start from the [design landing](https://github.com/DidacLL/escorIA/blob/stage2-design/.agents/stage2/design/LANDING.md) for actual Dashboard and Companion needs, brand direction and optional reference studies; settle concrete owner-facing designs with the engineer. |
| [Companion #123](https://github.com/DidacLL/escorIA/pull/123) | Continue assigned functionality, configuration and existing interaction facilities within the existing PR. The concrete Companion repertoire and experience remain design decisions with the engineer; interview examples are not assigned features. |
| Dashboard ([#124, merged](https://github.com/DidacLL/escorIA/pull/124)) | [#177 — Established assistance configuration](https://github.com/DidacLL/escorIA/pull/177) and [#178 — Routine authoring and direct-use refinements](https://github.com/DidacLL/escorIA/pull/178). Separate contributions from current `stage2`; coordinate overlapping changes, do not reopen #124 or wait for unrelated shared design questions. |
| Core ([#125, merged](https://github.com/DidacLL/escorIA/pull/125)) | Continue concrete shared adaptations from current `stage2`. #164, #165 and #167–#170 are merged. [Core investigation #181](https://github.com/DidacLL/escorIA/pull/181) addresses #175 and #176 without assuming changes to the established contracts; agree consequential changes with the engineer before implementation. |
| [Background activation #182](https://github.com/DidacLL/escorIA/pull/182) | Independent application functionality for #156, starting from the actual #169 background trigger. Coordinate configured activation with Dashboard #177, not a universal trigger mechanism. |
| [Toolkit #179](https://github.com/DidacLL/escorIA/pull/179) and [#180](https://github.com/DidacLL/escorIA/pull/180) | Convenient functionality-managed information and caller-defined forms. Implement and verify against actual authoring needs independently of experiments. |
| [Experiments #126](https://github.com/DidacLL/escorIA/pull/126) | Computational experimentation paired with the engineer, independently of other development. Current working PLAN provides the focused computational approach and research starting points; learning #173 and exploratory contextual work #141. Useful results can become Operations/Routines; no fixed repertoire or prerequisite to other work. |
| [Adaptive selection #166](https://github.com/DidacLL/escorIA/pull/166) | Independent integration and verification of existing resource-aware selectors, not a new experiment or a dependency of other assignments. |

The areas jointly produce assistance through actions, available context, information retained over time and interactions. They do not exhaust the possibilities of Stage 2. Integrate coherent increments on `stage2`; evaluate combined owner journeys on Windows, including discovery, authoring, execution, interaction, history and recovery. The engineer decides consequential product and architecture changes and accepts delivery.

## Current work

**Open issues are not a mandatory release checklist, a fixed feature catalogue or a blanket authorization to implement everything in Stage 2.** They include actionable gaps, investigations, and ideas of potential value. Select coherent contributions within the agreed objective and applicable contracts; satisfy the selected assignment's own outcome. Unselected or unresolved findings may remain open on delivery. The engineer accepts delivery based on the agreed outcome and the application’s actual behavior, not the number of closed issues.

Prioritize Routine authoring and configuration convenience, useful computation exploiting retained information, and activation and interaction of established assistance. These are complementary development directions, not sequential milestones or new requirements. Continue independent work where possible. Start new contributions from current `stage2`; update existing open contributions before changing them. Coordinate overlapping writes.

| Work | Existing assignments and findings |
|---|---|
| Established assistance configuration | Dashboard #177, #171 and #156; Dashboard organization/configuration #130, #131, #139. Coordinate background activation #182 and actual owner-facing design with #128 and Companion #123. |
| Dashboard Routine authoring | Dashboard #178; #129, #133, #137, #159. Review the merged editor and the accepted tooling decision; do not repeat implemented work. |
| Dashboard inputs and results | Dashboard #178; #145–#148, #150, #151, #155, #132, #134, #136, #140. Coordinate OS capability discovery #142 with #141 and actual Dashboard use. Check current behavior and improve actual gaps. |
| Companion | #123, #154, #161; owner interaction #143. Concrete Companion features remain a design/experimentation opportunity, not a prescribed catalogue. |
| Background activation | #182 for #156; coordinate actual associations with #177. |
| Toolkit | #179 for retained-information convenience #172; #180 for caller-defined forms #174. Direct implementation of an already authorized need does not require experimental discovery. |
| Computational functionality | Existing adaptive selection #166 addresses #162 (integration and verification); #126 for collaborative exploration of learning #173 and contextual functionality #141. The latter is not a gate for implementation of known functionality. |
| Shared infrastructure | Investigation #181: #175 (ongoing activity termination), #176 (notification control). Establish concrete deficiencies and minimal alternatives; agree consequential contract changes with the engineer before implementation. This also applies if #156 or #159 needs a shared architecture change. |
| Installed behavior and distribution | #144, #160. Existing #163 updates README status separately. |

**Development and experimentation proceed independently.** Develop established functionality autonomously within the authorized assignments and existing contracts: Toolkit facilities, existing computational contributions, concrete activation, Dashboard authoring/configuration and Companion geometry/interaction facilities. Ordinary engineering investigation, representative compositions and verification are part of implementation; they do not require a separate research experiment. Conduct open-ended computational exploration (#126) paired with the engineer. Do not wait for, or launch speculative experiments as a prerequisite to, unrelated implementation. The engineer decides consequential product and architecture changes, not ordinary engineering choices. An unresolved shared design need does not block unrelated work. #157 and #158 are completed; #125 and #124 are merged.

## Context and decisions

The engineer accepted the [Stage 2 product expansion interview](../../documentation/STAGE-2-PRODUCT-EXPANSION.md). Consult the relevant sections for the agreed product clarifications, reasoning and implementation evidence; its examples and unresolved decisions are not assigned requirements. The established architecture remains applicable. [Follow-up illustration §12.1](../../documentation/STAGE-2-PRODUCT-EXPANSION.md#121-expressive-contextual-assistance--follow-up-illustration) connects contextual expression, inexpensive response selection and overlapping further computation to the Companion's geometric direction; not a new architecture or assigned feature.

The engineer accepted the [Routine editor tooling decision](../../documentation/research/routine-editor-tooling.md) for Dashboard #124 and confirmed that the [Windows product review](https://github.com/DidacLL/escorIA/blob/c0cd6ca3e0b3983c1eb10763fd32819ea9c69837/.agents/stage2/design/PRODUCT-REVIEW.md) used the current version. The review's other stated coverage limits remain.

Start from the current branch, code and relevant PR. The code shows what exists, not automatically what is intended. Explicit engineer decisions establish intent; investigate discrepancies rather than treating an AI-written document or implementation as infallible. Use project documents, research, prior reports and historical code selectively for the question at hand; examples are not requirements. Preserve useful Stage 1 results and verify whether historical findings still apply.

Keep the application useful without a mandatory LLM or dedicated GPU. Operations and Routines can use ordinary Java, libraries and computer resources; functionality can obtain information or act independently of its output. Retained information, logs and Run records serve different purposes. Ordinary established behaviour need not be supervised.

[Open findings](https://github.com/DidacLL/escorIA/issues?q=is%3Aissue%20is%3Aopen) track work across areas; [coordination and shared boundaries](COORDINATION.md) covers concrete cross-area dependencies. Each area plan covers its own work. The TFG uses existing evidence and further results where relevant; it does not define the whole product.
