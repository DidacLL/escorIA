# Established technical premises

This is the **small stable engineering reference**, not an approved complete component architecture.

- `Operation`: ordinary or computational reusable action. `Routine`: recursively composed `Operation` (Composite), using conventional logic; not every internal method must be exposed.
- Independent routines may reuse persistent data produced by earlier runs. Conventional events, observations and time can activate them. No central LLM/agent orchestrator is required.
- Information is owner-controlled and persists beyond inference sessions. Storing rich data is acceptable; retrieving the relevant subset for small computations is the real limitation. No mandatory semantic memory model.
- Frontend and resident core are separate processes connected by **local IPC, not required HTTP**. Core should be portable; OS-specific integrations are permitted when useful.
- AI is heterogeneous and optional for many operations: ordinary algorithms, statistics, specialized models and small generative models can contribute. Model output does not automatically authorize application changes.
- Interaction is bidirectional and can be direct or conversational; brief coherent chat, pending interactions and inspectability remain product goals.
- The reference experimental machine has a 4 GB NVIDIA GPU, but the product is not restricted to that device. Early llama.cpp measurements establish performance/resource characteristics, **not semantic competence**.
- Academic PoC is a narrow, measurable realization of the product. Longer document generation, universal desktop understanding and all candidate features are **not** PoC commitments.

**Not decided:** code modules/services, database schema, exact IPC transport, JVM vs .NET, frontend toolkit, inference implementations, approved MVP or domain.

**Not authoritative:** the older nine-`Computational Block` catalogue, the draft six-capability catalogue as a fixed implementation list, or the seven-module topology of architecture v0.1. These are historic explorations, not accepted components.

Changes to these premises require an explicit owner decision; work-in-progress designs belong in `../work/architecture.md`.
