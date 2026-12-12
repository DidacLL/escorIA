# escorIA — North Star

## Project

| Dimension | Grounding |
|---|---|
| Purpose | Build an open-source, experimental personal assistant for a single owner's computer. Combine useful functionality, retained information and work performed at the right time to improve everyday use. |
| Development | One engineer develops and maintains escorIA with AI assistance. The engineer decides technical scope and accepts changes. AI collaborators contribute through discussion, execution and review. |
| Product and project | The owner is the product user and may have any level of technical expertise. The engineer is the project decision-maker. Git, GitHub and AI collaborators support development outside the application. |
| TFG | The computer engineering TFG investigates a bounded part of escorIA. [PAC0](documentation/tex/PAC0/DidacLlorens_TFG_PAC0.tex) frames useful local assistance under owner control and investigates how far system engineering can compensate for limited computation. Academic deliverables follow the UOC assignment and report the actual implementation and evidence. |

## Design compass

- **Owner sovereignty.** The owner governs behaviour, information and computational resources. Use the owner’s computing environment and existing permissions. Treat mistakes, experiments and personal ways of organising information as ordinary use. Functionality used by automation must be accessible, inspectable and manageable by the owner.
- **Autonomous normal use.** Design established behaviour to run without routine supervision or recurring approval. Ask for input when the work genuinely needs it. Early use can establish reusable information and preferences so later work needs fewer questions. Prompting the owner is not the general fallback for a design that cannot handle ordinary conditions.
- **Useful functionality on ordinary hardware.** Target commodity computers, including CPU-only and resource-constrained machines. Combine ordinary software, retained information and specific computational contributions. The complete application can run without an LLM. Imperfect answers and execution failures are design conditions. Inspection serves understanding and computational experimentation.
- **Boundaries.** escorIA is a local personal application that runs established behaviour. Agentic development workflows belong to the people and tools building it. A chatbot, autonomous LLM controller, mandatory human-in-the-loop review, hosted service, universal workflow engine, or generic semantic store supplies no default architecture for escorIA.
- **Owner-editable information.** Prefer editable information and configuration to hardcoded values where this can be provided straightforwardly.
- **Proportional engineering.** Develop useful functionality and computational experiments through ordinary Java, using existing libraries and OS facilities directly. Modularity makes functionality easy to develop, replace and combine. Choose the simplest design that delivers the required behaviour and can be maintained by one engineer.

## Current baseline

The [December 2026 baseline](README.md#development-status) retains the [accepted architecture decisions](documentation/ARCHITECTURE.md), both [academic delivery commitments](STAGE-1.md) and the [research evidence](documentation/RESEARCH.md). The former Stage 1 SDD and implementation are historical. The detailed foundation design and conforming application are pending.

## Evidence and drift

- Technical designs describe solutions to product needs, not additional product requirements. Evaluate mechanisms by the functionality they provide; remove unnecessary mechanisms together with their dependent obligations.
- Trace a disputed claim to an explicit engineer decision or relevant primary source. Use files, diffs and checks to verify what the implementation does. A merged suggestion, successful document build or confident handoff does not prove runtime behaviour.
- Preserve the distinction between product requirements, architecture, delivery scope and implementation choices. Settle shared design decisions and substantiate material feasibility before implementation; leave ordinary coding choices to the implementer. Surface consequential conflicts with their source and practical effect.
