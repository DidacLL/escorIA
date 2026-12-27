# Stage 2 · Everyday assistance

Start with the outcome the engineer assigned. Use the [product definition](../../documentation/PRODUCT.md) and the actual code that delivers it. For a review or cleanup, stay within that task. A plan, issue, experiment or past implementation cannot authorize another feature.

Check the live [domain PRs](https://github.com/DidacLL/escorIA/pulls?q=is%3Apr+is%3Aopen+base%3Astage2) and the target revision. Continue the assigned contribution or start new work from current `stage2`. Keep one branch and PR per domain. Within a domain, divide concurrent writes by file and let one contributor integrate them.

For implementation, go directly to the [parallel assignments and handoffs](COORDINATION.md#parallel-assignments). For an inherited branch, check [what survived the rollback](COORDINATION.md#what-survived-the-rollback). The engineer selects the outcome. A contributor owns it through working use, including the part that happens after a restart where relevant.

## Who owns what

These are independent starting points **when assigned**. Only work using a shared change waits for it.

| Domain and write scope | Work that can proceed independently | Where contributions meet |
|---|---|---|
| `stage2-core` · `local-protocol/`, `core/src/` packages `core`, `application`, `toolkit` and main resources | Trace activation from Application and DocumentInbox. Check Run lifetime, owner notifications and selection acquisition in the originating application. | Core owns shared execution, persistence and client access. Verify activation across restart and deactivation before relying on it in frontends. |
| `stage2-functionality` · `core/src/` packages `operations`, `families`, `routines` | Implement the assigned behaviour with real material. Establish what evidence it uses, how it acts and what later work can reuse. | Use existing Java composition. Coordinate missing desktop access with Toolkit and activation with Core. Exercise the computation independently while those are pending. |
| `stage2-dashboard` · `dashboard/` | Preserve authoring, experimentation, editable information and inspection of Runs. | Manage established assistance through actual Core capabilities. Distinguish disabling future activation from stopping a running task. |
| `stage2-companion` · `companion/` | Evaluate the draft against the [design work](https://github.com/DidacLL/escorIA/blob/stage2-design/.agents/stage2/design/LANDING.md) and ordinary desktop use. Check focus changes and whether interaction interrupts work. | Emit the agreed interactions and present results. Keep Operation bindings out of Companion. Closing it must leave unrelated Core work running. |
| `stage2-design` · `.agents/stage2/design/` | Resolve actual interaction and presentation needs with the engineer. | Distinguish accepted choices from studies before frontend implementation. |
| `stage2-distribution` · `distribution/` and installer documentation | Check startup, owner files, optional resources and upgrades on Windows. | Coordinate a single writer for shared build files. Verify the integrated installation without a development checkout. |
| `stage2-experiments` and `stage2-mcp-experiments` · `experiments/`, `mcp/` | Continue engineer-directed research independently. | Leave active runs and their branches alone. Experimental fixtures and runtime choices stay scoped to the study. |

## Decisions that matter in code

- Follow the [architecture](../../documentation/ARCHITECTURE.md) and [technical decisions](../../documentation/TECHNICAL-DECISIONS.md). Agree changes to shared contracts with the engineer before coding against them. Use the [interview](../../documentation/STAGE-2-PRODUCT-EXPANSION.md) to distinguish agreed behaviour from proposed APIs.
- Establish where information comes from. A pointer can leave the selected text. A window title alone need not identify a project. Attachment, speech and conversation are options in the [interview](../../documentation/STAGE-2-PRODUCT-EXPANSION.md).
- Routines can observe and act directly. Keep live composition in Java. Use serialization at actual storage or protocol boundaries. Do not put an HTTP server around llama.cpp or assume another wrapper. Keep model use optional.
- Check existing capabilities before expanding them. OcrRecognize already returns word positions. An editable fact, a prepared computational artifact and a completed Run have different uses. A successful Run alone does not establish a successful intervention.

Verify the assigned behaviour in its actual environment, including a plausible failure. Check the complete diff for unrelated edits, hardcoded examples and [known drift](../DRIFT.md). Keep heavy capability checks local. CI changes require authorization. Never push directly to `stage2`. For software integration verify passing Windows CI, independent review and engineer acceptance. The Java workflow filters paths. A documentation-only diff does not exercise the application.
