# Plan H — Academic development and reports

**Execution is suspended pending engineer acceptance of the recovered repository.**

[Development roadmap](https://github.com/DidacLL/escorIA/blob/stage-1/.agents/pm-peer/stage1/ROADMAP.md).

## Workstreams
- Research foundations: develop the motivation, state of the art, research objectives and methodology from the original investigation and the actual direction of escorIA.
- Engineering contribution: explain and justify the requirements, selected functionality, technologies, architecture and implementation using the investigations, engineering documentation and actual development evidence.
- Development methodology: examine the engineering process and AI-assisted development, its evolution, observed difficulties and methodological findings.
- Evaluation and discussion: interpret the investigations that informed the design, the subsequent experimental evaluation of escorIA, its achievements, limitations and implications.
- Academic deliverables: progressively develop the cumulative memòria, successive PACs, relevant supporting reports, bibliography, annexes and final presentation and defence materials according to their respective purposes and applicable requirements.

## Academic deliverables

The UOC classroom assignments, supplied memòria template, assessment rubric and tutor requirements govern the academic deliverables. PAC0 and NORTHSTAR.md establish the research motivation; develop the academic account from the actual investigation, the engineer's direction, literature and evidence.

Maintain one cumulative Catalan memòria throughout the TFG. At each delivery, accompany it with the required PAC document or short progress report and the code produced so far, as applicable. Develop the architectural, computational and development-methodology contributions within the memòria. Retain supplementary material only where it provides independently useful detail; no standalone architecture or development-environment report is required.

### Memòria

Include the cover (title, author, degree, area, tutor, PRA, delivery date), chosen licence, work card (title, author, tutor, PRA, delivery month/year, degree, area, language, credits and at most three director-validated keywords), Catalan and English abstracts (up to 250 words each), contents, figure and table lists.

Follow the supplied template's organization:

| Chapter | Content |
|---|---|
| Resum | Background, method, results, conclusions and original contribution. |
| Introducció | Context and justification; objectives; approach and chosen strategy; resources, tasks and planning (Gantt or equivalent, PAC milestones); summary of contributions and products; overview of chapters. |
| Estat de l'art | Prior work, relevance, contribution and research hypotheses. |
| Metodologia | Methods employed and their justification. |
| Resultats | Results corresponding to the applied methodology. |
| Discussió | Interpretation of results in relation to the research questions. |
| Valoració econòmica | Only if applicable. |
| Conclusions | Lessons and attainment of objectives; future work; critical assessment of planning, methodology and changes. |
| Glossari | Relevant terms and acronyms. |
| Bibliografia | Numbered references cited in the text, with sufficient bibliographic information and access dates for web sources. |
| Annexos | Supplementary, self-contained material where useful; the main argument must stand on its own. |

Develop the requirements, design, implementation and evaluation within this organization. Address ethical-social, sustainability and diversity impacts in accordance with the rubric. Interim results and conclusions reflect available evidence. Develop the academic argument with the depth it requires and the concision its exposition permits.

### PACs and final delivery

- PAC0: initial proposal — title, keywords, topic and relevance, problem, motivation, provisional objectives and scope, bibliography.
- PAC1: agreed work plan — description, general and specific objectives, tasks, milestones and schedule, risks and mitigation, PAC/final deliverables and memòria structure. Reconcile changes to academic commitments with the engineer.
- PAC2/PAC3: progress report — 0. Identificació del treball i data de l'informe; 1. Descripció de l'avanç del projecte (attainment of objectives/results and justification of changes); 2. Relació de les activitats realitzades (planned and additional activities); 3. Relació de les desviacions en la temporització i accions de mitigació, updating the schedule as needed; 4. Llistat dels resultats parcials obtinguts fins al moment (attached deliverables). PAC2 optionally includes 5. Comentaris del vostre director particular.
- Final delivery: completed memòria, applicable code and supporting material, presentation/video and defence according to the final assignment and calendar.

Explain how escorIA's computational contributions, interchangeable implementations, Routine composition, retained information, resident execution and Dashboard serve the investigation into useful AI-native software under local resource constraints and owner authority. Characterize the actual execution environment and justify significant engineering decisions relative to alternatives. Distinguish feasibility evidence, functional verification and research evaluation. The substantive application-level experimental evaluation follows Stage 1.

## Academic sources and authoring

- Academic requirements above derive from the classroom PAC0–PAC3 instructions, the supplied memòria template (received as `DOC-20261206-WA0032.docx`) and tutor rubric/feedback, reviewed on 6 December 2026. Consult the originals in the engineer's academic materials as needed. Confirm PAC4, presentation/defence, current calendar and authorship/AI-use requirements against their applicable sources.
- Use the existing academic sources under `documentation/tex/`, accepted engineering definitions, G's documentation, technology-selection and feasibility records, implementation revisions, `documentation/.agents/latex-expert/AI-ASSISTED-DEVELOPMENT.md` and I's results. Earlier submissions provide historical academic material and evidence of the investigation's evolution.
- Consult [P3CTeX TFG/MEM documentation](https://github.com/DidacLL/P3CTeX/blob/main/tex/doc/tfg-memory.md) and its [TFG template examples](https://github.com/DidacLL/P3CTeX/tree/main/examples/UOCTemplates/TFGTemplate). Use the shared TFG metadata, separate MEM presentation, multilingual abstracts, work card, indexes, annexes and supported selective source reuse as appropriate. Maintain document-specific PAC/PR and standalone report presentation. The package examples do not prescribe university requirements. Configure MEM separately from PAC/PR; verify the licence, work card, abstracts, indexes, glossary and numbered citations in the rendered document.

- UOC's *Redacció de textos cientificotècnics* (P08/19018/00445) and *Presentació de documents i elaboració de presentacions* (P08/19018/00446) guide writing, referencing, layout and presentation. Write coherent, precise Catalan for a technically educated reader unfamiliar with escorIA; introduce concepts before using them, maintain technical terminology, substantiate claims with primary sources, and explain figures in the text. Presentation material supports the oral explanation rather than reproducing the memòria.

## Execution and boundaries
Start after recovery acceptance. Current assignment: [academic contribution](CORRECTION.md). Follow workflows/LATEX-EXPERT.md; consult P3CTeX and actual primary sources. H owns academic TeX and bibliography. G supplies engineering documentation, I supplies experimental evidence and F supplies installed-product evidence. Reference immutable relevant stage-1 revisions rather than merging unfinished code into academic work. Preserve prior submitted sources; distinguish proposed new text and verified deliverables. Reconcile scope/deadline decisions with the engineer. Compile affected documents using the established toolchain, inspect references and rendered pages where possible, report real limitations. No academic claim of runtime success from CI alone.

