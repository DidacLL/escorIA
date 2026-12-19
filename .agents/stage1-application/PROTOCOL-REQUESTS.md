# Core–Dashboard protocol requests

This document coordinates parallel development of the
Core, shared protocol and Dashboard.

The Dashboard is an independent interaction surface.
escorIA operates independently of its presence and lifecycle.

Record consumer needs here when the existing protocol
does not provide sufficient information or functionality.

Requests are proposals, not architectural decisions.
The Core contributor evaluates them against the accepted
design and actual implementation.

## Pending

### PRQ-001 — Operation input structure

Requested by: Dashboard

Need:
Construct input controls corresponding to an Operation's
actual Java input type.

Current contract:
OperationDTO exposes canonical input and output type names.

Open question:
How should the Dashboard obtain the structure of input
types, particularly Java records, through the protocol?

Resolution: Pending discussion.

### PRQ-004 — Lightweight continuous Run inspection

Requested by: Dashboard

Need:
Continuously observe computational activity, including
Runs that start and finish between Dashboard refreshes,
without repeatedly retrieving historical records or
serializing complete computational values.

Proposed shared representation:

    public record RunSummary(
        UUID id,
        String callerId,
        String operationClass,
        Instant startedAt,
        Instant finishedAt
    ) {}

Proposed CoreClient methods:

    List<RunSummary> getSessionRunSummaries()
    List<RunSummary> getRunSummaries()

The first returns all retained session Runs directly
from memory, including completed Runs.

The second includes historical Runs, preferring current
in-memory information when the same UUID exists.

The Dashboard retrieves complete Run information through
the existing getRun(UUID) endpoint when inspecting a Run.

The Dashboard periodically retrieves session summaries
and updates its existing presentation nodes. Historical
information is retrieved on explicit request, not during
each periodic update.

Consider incremental retrieval if transferring the
complete session summary collection becomes expensive
under actual computational workloads.

Resolution: Pending Core contributor review.

## Accepted

## Implemented

### PRQ-002 — Memory-first session Run inspection

Requested by: Dashboard

Summary:
Retain session `Run` objects in `RunExecutor` (`Map<UUID, Run> runs`) instead of dropping them immediately on completion, and construct `RunDTO` directly from memory on socket threads when available:
- `getRun(id)` checks `runs.get(id)` first and falls back to SQLite for previous-session Runs.
- `getActiveRuns()` builds `RunDTO`s directly from active in-memory Runs (`finishedAt == null`).
- `getRuns()` overlays in-memory session Runs onto SQLite history by UUID so newly started Runs appear immediately.
- `awaitCompletion()` waits until every Run has `finishedAt != null && !thread.isAlive()`.
- Eviction/cleanup of completed persisted session Runs is deferred until real workloads inform a concrete criterion (see `TECHDEBT.md`).

### PRQ-003 — Caller identity (`callerId`)

Requested by: Dashboard

Summary:
Add nullable `String callerId` across `RunRequest`, `RunDTO`, `Run`, `Database` and `runs.caller_id`:
- External surfaces pass their own label (e.g. `"dashboard"`, `"companion"`, `"shortcut"`) via `CoreClient.run(operationClass, input, callerId)` (`CoreClient.run(operationClass, input)` remains as a convenience passing `null`).
- Internal `core.run(...)` calls automatically record the enclosing Run's UUID as `callerId` via Java 25 `ScopedValue<UUID>` bound inside `RunExecutor`, keeping `Operation` agnostic to `Run` and `Core.run(...)` free of `callerId` parameters.
- When no caller exists, `callerId` is `null` (Core never initiates work on its own).
- `Run.await()` / `Run.getOutput()` infer the target type `<O>` on non-generic `Run`, and `RoutineCompiler` generates 1-line `run(...)` forwarders so Routine bodies need no casts or `core.` boilerplate.

## Rejected or superseded
