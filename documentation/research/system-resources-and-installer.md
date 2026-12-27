# System Resources, Adaptive Selection, and Installer — Design Note

**Date:** 2026-12-22  
**Status:** Engineer-accepted direction. Core `SystemResources` and endpoint are implemented (#165). At `207d133`, `Rank`, `TextScoreMatrix`, `TextSimilarity`, `Extract` and `EvidenceEvaluate` already provide `adaptive(Core)`. Check the actual selection and resource costs before extending it. Distribution #160 is an open finding, not an assigned implementation or release requirement.

---

## 1. Purpose

escorIA should adapt to the owner's available hardware (CPU, RAM, GPU/VRAM installed vs currently available, and disk space) without introducing a heavy resource-management framework. This note records the minimal shared concept, how each of the **4 areas** uses it, the agreed `llama.cpp` / recommendation decisions, and the explicit guardrails against overengineering.

---

## 2. The Minimal Shared Concept (`SystemResources`)

One tiny, read-only Java snapshot separating:

- **Installed (static, probed once):** CPU cores, total RAM, detected GPU name and VRAM (optional—via ordinary OS/CLI check such as `nvidia-smi` when present, with graceful CPU-only fallback), and free disk space for models.
- **Available (dynamic, queried on demand):** free RAM, current CPU load, and free VRAM (if detectable).

`jdk.management` (`OperatingSystemMXBean`) is already available in Java 25 for CPU and RAM with zero extra dependencies.

---

## 3. How Each of the 4 Areas Uses It

| Area | Role | What It Actually Needs | What It Does Not Need |
|---|---|---|---|
| **Core (merged #165)** | Owns the tiny `SystemResources` helper (briefly cached so repeated calls are cheap) and optionally exposes one read-only `getSystemResources` endpoint over `local-protocol`. | On-demand snapshot reusable inside Core and readable by frontends/installer. | No daemon, no telemetry DB, no continuous polling loop. |
| **Families** | `adaptive(Core)` selection methods (already anticipated in [ARCHITECTURE.md](../ARCHITECTURE.md)) read `core.getSystemResources()` in ordinary Java and pick an implementation. | Direct in-memory access to the snapshot. | No central scheduler, no capability DSL, no mandatory benchmarking. |
| **Distribution & Installer** *(#160; not assigned)* | Reads the same snapshot once during the installation wizard, shows a simple **recommended feature/model tier list** for that hardware range, installs or links `llama.cpp`, and invokes `llama.cpp`'s own CLI to download Hugging Face models—or lets the owner point to already-downloaded local `.gguf` files. | Reusable snapshot + simple editable recommendation catalog + `llama.cpp` CLI invocation. | No custom Hugging Face HTTP downloader; no hard locks blocking the owner from trying a larger model. |
| **Dashboard** | Displays installed vs available resources, recommended tiers (and later the same wizard/model manager under `Configuration`), discovers/parses/edits configuration files directly in the UI (not just opening the folder), and shows hardware context during Playground/experiment comparisons. | Read-only snapshot + editable config UI under `Configuration`. | No UI gating or disabling Operations because hardware looks modest. |

---

## 4. Accepted Decisions

1. **`llama.cpp` is not bundled in the base installer.**
   - Offline out-of-the-box LLM support is **not** a hard requirement.
   - Because prebuilt `llama.cpp` binaries vary by backend (CPU, CUDA, Vulkan) and add significant size even for owners who do not use LLM Operations, the agreed flow is:
     1. **Detect** an existing `llama.cpp` installation on `PATH` or a configured path.
     2. **Offer an optional wizard download** matching the detected CPU/GPU backend.
     3. **Reuse existing local `.gguf` models** (and download new Hugging Face models through `llama.cpp`'s own CLI).
2. **Feature/model tier recommendations live in an owner-editable file under `ApplicationPaths.CONFIGURATION`.**
   - Simple mapping (e.g., CPU-only / 4 GB VRAM / 8+ GB VRAM → suggested features & models).
   - Informative suggestions only—never enforced or hardcoded by Core.
3. **Configuration files are discovered, parsed, and editable in Dashboard.**
   - Dashboard's `Configuration` tab should not merely open the folder—it should discover, parse, and allow editing configuration files directly in the UI.

---

## 5. Guardrails Against Overengineering

- **Do not** build a generic resource broker, reservation engine, dynamic VRAM allocator, or automatic model-downloading daemon.
- **Do not** gate or disable Operations in the UI because hardware looks modest—label what is recommended vs heavy and let the owner decide (owner sovereignty).
- **Do not** duplicate hardware detection across Installer, Core, and Dashboard—keep the snapshot helper in one shared place and let each area read it.
- **Do not** reimplement Hugging Face downloads when `llama.cpp`'s CLI already handles them.

---

## 6. Related References

- Core `#125` design note: https://github.com/DidacLL/escorIA/pull/125#issuecomment-7932291833
- Dashboard Stage 2 plan: [current Stage 2 plan](../../.agents/stage2/PLAN.md)
- Architecture (Family selection strategies): [ARCHITECTURE.md](../ARCHITECTURE.md)
