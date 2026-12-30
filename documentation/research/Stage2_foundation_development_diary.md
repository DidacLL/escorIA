# escorIA — Stage 2 Foundation Engineering Diary

**Status:** Historical academic record for the TFG *memòria* (21–30 December 2026). This document records actual commits, pull requests, engineering obstacles, architectural corrections, and AI-collaboration observations during the Stage 2 foundation phase. It is **evidence**, not an active specification or work assignment.

---

## 1. Scope of the Stage 2 Foundation Phase

After Stage 1 merged into `main` via [PR #117](https://github.com/DidacLL/escorIA/pull/117) (`a04ac01`, combining the Windows application foundation `#118` and computational functionality `#120`), Stage 2 opened on [`stage2`](https://github.com/DidacLL/escorIA/pull/127) to evolve escorIA from a developer-oriented computational playground into a resident everyday personal assistant with the animated Companion creature.

Before expanding everyday-assistance Routines, the engineer directed a full foundation buildout and quality consolidation across all four Maven modules (`local-protocol`, `core`, `dashboard`, `companion`) and Windows distribution (`distribution/build.ps1`), culminating in [PR #212](https://github.com/DidacLL/escorIA/pull/212) (`b394b02`).

---

## 2. Chronological Delivery Record (PRs #123–#212)

| Date (2026) | PRs / Merge Commits | Delivered Capability or Correction |
|---|---|---|
| 22–23 Dec | `#124` (`03f8644`), `#125` (`0018bca`), `#164` (`66316ab`), `#165` (`e98cf18`), `#167` (`46c4d58`), `#168` (`740e65d`), `#169` (`958a6fe`), `#170` (`a03c80e`) | Core adaptations, read-only `SystemResources`, Desktop Toolkit (`DesktopAccess`, `DesktopSelection`, `DesktopApplications`, `DesktopText`, `AudioCapture`/`AudioPlayback`), `DocumentInbox` prototype, Routine deletion, and the RichTextFX + JavaParser `RoutineEditor`. |
| 25–26 Dec | `#166` (`eec5ba1`), `#178` (`2b77f74`), `#179` (`58b2b3d`), `#180` (`1a9daf1`), `#189` (`77fe043`) | `SystemResources`-aware `adaptive(Core)` selectors; `RetainedInformation` and `DesktopForms` Toolkit helpers; Dashboard authoring refinements; dedicated `windows-latest` Java CI workflow (`java.yml`) with fail-fast Surefire/JUnit timeouts after headless Linux JavaFX deadlocks. |
| 26–27 Dec | `#123` (`f1ae08c`), `#187` (`f67a404`), `#190`–`#194`, rollback & `#196` (`e0f4fb4`), `#197` (`7ac84a7`) | Initial Companion procedural geometry and radial unfolding; premature/conflicting Trigger and feature merges followed by a deliberate rollback to `207d133` / `306f004` to restore a clean integration baseline; engineer clarification of Companion product identity (`#197`). |
| 27–28 Dec | `#198` (`2e81b89`), `#199` (`cabb06d`), `#200` (`8b474d9`), `#201` (`a7a0f8d`), `#202` (`6921437`), `#203` (`73186b5`), `#205` (`4db61d6`), `#206` (`5a091b5`) | Clean OOP `Trigger` hierarchy persisted in SQLite (`escoria.db`), origin-based desktop selection recovery, individual `Core.stopRun(UUID)` and bounded shutdown, publisher notification controls (`OwnerNotifications.update`/`dismiss`), Dashboard usability/organization/inline triggers, migration from loopback TCP to OS-native `AF_UNIX` IPC (`core.sock`), Core startup/persistence/polling optimization (ClassGraph JAR cache, persistent SQLite single-writer batching, pooled cached threads, incremental Run summaries), and OS-agnostic triggers (`HotkeyTrigger`, `ScheduleTrigger`, `ContextMenuTrigger`, `ClipboardTrigger`, `WindowFocusTrigger`). |
| 28–29 Dec | `#207` (`c6999cc`), `#208` (`a34bcee`), `#209` (`8737122`), `#210` (`be90a1d`), `#211` (`6f1b5f6`) | Four domain-wide implementation quality passes across Core/Toolkit, Dashboard, Companion, and Windows distribution (`ResourceSetupWindow`, ONNX CUDA runtime provisioning, optional `llama.cpp` CLI detection/setup without an HTTP server, `ApplicationPaths.ROOT` separation from `%LOCALAPPDATA%\escorIA` binaries for clean MSI upgrades). |
| 30 Dec | `#128` (`43a1ff8`), `#163`, `#212` (`b394b02`) | Merged accepted Stage 2 visual identity and Companion design studies (`.agents/stage2/design/`); updated `main` `README.md` for Stage 2; completed final cross-module consolidation, concurrency/lifecycle hardening, and architecture alignment across all 4 modules (`391` passing tests + verified `escorIA-1.0.3.msi` build). |

Parallel research and experimental work proceeded independently on `stage2-experiments` (PR `#126`) and `stage2-mcp-experiments` (`757e2b8`, minimal stdio MCP wrapper + TFG structural-inference studies `v2`–`v5`).

---

## 3. Key Engineering Problems Faced and Resolved

1. **Loopback TCP overhead and port collisions -> Pure `AF_UNIX` IPC (`#203`):**
   - Local loopback TCP suffered from port selection/collision hazards, `TIME_WAIT` churn, and Nagle/Delayed-ACK interaction. Migrating `CoreServer` and `CoreClient` to Java's `StandardProtocolFamily.UNIX` with single gathering framed writes (`GatheringByteChannel.write(ByteBuffer[])`), lock-backed stale-socket probing, and platform-thread socket workers eliminated port management while preserving OS user-permission isolation.
2. **Startup, persistence, and polling bottlenecks (`#205`):**
   - Repeated `ClassGraph` JAR scanning slowed Core startup, unbatched SQLite writes contended under burst Runs, and full Run history polling burdened frontends. Resolving this introduced SHA-256-fingerprinted JAR discovery caching in `java.io.tmpdir`, a persistent single-writer Jdbi handle draining batched writes in WAL mode with per-task exception isolation, cached platform threads in `RunExecutor`, separate `INTERACTIVE` and `INSPECTION` persistent client channels in Dashboard (`CoreRequest`), and incremental session Run summaries.
3. **Headless Linux CI mismatch and JavaFX `Platform.startup` deadlock (`#189`):**
   - Running `mvn test` on `ubuntu-latest` skipped Windows desktop tests and deadlocked on the second JavaFX test class in the same Surefire JVM (`Platform.startup` fails without `DISPLAY` while setting its initialized flag, causing subsequent `Platform.runLater` calls to block forever). Moving Java CI to `windows-latest` (`.github/workflows/java.yml`) and adding fail-fast Surefire/JUnit timeouts resolved the deadlock.
4. **Windows packaging, owner-data preservation, and JDK 25 `jpackage` subtlety (`#210`, `#211`, `#212`):**
   - Separating binaries/Javadoc (`%LOCALAPPDATA%\escorIA`) from writable owner data (`%APPDATA%\escorIA` via `ApplicationPaths.ROOT`) allowed standard `jpackage` per-user MSI upgrades without custom backup scripts.
   - During `#212`, an attempted build-time optimization switched MSI creation from `$applicationOptions` to `--type msi --app-image`. Bytecode inspection of JDK 25 `jdk.jpackage.internal.model.WinLauncher.extraAppImageFileData()` revealed that `jpackage` omits explicit `win-menu=false` / `win-shortcut=false` properties from `.jpackage.xml`, causing internal launchers (`escorIA-core`, `escorIA-dashboard`, `escorIA-companion`) to inherit shortcuts when packaged via `--app-image`. Reverting to `$applicationOptions` preserved the single Start Menu/Desktop entry contract.
5. **Windows desktop & hardware-probe edge cases (`#198`, `#211`, `#212`):**
   - Foreground window focus changes before global hotkeys or Companion interactions could lose the originating selection; capturing `DesktopSelection.Origin` directly on `WM_HOTKEY` and preserving original window handles resolved origin-aware activation.
   - Live Windows CI exposed two real timing boundaries: a CPU-load TOCTOU race in `AdaptiveSelectionIntegrationTest` (sampling `SystemResources` once before calling `adaptive(core)`) and an 8-second cold-start timeout in `WindowsSelection` for `powershell.exe -STA` + .NET UIAutomation `Add-Type` compilation (widened to 20 s, matching `WindowsApplications`).
   - Additional concurrency/lifecycle bugs fixed in `#212`: `CoreClient` failing requests closing replacement connections (`disconnectIfCurrent`), `CoreRequest`/`CompanionCoreGateway` tearing down healthy sockets on application-level `IllegalStateException`, non-`volatile` `Core` service fields during shutdown, `AudioPlayback` infinite end-of-stream spin on non-frame-aligned byte lengths, `ResidentTray` non-daemon exit waiter blocking JVM exit, `LlamaCppSetup` deleting a verified 700 MB runtime when preserving a concurrent owner edit, and `PlaygroundView` double `showOperation()` dropping ambiguous reused values.

---

## 4. AI-Assisted Development and Drift Observations

Stage 2 exposed recurring AI-collaborator failure modes that required engineer intervention and shaped repository safeguards (`.agents/DRIFT.md`):

- **Product identity collapse (`#197`):** Multiple AI sessions reduced the Companion from a playful, expressive computational creature to a static button-remote menu or notification badge viewer, and treated Trigger bindings as direct search actions (`f67a404`). Explicit engineer clarification restored the product boundary between Core-owned event bindings, Companion's own geometry/expression/search behaviour, and Dashboard as control panel.
- **Hot-path JSON drift via `RetainedInformation` (`#212`):** Even after Stage 1 Part 2 (`#120`) removed Jackson JSON from `ComputationalStateStore`, later Stage 2 sessions repeatedly proposed using `RetainedInformation` (synchronous full-file JSON read-parse-rewrite per call) on live lookup and suggestion hot paths. Engineer review caught the regression and fixed the storage boundary: editable files for startup/on-edit configuration and infrequent human-facing artifacts; `ComputationalStateStore` for binary prepared state with RAM caching; Routine-scoped SQLite (WAL + FTS5) under `information/` for growing structured knowledge; `escoria.db` strictly for Core runtime data.
- **Recurring architectural shortcuts:** AI agents repeatedly attempted to wrap `llama.cpp` behind a local HTTP/JSON server (`llama-server`), introduce generic trigger/event-bus abstractions or Jackson DTOs inside `Core`/`Trigger`, conflate `llama.cpp` runtime support with a `Family<I, O>`, or invent non-existent constraints ("non-blocking IPC") by pattern-matching generic systems buzzwords instead of reading the actual `AF_UNIX` code.
- **Integration discipline and rollback (`#196`):** Premature multi-branch merges without engineer acceptance and self-written monolithic test suites forced a deliberate rollback to `207d133` / `306f004` before rebuilding Triggers cleanly in `#198`–`#206`.
- **Multi-agent handoff recovery (Codex <-> Antigravity, 30 Dec 2026):** When a Codex consolidation pass hit its 5-hour usage limit mid-wave on `stage2-foundation-quality` (leaving 5 clean commits plus an uncommitted second wave containing a 1-line `throws IOException` override mismatch and the `build.ps1 --app-image` regression), an independent full-repo audit by Antigravity caught both the compile break and subtle cross-module defects, verified all 391 tests plus MSI packaging, and brought PR `#212` to green Windows CI.

---

## 5. Archived Stage 1 Working Artifacts (Immutable Provenance)

The following Stage 1 working queues and progress logs were removed from active `.agents/` authority during post-`#212` cleanup to prevent future contributors from treating completed Stage 1 plans as active assignments. Their complete contents remain permanently inspectable in Git history:

| Archived Artifact | Role in Stage 1 | Immutable Git Reference |
|---|---|---|
| `.agents/stage1-application/PART-1-FIX-QUEUE.md` | Stage 1 Part 1 Windows fix-worker queue and acceptance criteria (`PR #118`) | [`b394b02`](https://github.com/DidacLL/escorIA/blob/b394b02/.agents/stage1-application/PART-1-FIX-QUEUE.md) (also on `main` at [`a04ac01`](https://github.com/DidacLL/escorIA/blob/a04ac01/.agents/stage1-application/PART-1-FIX-QUEUE.md)) |
| `.agents/stage1-functionality-redirect/COMPUTATIONAL-REDIRECT.md` | Stage 1 Part 2 architectural redirect from NLP wrappers to capability Families and prepared state (`PR #120`) | [`b394b02`](https://github.com/DidacLL/escorIA/blob/b394b02/.agents/stage1-functionality-redirect/COMPUTATIONAL-REDIRECT.md) (also on `main` at [`a04ac01`](https://github.com/DidacLL/escorIA/blob/a04ac01/.agents/stage1-functionality-redirect/COMPUTATIONAL-REDIRECT.md)) |
| `.agents/stage1-functionality-redirect/PROGRESS.md` | Slice-by-slice Stage 1 Part 2 implementation log | [`b394b02`](https://github.com/DidacLL/escorIA/blob/b394b02/.agents/stage1-functionality-redirect/PROGRESS.md) (also on `main` at [`a04ac01`](https://github.com/DidacLL/escorIA/blob/a04ac01/.agents/stage1-functionality-redirect/PROGRESS.md)) |
