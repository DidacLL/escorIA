# Academic contribution — Current delivery

Establish the academic deliverables corresponding to the completed investigation and predevelopment work. Complete this bounded contribution to H and continue from its verified outputs.

## Inputs

- H's [brief](BRIEF.md), which records the supplied classroom assignments and memòria template requirements; tutor rubric and feedback for PAC0–PAC2 and the submitted PAC2 PDF. Consult the original academic materials from the engineer when necessary.
- [Existing academic sources](https://github.com/DidacLL/escorIA/tree/12ffdaf3c6ce0cd8fe565ff81a8ec1c277e4b1e0/documentation/tex), including PAC0, PAC1, PAC2, the PAC2 annex sources, architecture and development reports, shared preamble and bibliography.
- [Accepted recovered design](https://github.com/DidacLL/escorIA/tree/029d61b42b2bc80482ec94545ce7550e2e4425e5), [G's current engineering documentation](https://github.com/DidacLL/escorIA/tree/plan/project-documentation/documentation), `documentation/design/TECHNOLOGY.md`, `documentation/design/READINESS.md`, primary investigation records and `documentation/.agents/latex-expert/AI-ASSISTED-DEVELOPMENT.md`.

- [Academic findings and source pointers](ACADEMIC-FINDINGS.md): concrete context recovered from the academic assessment and existing investigation. Use these findings to develop the contribution; verify claims against their primary sources.

## Contributions

Develop the cumulative memòria from the research purpose, applicable university requirements, literature and the actual investigation. Recover the substantive academic and engineering material already available. Develop the objectives and methodology from the research and actual project direction, reconsidering the premature commitments in PAC1. Preserve the submitted revisions through Git history. The memòria's structure follows the official template and the actual research.

Rewrite PAC1 and PAC2 in their existing source files. PAC1 establishes the revised work plan; PAC2 reports the actual progression, deviations and partial results, distinguishing the original planning from subsequent decisions. Reconcile the existing architecture and development reports and PAC2 annex material according to their respective purposes. Address the assessment:

| Finding | Required treatment |
|---|---|
| Missing memòria | Establish the cumulative document with the required front matter and substantive material available now. |
| Gap between objectives and design | Explain the research significance of computational specialization, substitution, composition, preparation/reuse and execution independent of interaction before presenting architecture. |
| §2.2.4 | Contextualize the actual computational problems and feasibility investigations that motivated the semantic selection/judgment, Routine execution, resident core and Dashboard decisions. |
| §2.2.5 | Explain the original requirement, unintended design constraint, consequence and correction. Retain the transport-limit and OCR representation cases as relevant methodological evidence, rather than isolated technical fixes. |
| Local sovereignty | Characterize actual hardware, OS, libraries, model versions and licenses, information locations, connectivity, permissions and owner control. Distinguish development services from application dependencies. Report concrete existing local evidence and identify measurements or installed-product demonstrations still pending. |
| §B.1 | Describe Git concisely; explain the relevant AI-assisted collaboration method in the development report. Separate the academic authoring environment from the software contribution. |
| Architecture and interactions | Show how the accepted functionality enables useful AI-native behaviour through a simple and a more complex illustration drawn from the actual design. Distinguish design illustrations from demonstrated behaviour. |
| Technology selection and innovation | Recover actual alternatives, selection criteria, trade-offs and relevant primary references. Explain the contribution relative to existing approaches without claiming conventional mechanisms as novel. |
| Discussion and conclusions | Interpret available evidence, including negative findings and limitations. Distinguish feasibility investigations from subsequent application evaluation. |
| Planning and formal requirements | Update the forward schedule, verify citations, references, front matter, declarations and applicable impact-assessment criteria. |

## Academic authoring reconciliation

- Move the class declaration out of the shared `TFGPreamble.tex` into each standalone document, selecting its P3CTeX options for its actual purpose (PR for PACs, MEM for the memòria, appropriate options for supporting reports). Keep common TFG metadata and reusable definitions shared. Reconcile the existing `LoadPreamble` calls and document-specific configuration with the current [P3CTeX TFG examples](https://github.com/DidacLL/P3CTeX/tree/main/examples/UOCTemplates/TFGTemplate).
- Establish the common TFG keywords and metadata, licence, front matter and bibliography according to the academic requirements in H's brief. Reconcile the current automatic inclusion of uncited references with the memòria's numbered citations and bibliography.
- Preserve the existing P3CTeX presentation and shared preamble conventions. Use `\pxTerm` / `\pxAcronym` and `\gls` / `\glspl` (and appropriate acronym commands), `\pxTable`, `pxDiagram` and `\pxGantt` where relevant. Share definitions for terms used across imported sources.
- Use deferred `\pxAddAnnex` with selective `\pxInput` reuse and automatic GLS and bibliography output, rather than duplicating content or printers. P3CTeX orders annexes before glossaries and bibliography so annex-only terms and citations are included. Keep the default no-index glossary backend.
- Preserve the existing early GLS loading workaround for the `cleveref`/`amsmath` ordering problem until the actual combined document configurations compile without it. Preserve `LoadPreamble`'s document-specific options and starred report behaviour when reconciling its implementation. Use the ordinary TFG presentation; no additional AI-authorship apparatus is requested.
- Build and inspect all affected standalone documents. Ensure that each intended PDF is verified independently: the two existing `InformeDissenyEscorIA.tex` sources share an output basename in the current build arrangement. Check citations, cross-references, glossary, imported annex material and rendered presentation. Report any remaining build limitations.

## Acceptance

The cumulative memòria, revised PAC1 and PAC2 and reconciled supporting material communicate the research and engineering work performed and satisfy the applicable current academic requirements. Substantive gaps, unverified claims and subsequent evidence needs are explicit. Verify against the original assessment and university materials. Retain access to submitted revisions through Git history and report verification limitations.

Integrate the verified contribution into H. Close this assignment when its outcome is accepted; remove its consumed working brief and findings when no longer needed.
