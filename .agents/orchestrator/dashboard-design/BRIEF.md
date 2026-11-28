# Stage 1 dashboard — Plan brief

## Basis and outcome

Design escorIA's complete application GUI as defined in [PRODUCT](../../../documentation/PRODUCT.md), [STAGE-1](../../../STAGE-1.md) and [engineer decisions](../../pm-peer/stage1/DECISIONS.md). Use the accepted [callable](../../../documentation/design/CALLABLES-TECHNICAL.md) and [application](../../../documentation/design/APPLICATION-TECHNICAL.md) technical designs, [Operation designs](../../../documentation/design/operations/README.md) and relevant #19/#38 evidence. The owner experience must be understandable, low-friction and useful; Routine authoring and experimentation are parts of the application. Preserve modular, replaceable presentation components and the common execution boundary. No particular navigation structure or visual design has been selected.

## Independent investigations

Use separate starting contexts and scoped contributions in `.agents/worker/dashboard-design/`. These are investigation questions, not separate Plans or prescribed solutions. The orchestrator prepares bounded assignments; integrate conclusions before fixing shared interfaces.

| Investigation | Questions and expected knowledge | Environment |
|---|---|---|
| Application experience | Derive the organisation and journeys from actual owner needs: startup/welcome, preferred and all available functionality, activity and outcomes, interactions, configuration and navigation. What information and controls reduce friction? | GitHub chat |
| JavaFX engineering | Investigate standard JavaFX facilities and focused dependencies for reusable controls, structured values, editing, trees, tables and charts. Compare practical benefits, modularity, dependency and packaging costs. Start from the selected stack and available techniques, not an earlier GUI proposal. | Web research + GitHub chat; shell if needed |
| Operation accessibility and presentation | Use the concrete repertoire and owner-authored Routines to determine discovery, meaningful names, arguments, implementation selection and usable result presentation. Account for text, paths, records, collections, images, numeric values and other actual supported representations. How can new Operations be accommodated without bespoke UIs or a universal data system? | GitHub chat; portable Java proofs if needed |
| Activity, outcomes and experimentation | Present live and recent work, results, failures, questions and actual nested observations; examine reusable inspection components and comparison of executions in a dedicated Playground. Determine useful visual/structured representations from actual data, not inferred Java dataflow or an experiment runtime. | GitHub chat; shell for material rendering uncertainties |
| Configuration, information and resources | Identify application settings, implementation configuration and preferences, resource availability and accessible retained information from the existing designs. Distinguish configuration, invocation inputs and retained data. Provide access and editing appropriate to their nature; do not assume a universal information store. | GitHub chat |
| Routine authoring | Determine convenient naming, Java method-body editing, accessible callable signatures/types, save/reopen/activate, diagnostics and saved-versus-active status. Reuse ordinary invocation and inspection. | GitHub chat; Java/JavaFX proofs if needed |

Keep application experience and technology discovery independent before comparing results; give the other investigations relevant accepted contracts, not each other's proposals. Do not have workers independently redefine shared IPC, registration, observation or frontend infrastructure. Preserve the lessons in [DRIFT](../../DRIFT.md): start from product needs and evidence; neither a raw test utility nor an imported AI interface is the product. Layouts and illustrative functionality are not requirements.

## Integration and feasibility

Select a coherent dashboard design, including concrete user interactions, input/output representations, shared presentation components, frontend state and necessary data/IPC contracts. Trace the selected repertoire and representative Routine journeys through the actual interfaces. Reconcile decisions with the documents owning shared contracts. Publish selected design knowledge under `documentation/design/`, not all research.

Reuse #19's [JavaFX](../../worker/technical-feasibility/javafx-windows/REPORT.md), [IPC](../../worker/technical-feasibility/core-ipc/REPORT.md) and [packaged compilation](../../worker/technical-feasibility/packaged-routine/RESULT.md) proofs and #38's [Operation feasibility](../../worker/operation-design/windows-proof/REPORT.md). Targeted candidate proofs are representative input/output controls, compiler diagnostic mapping and editor integration, and handling complex observations/asynchronous GUI updates. Execute only those necessary to resolve material design choices. GitHub chat supports coordination, design and review; Java 25/JavaFX shell work needs Codex, with interactive Windows for actual desktop behaviour. Record environment, actual results and limitations. Complete installed-bundle, clipboard, physical mixed-DPI, resource contention and broader quality checks remain implementation verification unless needed for a design decision. Keep CI to stable integration checks.

## Approved Plan wording

Branch: `plan/stage1-dashboard-design`. Activate after the preparation is integrated.

### Objective
Produce an implementable functional and technical design of escorIA's Stage 1 dashboard as its complete application GUI.

### Milestones
- [ ] Independent investigations of the owner experience, presentation techniques and required dashboard functionality.
- [ ] Integrated dashboard design, concrete application interfaces and resolution of material technical uncertainties.
- [ ] Engineer acceptance of the integrated design.

### Acceptance
The design supports straightforward access to available functionality, useful application information, activity and results, owner interactions, configuration, Routine authoring and experimentation. Concrete data and IPC paths support the selected Operations and Stage 1 behaviour. Frontend components are modular, reusable and extensible. Necessary technical choices are supported by evidence.

### Scope
Use the accepted product, architecture, repertoire and technical designs, together with the dashboard design brief. Functional simplicity and implementation readiness are the priorities. Companion design and visual refinement belong to Stage 2.
