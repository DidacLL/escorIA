# escorIA — North Star

## Project

| Dimension | Grounding |
|---|---|
| Purpose | Build an open-source, practical personal assistant for the owner’s computer that supports experimentation. Use reusable functionality, retained information and work performed at the right time to improve everyday use. |
| Development | One engineer develops and maintains escorIA with AI assistance. The engineer decides technical scope and accepts changes. AI collaborators contribute through discussion, execution and review. |
| Product and project | The owner is the product user and may have any level of technical expertise. The engineer is the project decision-maker. Git, GitHub and AI collaborators support development outside the application. |
| TFG | The computer engineering TFG investigates a bounded part of escorIA. [PAC0](documentation/tex/PAC0/DidacLlorens_TFG_PAC0.tex) frames useful local assistance under owner control and investigates how far system engineering can compensate for limited computation. Academic deliverables follow the UOC assignment and report the actual implementation and evidence. |

## Design compass

- **Owner sovereignty.** The owner governs behaviour, information and computational resources. Use the owner’s computing environment and existing permissions. Treat mistakes, experiments and personal ways of organising information as ordinary use. Functionality used by automation must be accessible, inspectable and manageable by the owner.
- **Autonomous normal use.** Design established behaviour to run without routine supervision or recurring approval. Ask for input when the work genuinely needs it. Early use can establish reusable information and preferences so later work needs fewer questions. Prompting the owner is not the general fallback for a design that cannot handle ordinary conditions.
- **Useful functionality on ordinary hardware.** Target commodity computers, including CPU-only and resource-constrained machines. Combine ordinary software, retained information and specific computational contributions. The complete application can run without an LLM. Imperfect answers and execution failures are design conditions. The application exposes what happened so it can be inspected and evaluated.
- **Boundaries.** escorIA is a local personal application that runs established behaviour. Agentic development workflows belong to the people and tools building it. A chatbot, autonomous LLM controller, mandatory human-in-the-loop review, hosted service, universal workflow engine, or generic semantic store supplies no default architecture for escorIA.
- **Owner-editable information.** Prefer editable information and configuration to hardcoded values where this can be provided straightforwardly.
- **Proportional engineering.** Choose simple, concrete designs that meet the product's needs and can be maintained by one engineer. Use the language, existing libraries and OS directly where appropriate. Modularity allows implementations to change locally while preserving their functional contracts. Introduce abstractions and infrastructure for demonstrated needs, not hypothetical alternatives.

## Evidence and drift

- Much of the documentation is AI-generated. It can carry imported assumptions, misreadings and proposals phrased as decisions. Repetition, polish and detail are insufficient evidence of acceptance.
- Trace a disputed claim to an explicit engineer decision or relevant primary source. Use files, diffs and checks to verify what the implementation does. A merged suggestion, successful document build or confident handoff does not prove runtime behaviour.
- Preserve the distinction between product requirements, architecture, delivery scope and implementation choices. Settle shared design decisions and substantiate material feasibility before implementation; leave ordinary coding choices to the implementer. Surface consequential conflicts with their source and practical effect.
