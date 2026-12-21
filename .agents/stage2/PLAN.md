# Stage 2 — proposed integrated plan

Status: working proposal for engineer review. This is a coordination aid, not a replacement for the product, architecture, technical decisions or the PR's agreed outcome. Stage 1 application at a04ac01 is the starting point; current work is in PRs #123–#126. The engineer clarified that the Companion is a desktop pet and experimentation belongs in Stage 2 to discover real features.

## Outcome

Develop escorIA's everyday personal assistance and product experience on the working Core and Dashboard. Use and investigate Operations, Routines, retained information and resources over time; turn useful discoveries into accessible behaviour while continuing to allow exploration for its own sake. The Companion, Dashboard, computational functionality and Core jointly serve the owner. There is no finite compulsory Operation catalogue or prescribed model.

## Governing understanding

Read NORTHSTAR, PRODUCT, PRODUCT-MAP, ARCHITECTURE, TECHNICAL-DECISIONS, INPUTS-OUTPUTS, RESEARCH and DRIFT at the current integration revision. PRODUCT describes established direction; POSSIBLE-USES illustrates opportunities, not a backlog. Historical research and withdrawn code provide evidence, not contracts. The TFG investigates a bounded portion of the project and its deadline does not redefine the product. Use Windows for initial integrated verification, with cross-platform architecture.

Operations are ordinary Java objects and Routines are Operations composed using Core; alternatives are genuine substitutes under shared meaning, not merely matching types. Callers do not provide every internal resource: functionality can acquire context, access ordinary files and applications, act independently of output, and use libraries directly. Run information, logs and retained information serve different purposes. Execution and composition use Java values; do not make persistence, JSON, prompts or user approval govern computation. Baseline functionality must not require a language model or dedicated GPU; use CPU, GPU or both when appropriate. Established behaviour operates autonomously and asks only when useful input is actually needed.

## Work areas and relationships

- Companion #123: a desktop pet, not a permanently open form. Explore presence, character, interaction and contextual assistance with the engineer. Its provisional illustration and form are experiments, not approved design.
- Dashboard #124: improve real owner and author journeys, experimentation, values, configuration and observation; verify prior fixes against the current revision rather than re-opening historical findings by assumption.
- Core #125: respond to evidenced needs from UI, assistance and experiments. Preserve independent concurrent Runs, frontend independence, ordinary Java composition and inspectability; change shared architecture only with engineer agreement.
- Experiments #126: explore and engineer capabilities, alternatives, retained preparation and compositions; independently useful Operations and Routines may be integrated when ready. Experiments may also remain useful in their own right.
- Useful assistance is an outcome of the areas working together: context, actions, retained information, interaction and work over time come from their actual contributions. Do not isolate it as a separate subsystem, fixed scenario or extra branch. Identify promising possibilities through investigation and use; examples are not mandated features.
- Information and configuration, accessibility and product UI, local resource integration, packaging and TFG evidence cross the work areas. Put changes with their owning contribution and coordinate shared effects.

## Progression

1. Establish current head, actual available behaviour, previous results and remaining user experience issues. Preserve Stage 1 work. Do not equate reports, a passing test or our temporary pet with acceptance. Identify current constraints by exercising the software.
2. In parallel explore the pet experience, Dashboard journeys, and diverse functional and computational possibilities. Core work follows concrete needs; independent preparation is allowed. Share evidence and integration needs, not speculative obligations.
3. Develop useful behaviour as it emerges. Where relevant, compose functionality, context and retained information, support ordinary owner interactions and work over time, and make access appropriate to the activity. Integrate small coherent increments; no named example or particular UI route is compulsory.
4. Integrate and exercise combined behaviour on Windows, including independent frontend lifecycles, realistic editing and execution, interaction, retained information, representative computational alternatives, and distribution where changed. Investigate failures and design drift in context. Record actual evidence and limitations.
5. The engineer reviews the achieved product experience and decides scope and final acceptance. Experiments, user information and ongoing enhancements remain possible after integration. The academic work uses existing evidence first and adds focused results when useful; do not rerun or require an artificial benchmark to advance the product.

## Coordination and decisions

Each branch plan owns its bounded work; changes affecting multiple areas are coordinated against current branch heads. Integrate verified related changes to stage2, then advance dependent work. Avoid concurrent edits to the same files without isolation. Keep existing PR descriptions fixed except verified milestone status and active reference corrections; propose scope changes to the engineer. Drafts identify proposed outcomes and uncertainty rather than inventing acceptance by the engineer.

Reviewers assess purpose, observable contribution and end-to-end effects, not class counts, checklists or similar Java signatures. Document conclusions, not every ephemeral attempt. Preserve reusable evidence at stable revisions; avoid stale duplicate specifications. Compare methods under actual task, conditions and costs, recording failures and abstentions. An incorrect result is not necessarily a failed Run. Consult the engineer on consequential product or architecture decisions; choose ordinary programming details directly.

## Initial discussion points

Which emerging assistance opportunities merit attention first; intended pet appearance and interaction; and which current Dashboard pain points matter most are open to exploration with the engineer. No example, specific model, response modality or general scheduler is assumed. The working plans on the four branches describe how to investigate and deliver, not a predetermined set of features.

## Drift review and operational handoffs

The initial plan identified shared work but did not define how frontend or functionality contributors obtain Core changes, nor how the Core response reaches them. The scoped [coordination and boundaries](COORDINATION.md) now defines that route, current ownership, request and response contents, and integration. Contributors can work from their role-specific boundary notes without reconstructing the whole application, while still following AGENTS.md and consulting authoritative shared contracts when a need crosses them.

The review also makes whole-stage coverage explicit in COORDINATION.md without converting product dimensions, examples or unverified prototype behaviour into a compulsory feature catalogue. Useful assistance emerges from integration of the areas, not a separate department. The existing Companion implementation remains exploratory and does not establish a final design. Existing reports, fixes and prior research are evidence at their actual revisions; they are neither automatically current defects nor work to repeat.
