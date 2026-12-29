# escorIA — North Star

## Project

| Dimension | Grounding |
|---|---|
| Purpose | Build an open-source, experimental personal assistant for a single owner's computer. Combine useful functionality, retained information and work performed at the right time to improve everyday use. |
| Development | One engineer develops and maintains escorIA with AI assistance. The engineer decides technical scope and accepts changes. AI collaborators contribute through discussion, execution and review. |
| Product and project | The owner is the product user and may have any level of technical expertise. The engineer is the project decision-maker. Git, GitHub and AI collaborators support development outside the application. |
| TFG | The computer engineering TFG investigates a bounded part of escorIA. [PAC0](documentation/tex/PAC0/DidacLlorens_TFG_PAC0.tex) frames useful local assistance under owner control and investigates how far system engineering can compensate for limited computation. Academic deliverables follow the UOC assignment and report the actual implementation and evidence. |

escorIA challenges the industry's delegation of engineering, personal information and user sovereignty to corporate AI infrastructure. Its research investigates how much capacity can be displaced from the model to the software.

## Design compass

- **Owner sovereignty.** The owner governs behaviour, information and computational resources. Use the owner’s computing environment and existing permissions. Treat mistakes, experiments and personal ways of organising information as ordinary use. The owner can invoke Operations and Routines, inspect their executions and modify their configuration. Ordinary logs are a valid means of inspection.
- **Personal software.** Do not add any security policy or mechanism to escorIA. This is open-source experimental personal software: playful, irreverent, unconventional and closer to a punk independent invention than a corporate product. Clever ideas, solid clean code and honest experiments matter; exhaustive assurances and corporate product guarantees are not the objective.
- **Autonomous normal use.** Design established behaviour to run without routine supervision or recurring approval. Ask for input when the work genuinely needs it. Early use can establish reusable information and preferences so later work needs fewer questions. Prompting the owner is not the general fallback for a design that cannot handle ordinary conditions.
- **Useful functionality on ordinary hardware.** Obtain useful functionality on ordinary personal computers, including those without a dedicated GPU. Exploit CPU, GPU or combined computation according to the actual capabilities of the techniques and resources available. Use domain knowledge, problem decomposition, specialization, composition and retained information to obtain capabilities beyond those of individual computational resources. AI is not synonymous with LLMs. Models are resources, not the centre of the application. Explore alternative computational methods, including different uses of the same model. Imperfect answers and execution failures are design conditions. Inspection serves understanding and computational experimentation.
- **Boundaries.** escorIA is a local personal application that runs established behaviour. Agentic development workflows belong to the people and tools building it. A chatbot, autonomous LLM controller, mandatory human-in-the-loop review, hosted service, universal workflow engine, or generic semantic store supplies no default architecture for escorIA.
- **Owner-editable information.** Prefer editable information and configuration to hardcoded values where this can be provided straightforwardly.
- **Proportional engineering.** Develop useful functionality and computational experiments through ordinary Java, using existing libraries and OS facilities directly. Modularity makes functionality easy to develop, replace and combine. Choose the simplest design that delivers the required behaviour and can be maintained by one engineer. Java already provides composition, abstraction and substitution. Use it. Apply SOLID principles rather than creating parallel programming machinery. The application foundation is independent of its repertoire. Make experimentation, extension and composition easy.

## Evidence and drift

- Technical designs describe solutions to product needs, not additional product requirements. Evaluate mechanisms by the functionality they provide; remove unnecessary mechanisms together with their dependent obligations.
- Trace a disputed claim to an explicit engineer decision or relevant primary source. Use files, diffs and checks to verify what the implementation does. A merged suggestion, successful document build or confident handoff does not prove runtime behaviour.
- Understand what the application must do and how its parts work together. Resolve ordinary programming decisions during development. Discuss changes to the product or accepted architecture with the engineer.
- Examples are not requirements.
- Experimental conditions are not product restrictions.
- A particular implementation does not define the application.
- A wrong computational answer is not an execution failure.
- Feasibility does not establish necessity or usefulness.
- AI-generated specifications can misrepresent the product, regardless of their detail, consistency or acceptance.
