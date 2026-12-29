# System Resources, Adaptive Selection, and Installer — Design Note

**Date:** 2026-12-22  
**Status:** Engineer-accepted direction. Core `SystemResources` and endpoint are implemented (#165). At `207d133`, `Rank`, `TextScoreMatrix`, `TextSimilarity`, `Extract` and `EvidenceEvaluate` already provide `adaptive(Core)`. Check the actual selection and resource costs before extending it. The engineer has now authorized the installation setup as part of the Stage 2 distribution correction (#160); implementation and verification proceed in the active domain PRs.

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
| **Distribution & Installer** *(#160)* | Reads the same snapshot once during the initial resource setup offered on the first launch of escorIA after installation, installs selected default non-LLM models and tools (ONNX embeddings/QA/NLI, Tesseract `tessdata`, Vosk, etc.) adapted to the computer's available resources—letting the owner modify them or reuse existing local models if any, otherwise using escorIA defaults—and shows a simple **recommended feature/model tier list** for that hardware range. For LLMs (`llama.cpp`), installs or links `llama.cpp` optionally during setup and can invoke `llama download` when supported by the selected binary to download Hugging Face models or let the owner point to already-downloaded local `.gguf` files. | Reusable snapshot + resource-adapted default non-LLM model/tool provisioning (with owner override/reuse) + simple editable recommendation catalog + optional `llama.cpp` CLI invocation. | No custom Hugging Face HTTP downloader; no hard locks blocking the owner from trying a larger model. |
| **Dashboard** | Displays installed vs available resources, recommended tiers (and later the same wizard/model manager under `Configuration`), discovers/parses/edits configuration files directly in the UI (not just opening the folder), and shows hardware context during Playground/experiment comparisons. | Read-only snapshot + editable config UI under `Configuration`. | No UI gating or disabling Operations because hardware looks modest. |

---

## 4. Accepted Decisions

1. **escorIA installs default models and tools adapted to available computer resources (with owner override/reuse).**
   - Non-technical owners should not have to know what ONNX, `tessdata`, or Vosk are or hunt down model files manually to use escorIA's capabilities.
   - During initial setup (and re-accessible from Dashboard `Configuration`), escorIA provisions default non-LLM models and tools adapted to the detected hardware (CPU/RAM/GPU/disk) and wires them into `escoria.properties`, while allowing the owner to modify them or point to existing local models if they already have any (falling back to escorIA defaults otherwise).
2. **`llama.cpp` and LLM `.gguf` models are the sole non-bundled exception.**
   - Offline out-of-the-box LLM support is **not** a hard requirement.
   - Because prebuilt `llama.cpp` binaries vary by backend (CPU, CUDA, Vulkan) and add significant size even for owners who do not use LLM Operations, the agreed flow is:
     1. **Detect** an existing `llama.cpp` installation on `PATH` or a configured path.
     2. **Offer an optional wizard download** matching the detected CPU/GPU backend during initial setup when hardware evidence supports it.
     3. **Reuse existing local `.gguf` models** (and let the owner choose/download Hugging Face models adapted to their hardware through `llama.cpp`'s own CLI).
3. **Feature/model tier recommendations live in an owner-editable file under `ApplicationPaths.CONFIGURATION`.**
   - Simple mapping (e.g., CPU-only / 4 GB VRAM / 8+ GB VRAM → suggested features & models).
   - Informative suggestions only—never enforced or hardcoded by Core.
4. **Configuration files are discovered, parsed, and editable in Dashboard.**
   - Dashboard's `Configuration` tab should not merely open the folder—it should discover, parse, and allow editing configuration files directly in the UI.

---

## 5. Guardrails Against Overengineering

- **Do not** build a generic resource broker, reservation engine, dynamic VRAM allocator, or automatic model-downloading daemon.
- **Do not** gate or disable Operations in the UI because hardware looks modest—label what is recommended vs heavy and let the owner decide (owner sovereignty).
- **Do not** duplicate hardware detection across Installer, Core, and Dashboard—keep the snapshot helper in one shared place and let each area read it.
- **Do not** reimplement Hugging Face downloads when `llama.cpp`'s CLI already handles them.

---

## 6. Implementation

The Windows installer uses standard `jpackage` MSI packaging to install only the immutable application binaries, runtime, JavaFX modules and static Javadoc into the installation directory (`%LOCALAPPDATA%\escorIA`) with Start menu and optional desktop shortcuts. Owner-owned configuration, models, compiled Routine classes, logs and SQLite data live separately in the owner data directory (`ApplicationPaths.ROOT`, defaulting to the OS per-user application data directory such as `%APPDATA%\escorIA` and overridable via `ESCORIA_ROOT` or `-Descoria.root`), so standard MSI upgrades preserve owner data without custom installer scripts or JDK template patching. Dashboard opens the resource setup on the first successful Core snapshot, allowing the initial asynchronous graphics observation to complete and also exposes it from Configuration and the explicit `--setup` application argument. The owner chooses each download or existing file, and can skip or retry. A setup decision is retained per owner data root. Windows Start menu and desktop shortcuts refer to the main escorIA launcher while the engine and frontend executables remain installed for their independent processes.

The CPU ONNX runtime, Tess4J and Vosk libraries ship with the application. Windows hardware inventory and NVIDIA driver observations remain in Core. On Windows x64, setup can provision a matching self-contained ONNX CUDA runtime with its official CUDA and cuDNN redistributables under `tools/onnx-cuda`, or reuse any owner-selected compatible ONNX native runtime directory without requiring the managed dependency bundle layout. Actual runtime compatibility is verified by executing a CUDA computation in a fresh Core process before setup activates the runtime configuration; owner-provided directories retain the host library search path while managed downloads are verified in isolation. The owner chooses when to restart Core. Model data are acquired on the owner's selection under `resources/`; the setup validates each artifact before activating its configuration. `resource-recommendations.json` and `llama-recommendations.json` are ordinary owner-editable catalogs in `configuration/` and can be revisited or reloaded from Dashboard Configuration. The optional llama.cpp setup validates managed release archives and checks that owner-selected executables are runnable before activation, distinguishes damaged local runtime folders, and can use `llama download` when supported by the selected binary for GGUF acquisition while reusing the tool's cache. No model selection or download occurs inside the MSI transaction.

## 7. Related References

- Core `#125` design note: https://github.com/DidacLL/escorIA/pull/125#issuecomment-7932291833
- Dashboard Stage 2 plan: [current Stage 2 plan](../../.agents/stage2/PLAN.md)
- Architecture (Family selection strategies): [ARCHITECTURE.md](../ARCHITECTURE.md)
