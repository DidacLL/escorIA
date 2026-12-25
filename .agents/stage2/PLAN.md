# Stage 2

**Objective:** Develop escorIA's product experience and useful functionality through design, use and experimentation with the application. Experimentation is part of the product and helps features emerge; it is not a fixed feature catalogue or a prerequisite to development.

## Work

| Area | Contribution |
|---|---|
| [Product design #128](https://github.com/DidacLL/escorIA/pull/128) | Develop the product concept and visual identity, with the engineer. |
| [Companion #123](https://github.com/DidacLL/escorIA/pull/123) | Desktop pet whose functionality comes from specific assigned Routines. Its design and possible responses remain undecided; the character is temporary. |
| Dashboard ([#124, merged](https://github.com/DidacLL/escorIA/pull/124)) | Refine the interface for use, authoring, observation and experimentation; outstanding findings remain in linked issues. New contributions start from `stage2`. |
| Core ([#125, merged](https://github.com/DidacLL/escorIA/pull/125)) | Adapt the runtime and shared interfaces for actual needs that arise. Subsequent Core contributions #164, #165 and #167–#170 are merged into `stage2`. Start new contributions from the current integration branch. |
| [Experiments #126](https://github.com/DidacLL/escorIA/pull/126) | Explore and develop Operations, Routines, computational techniques and retained information. Integrate useful results; experiments may also stand alone. |

The areas jointly produce assistance through actions, available context, information retained over time and interactions. They do not exhaust the possibilities of Stage 2. Integrate coherent increments on `stage2`; evaluate combined owner journeys on Windows, including discovery, authoring, execution, interaction, history and recovery. The engineer decides consequential product and architecture changes and accepts delivery.

## Current work

Use the issues below to select coherent contributions. They locate the remaining work, not a mandatory Stage 2 feature catalogue. Start independent new contributions from the current `stage2`; update an existing open contribution before changing it. Keep concurrent changes to the same files coordinated.

| Work | Existing assignments and findings |
|---|---|
| Established assistance configuration | #171 and #156; Dashboard organization/configuration #130, #131, #139. Coordinate actual owner-facing design with #128 and Companion #123. |
| Dashboard Routine authoring | #129, #133, #137, #159. Review the merged editor and the accepted tooling decision; do not repeat implemented work. |
| Dashboard inputs and results | #145–#148, #150, #151, #155, #132, #134, #136, #140, #142. Check current behavior and improve actual gaps. |
| Companion | #123, #154, #161; owner interaction #143. Concrete Companion features remain a design/experimentation opportunity, not a prescribed catalogue. |
| Operations and Toolkit | #126, #141, #172–#174. Develop actual functionality, learning and convenient tools. Existing adaptive selection contribution #166 addresses #162; avoid duplicating it. |
| Shared infrastructure | #175 (ongoing activity termination), #176 (notification control). Investigate concrete deficiencies; agree consequential contract changes with the engineer before implementation. This also applies if #156 or #159 needs a shared architecture change. |
| Installed behavior and distribution | #144, #160. Existing #163 updates README status separately. |

Most implementation and experiments within agreed objectives can proceed independently using established contracts. The engineer is needed for consequential product or architecture decisions, not ordinary engineering choices. An unresolved shared design need does not block unrelated work. #157 and #158 are completed; #125 and #124 are merged.

## Context and decisions

The engineer accepted the [Stage 2 product expansion interview](../../documentation/STAGE-2-PRODUCT-EXPANSION.md). Consult the relevant sections for the agreed product clarifications, reasoning and implementation evidence; its examples and unresolved decisions are not assigned requirements. The established architecture remains applicable.

The engineer accepted the [Routine editor tooling decision](../../documentation/research/routine-editor-tooling.md) for Dashboard #124 and confirmed that the [Windows product review](https://github.com/DidacLL/escorIA/blob/c0cd6ca3e0b3983c1eb10763fd32819ea9c69837/.agents/stage2/design/PRODUCT-REVIEW.md) used the current version. The review's other stated coverage limits remain.

Start from the current branch, code and relevant PR. The code shows what exists, not automatically what is intended. Explicit engineer decisions establish intent; investigate discrepancies rather than treating an AI-written document or implementation as infallible. Use project documents, research, prior reports and historical code selectively for the question at hand; examples are not requirements. Preserve useful Stage 1 results and verify whether historical findings still apply.

Keep the application useful without a mandatory LLM or dedicated GPU. Operations and Routines can use ordinary Java, libraries and computer resources; functionality can obtain information or act independently of its output. Retained information, logs and Run records serve different purposes. Ordinary established behaviour need not be supervised.

[Open findings](https://github.com/DidacLL/escorIA/issues?q=is%3Aissue%20is%3Aopen) track work across areas; [coordination and shared boundaries](COORDINATION.md) covers concrete cross-area dependencies. Each area plan covers its own work. The TFG uses existing evidence and further results where relevant; it does not define the whole product.
