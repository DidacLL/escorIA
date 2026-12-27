# Stage 2 · Everyday assistance

Build on the resident application so the owner can use established assistance during ordinary work, with or without a frontend open where appropriate. Software can acquire evidence, act, retain what matters and improve later work. The owner need not understand the implementation. Start from the assigned outcome and [product definition](../../documentation/PRODUCT.md). Examples, findings and old code do not assign work.

**[Orchestrator](../../workflows/ORCHESTRATOR.md)** — Check the [live contributions](https://github.com/DidacLL/escorIA/pulls?q=is%3Apr+is%3Aopen+base%3Astage2) and their diffs against current `stage2`. Set the revision, outcome, exclusive writes and observable result for each [parallel assignment](COORDINATION.md#parallel-assignments). Resolve dependencies, review necessity and combined behaviour, correct deficiencies and integrate verified in-scope work. Take consequential scope and architecture decisions and final delivery to the engineer.

**[Worker](../../workflows/WORKER.md)** — Continue the assigned contribution. Resolve ordinary engineering choices and return the revision, observed behaviour and limitations. A review or cleanup stays within that scope. Check [inherited branches](COORDINATION.md#what-survived-the-rollback) before reusing code. Keep one branch and PR per domain.

**Start here for delivery.** Run [activation and lifecycle](COORDINATION.md#activation-and-integration), [desktop acquisition and frontend work](COORDINATION.md#parallel-assignments), [computational work](COORDINATION.md#functionality) and [installation](COORDINATION.md#installed-verification) in parallel within the assigned scope. The first combined checks are an incoming document that contributes to later work and an owner action that recovers relevant experience. Use them to expose missing connections across the real repertoire. They do not define its limits.

**Activation.** Companion emits an event. Core owns the Trigger, its persisted binding and execution. Dashboard edits that configuration through Core. The bound Operation or Routine determines the behaviour. [What exists and what must connect](COORDINATION.md#activation-and-integration).

## Who owns what

These are independent starting points **when assigned**. Only work using a shared change waits for it.

| Domain and write scope | Work that can proceed independently | Where contributions meet |
|---|---|---|
| `stage2-core` · `local-protocol/`, `core/src/` packages `core`, `application`, `toolkit` and main resources | Trace activation from Application and DocumentInbox. Check Run lifetime, owner notifications and selection acquisition in the originating application. | Core owns shared execution, persistence and client access. Verify activation across restart and deactivation before relying on it in frontends. |
| `stage2-functionality` · `core/src/` packages `operations`, `families`, `routines` | Implement the assigned behaviour with real material. Establish what evidence it uses, how it acts and what later work can reuse. | Use existing Java composition. Coordinate missing desktop access with Toolkit and activation with Core. Exercise the computation independently while those are pending. |
| `stage2-dashboard` · `dashboard/` | Preserve authoring, experimentation, editable information and inspection of Runs. | Edit trigger configuration through CoreClient. Distinguish disabling future activation from stopping a running task. |
| `stage2-companion` · `companion/` | Evaluate the draft against the [design work](https://github.com/DidacLL/escorIA/blob/stage2-design/.agents/stage2/design/LANDING.md) and ordinary desktop use. Check focus changes and whether interaction interrupts work. | Emit events and present results. Keep Operation bindings out of Companion. Closing it must leave unrelated Core work running. |
| `stage2-design` · `.agents/stage2/design/` | Resolve actual interaction and presentation needs with the engineer. | Distinguish accepted choices from studies before frontend implementation. |
| `stage2-distribution` · `distribution/` and installer documentation | Check startup, owner files, optional resources and upgrades on Windows. | Coordinate a single writer for shared build files. Verify the integrated installation without a development checkout. |
| `stage2-experiments` and `stage2-mcp-experiments` · `experiments/`, `mcp/` | Continue engineer-directed research independently. | Leave active runs and their branches alone. Experimental fixtures and runtime choices stay scoped to the study. |

## Decisions that matter in code

- Follow the [architecture](../../documentation/ARCHITECTURE.md) and [technical decisions](../../documentation/TECHNICAL-DECISIONS.md). Agree changes to shared contracts with the engineer before coding against them. Use the [interview](../../documentation/STAGE-2-PRODUCT-EXPANSION.md) to distinguish agreed behaviour from proposed APIs.
- Establish where information comes from. A pointer can leave the selected text. A window title alone need not identify a project. Attachment, speech and conversation are options in the [interview](../../documentation/STAGE-2-PRODUCT-EXPANSION.md).
- Routines can observe and act directly. Keep live composition in Java. Use serialization at actual storage or protocol boundaries. Do not put an HTTP server around llama.cpp or assume another wrapper. Keep model use optional.
- Check existing capabilities before expanding them. OcrRecognize already returns word positions. An editable fact, a prepared computational artifact and a completed Run have different uses. A successful Run alone does not establish a successful intervention.

Verify the assigned behaviour in its actual environment, including a plausible failure. Check the complete diff for unrelated edits, hardcoded examples and [known drift](../DRIFT.md). Keep heavy capability checks local. CI changes require authorization. Never push directly to `stage2`. The orchestrator checks Windows CI and reviews software changes for drift before integration. The Java workflow filters paths. A documentation-only diff does not exercise the application.
