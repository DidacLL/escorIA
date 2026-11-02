# Architecture — working design

**Status:** open, editable. This is not the accepted seven-module design and does not choose a stack. The [engineering baseline](../engineering/baseline.md) contains the established technical premises.

## Real functional needs shaping the design

From [product.md](product.md): reusable direct actions; small local computational contributions; persistent data and grounded retrieval; short conversation; simple OS context; optional autonomous and cooperative activity; owner inspection and correction. The 16 examples are **illustrative**, not a contract to implement all of them.

The first viable demonstration should exercise a **complete usable routine** and be measurable against a direct-inference alternative. Two serious candidates remain: (a) capturing/retrieving selected material using stored sources and (b) managed normal folders with an incremental `INDEX.md` containing a short description per file. Neither is yet selected.

## Design boundaries already settled

- Resident core and independent frontend, IPC local.
- `Routine` as composite `Operation`; ordinary software remains the default mechanism.
- Persisted application information independent of model contexts; horizontal cooperation can use that information.
- Computational implementations are replaceable contributors, not system authorities.
- UI and owner control can access the same records and intermediate artifacts used by routines.

## Decisions that still require real design

| Decision | Necessary evidence |
|---|---|
| First complete use case and minimum acceptance tests | Owner utility, limited-model feasibility, end-to-end behavior, PAC2 schedule |
| Actual code-module boundaries | Behaviors, inputs/outputs and dependencies needed by the chosen use case |
| Input/context capture | Real integration methods for selected text, file, URL, active window, etc.; avoid universal assumptions |
| Persistent representation/retrieval | Needed records, provenance, corrections, query paths; no universal ontology |
| Interface/core transport and stack | Portability, local IPC support, native integrations, developer cost |
| Local inference integration | Model quality **on the selected task**, resource budgets and fallback behavior |
| Measurement | Same inputs/task for direct vs engineered variants, visible errors and total costs |

## Reconciliation of supplied documents

| Source | Retained meaning | Discarded / still unaccepted |
|---|---|---|
| `TFG_Definicio_Producte_Consolidada.md` | Current comprehensive product vision and 16 candidate behaviors; copied into `product.md`. | Does **not** approve a PoC domain or stack. |
| `TFG_Definicio_Producte_Assistent_AI_Native.md` and `TFG_Definicio_Producte.md` | Owner interactions, local information, autonomy, incremental utility; represented in current product definition. | Annex's nine fixed verbs are superseded. |
| `TFG_Product_Definition.md`, `TFG_Definicio_Producte_Arquitectura_v3.md` | Composition, persistent cooperation, frontend/core decisions. | Draft architecture's claims of completion/validation, any unverified module taxonomy. |
| `TFG_Especificacio_Arquitectura_v0_1.md` | Useful questions about component boundaries and interactions. | The seven-module breakdown is **a proposal, not an accepted architecture**. |
| `TFG_Computational_Blocks_2026-11-01.md` | Evidence that different computations may contribute to operations. | Nine blocks as mandatory system primitives. Six later capabilities are also a working vocabulary only. |
| `TFG_Nota_Producte_Utilitat_Modesta_Carpetes_Gestionades.md` | Concrete managed-folder index candidate, already in product definition. | Extended document summarization is not required. |
| `TFG_Architecture_Definition_Plan.md` and other earlier planning drafts | Trace of earlier questions. | Prior proposed development order and runtime choices do not bind current decisions. |
| PAC0 / PAC1 (PDF + existing TeX) | Research question, submission history and evaluation criteria. | PAC1's speculative technical sequence is **revisable**, unlike official submission dates. |

No historic draft is treated as a governing file. If a real detail is found missing from the current product definition, add it there **only after assessing its status** (requirement, candidate or unresolved).
