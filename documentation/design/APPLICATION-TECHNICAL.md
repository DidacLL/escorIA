# Stage 1 application technical architecture

This design implements the accepted [application model](APPLICATION.md) with the stack selected in [TECHNOLOGY.md](TECHNOLOGY.md): Java 25 on OpenJDK HotSpot, JavaFX, local TCP/JSON, standard Java concurrency, files and Java logging. Windows is the first delivery target; common application behavior remains OS-independent. The [callable technical design](CALLABLES-TECHNICAL.md) owns Java Operation, family, Routine, compilation and invocation contracts; the [dashboard design](DASHBOARD.md) owns the Stage 1 JavaFX GUI, workspace views and reusable presentation components. This document owns the process boundary, endpoint descriptor, NDJSON IPC protocol, interaction delivery, retained-information access and inspection transport/bounds.

## Processes and ownership

The installed application has two independently started JVM processes:

- **Resident core:** owns available Operations and Routines, their execution, pending owner interactions, retained application data and inspection records. It provides the local TCP endpoint. Operations and their Java objects execute here, not inside the dashboard.
- **JavaFX dashboard:** the complete application GUI. Presents available functionality, application information, activity, outcomes and owner interactions; supports configuration, Routine authoring and experimentation. Presentation components are modular and reusable. It communicates with the core only through IPC. Closing its window ends its connection and process, not the resident core or calls running there. Concrete GUI views, controls and frontend state belong to the [dashboard design](DASHBOARD.md); all shared IPC contracts are owned here.

A JavaFX companion can later use the same core protocol without defining its Stage 2 presentation here. Several frontend connections may coexist; none owns the lifetime of a call. The core can also run without any connected frontend. No service manager, broker, generic workflow runtime or Windows service is necessary.

The core accepts IPC connections and dispatches execution separately from socket handling. Standard Java executors provide concurrent call progress; virtual threads are suitable for calls waiting on I/O or owner replies, while CPU-bound work uses platform threads and resource limits appropriate to the actual implementation. A waiting call does not consume the IPC reader or JavaFX application thread. Each Operation or computational implementation remains responsible for its actual resource use and failures.

## Startup, detachment and reattachment

Use two launchers from the packaged application image (core and dashboard). On dashboard launch:

1. Read the current user's core endpoint descriptor (`core.json`) from the application's per-user data directory; attempt a versioned connection and `hello` handshake. The descriptor is not proof that a process is alive.
2. If a compatible core answers, attach to it. If a live core rejects `hello` with `INCOMPATIBLE_PROTOCOL`, report the attachment error and offer owner-confirmed recovery (using `pid` from `core.json` via `ProcessHandle.of(pid)` only after this explicit `INCOMPATIBLE_PROTOCOL` rejection, when `core.shutdown` over the incompatible protocol cannot be relied upon, followed by launching a compatible core) rather than auto-killing or launching a second core automatically.
3. If no endpoint answers and the per-user instance lock (`core.lock`) is free, start the packaged core launcher as an **independent process**, not as a frontend child whose lifetime is coupled to the window. Wait for the newly announced endpoint and connect. If the lock is held, allow the existing core to announce its endpoint; if attachment still fails, report the problem and offer ordinary owner-controlled stop/restart rather than launching another instance.
4. The core holds an exclusive Java `FileLock` on `core.lock` for its per-user instance. The lock prevents simultaneous launch attempts from creating duplicate resident cores. It binds a loopback TCP port (`127.0.0.1`), creates a fresh session identifier (`sessionId`) and connection secret (`secret`), and atomically writes `core.json` with `{ "protocolVersion": <int>, "host": "127.0.0.1", "port": <int>, "pid": <long>, "sessionId": "<string>", "secret": "<string>" }`. A launcher that loses the lock follows the same attachment path, including its error handling. On clean core exit, remove `core.json` and release `core.lock`. Do not kill a process merely because a stored PID or port differs.

Put the descriptor and lock under the current user's application data directory (Windows: `%LOCALAPPDATA%\escorIA`; other systems: their user-specific application-data location). Restrict the descriptor to that OS user with the supported filesystem permissions/ACLs. Accept connections only on a loopback address and require the current session secret in the initial handshake. Loopback binding alone does not distinguish local users. This protects access to the application's powerful local functionality; it does not restrict or sandbox owner-selected code, which runs with the owner's usual OS permissions. A mismatched protocol version or secret is rejected before executing commands.

Closing or disconnecting a frontend leaves core execution, pending interactions and retained data untouched. Reopening the dashboard attaches to the live core and queries current execution/interaction information rather than relying on events that may have been missed. An explicit owner stop action or ordinary OS process termination ends the core. Work interrupted by core termination is **not automatically resumed** after restart: only explicitly saved information and inspection logs survive. No recovery policy or persistent execution state machine is inferred.

Windows startup can initially be the installed dashboard/core launchers. Login autostart, tray controls and native notifications are optional later OS integrations, not a condition for detached execution. Maven builds the Java application; `jlink`/`jpackage` deliver the runtime and both launchers, retaining `jdk.compiler` for callable-side Routine compilation in installed builds. Package native JavaFX/runtime dependencies per target OS rather than assuming a Windows bundle runs elsewhere.

## Local TCP/JSON exchanges

The core is the TCP server; each frontend is a client. Use UTF-8 **one JSON object per newline** (NDJSON) framing with a maximum line frame of `4,194,304` bytes (`4 MiB`), independent request handling, and a serialized writer per connection. Validate message shape, supported protocol version, and payload size; reject malformed requests without terminating the core. Large files and Java runtime objects do not travel over IPC by default.

There are three message envelopes:

- `request`: `{"kind":"request","id":"<string>","method":"<string>","params":{...}}`, where `id` is unique on that connection.
- `response`: `{"kind":"response","id":"<string>","ok":true,"result":{...}}` or `{"kind":"response","id":"<string>","ok":false,"error":{"code":"<string>","message":"<string>","fieldPath":"<string|null>"}}`. It returns the matching request ID, even if processing finishes out of order.
- `event`: `{"kind":"event","name":"<string>","data":{...}}` for an advisory notification while a frontend is attached. Events are strictly advisory; reconnect always hydrates authoritative state via `operation.list`, `execution.list`, `interaction.pending`, `routine.list`, and `resources.status`.

For example, invocation returns an execution identifier and resolved concrete operation identifier **before** the call completes:

```json
{"kind":"request","id":"r1","method":"operation.invoke","params":{"operationId":"example","arguments":{"input":"value"}}}
{"kind":"response","id":"r1","ok":true,"result":{"executionId":"s1-0001","resolvedOperationId":"example"}}
```

Request IDs correlate individual IPC round trips. Execution IDs are globally unique across core sessions (e.g., `<sessionId>-<seq>` or UUID) and identify a top-level invocation independently of its initiating connection; call IDs and parent-call IDs identify actual nested Operation calls; interaction IDs identify owner questions. Every execution summary and call observation also carries `sessionId`. These identifiers are not interchangeable. A new core session has its own `sessionId`; no in-memory IDs are promised to remain live after core restart.

### Session, lifecycle, configuration and operational-file methods

| Method | Params | Result & behavior |
|---|---|---|
| `hello` | `{"protocolVersion": <int>, "secret": "<string>"}` | Establishes an authorized session before any other method. Returns `{"sessionId", "protocolVersion", "startedAt"}` (ISO-8601). Rejects version mismatch with `INCOMPATIBLE_PROTOCOL` and secret mismatch with `UNAUTHORIZED`. |
| `core.status` | `{}` | Returns `{"sessionId", "protocolVersion", "startedAt", "appDataDir", "logDirectory", "currentLogBytes", "ipcInspectionMaxPayloadBytes", "ipcInspectionMaxImagePixels", "activeExecutions", "pendingInteractions", "reloadPending", "jvm": {"heapUsedBytes", "heapCommittedBytes", "heapMaxBytes", "nonHeapUsedBytes", "availableProcessors"}}`. |
| `core.shutdown` | `{"confirmInterruptActive": <boolean, default false>}` | If `activeExecutions > 0 \|\| pendingInteractions > 0` and `confirmInterruptActive == false`, rejects with `ACTIVE_WORK_PRESENT`. On confirmed shutdown, stops owned external children (`llama-server`), closes native handles (E5), deletes `core.json`, releases `core.lock`, replies `{"stopping": true}`, and exits cleanly. |
| `core.reload` | `{"reloadRoutines": <boolean>, "reloadConfig": <boolean>}` | Reloads *only previously activated* (`activated == true`) Routines (`routines/<id>/active/`) into a fresh child `URLClassLoader` (never activating unactivated drafts) and/or reloads configuration sections (`DEFERRED_BUSY` when an implementation is actively executing or holding a permit). Returns `{"routines": [{"routineId", "activated", "activationStatus", "diagnostics"}], "config": {"applied": [...], "deferredBusy": [...], "restartRequired": [...]}}`. |
| `preferences.get` | `{}` | Returns `{"families": [{"familyInterface", "simpleName", "preferredOperationId", "resolutionStatus", "implementations": [{"operationId", "kind", "availability"}]}]}`. |
| `preferences.set` | `{"familyInterface": "<FQCN>", "preferredOperationId": <string\|null>}` | Rejects raw generics (`getTypeParameters().length > 0`) and incompatible `operationId`s (`VALIDATION_ERROR`). Atomically updates `preferences.json`, emits `config.changed` (`sections: ["preferences"]`), and returns `{"saved": true, "resolutionStatus", "resolvedTargetId"}`. |
| `config.get` | `{"section": <string\|null>}` | Returns a map of `section -> {"stored", "active", "configured", "pendingReload", "restartRequired"}` for the requested section or all 12 sections (`"choose.ranked.lexical"`, `"choose.ranked.e5"`, `"classify.examples.nearest"`, `"classify.examples.nb"`, `"arithmetic.bigdecimal"`, `"match.weighted"`, `"allocate.feasible.search"`, `"encoder.e5"`, `"generator.qwen"`, `"recognition.ocr.tesseract"`, `"recognition.speech.vosk"`, `"logging"`). `"logging"` exposes read-only `logDirectory` and fixed Stage 1 IPC inspection bounds (`ipcInspectionMaxPayloadBytes = 4194304`, `ipcInspectionMaxImageBytes = 524288`, `ipcInspectionMaxImagePixels = 1024`). |
| `config.update` | `{"section": "<string>", "values": {...}, "applyMode": "VALIDATE_ONLY" \| "SAVE_AND_RELOAD" \| "SAVE_ONLY"}` | Validates all fields against section constraints before any atomic write, emits `config.changed` when saved/applied, and returns `{"saved": <boolean>, "activationStatus": "APPLIED_IMMEDIATELY" \| "APPLIED_ON_RELOAD" \| "DEFERRED_BUSY" \| "RESTART_REQUIRED", "validationErrors": [{"fieldPath", "message"}]}`. |
| `resources.status` | `{}` | Returns `{"core": <core.status>, "optionalImplementations": [{"operationId", "familyInterface", "availability": <6-state Availability>, "runtimeState": "UNLOADED" \| "LOADED_IDLE" \| "ACTIVE_BUSY" \| "PROCESS_RUNNING" \| "UNAVAILABLE", "details": {...}}]}`. OS hardware, disk, screen, and process queries remain on-demand `operation.invoke` calls (`computer.system.observe`, `computer.processes.list`). |
| `appdata.apps.get` | `{}` | Reads `%LOCALAPPDATA%\escorIA\computer-applications.json` (or OS app-data equivalent). Returns `{"entries": [{"id", "name", "executable", "arguments", "workingDirectory"}], "incompleteEntries": [{"index", "reason", "raw"}], "fileExists": <boolean>}`. |
| `appdata.apps.save` | `{"entries": [...]}` | Validates unique nonblank `id`/`name`, absolute existing regular `executable`, literal `arguments`, optional existing `workingDirectory`; atomically writes `computer-applications.json`; returns `{"saved": true, "entryCount": <int>}`. |
| `appdata.stopwords.list` | `{}` | Lists available BCP 47 language tags under `%LOCALAPPDATA%\escorIA\stopwords\`: `{"languages": [<string>...]}`. |
| `appdata.stopwords.get` | `{"languageTag": "<BCP 47>"}` | Returns `{"languageTag": "<BCP 47>", "words": [<string>...]}`. |
| `appdata.stopwords.save` | `{"languageTag": "<BCP 47>", "words": [<string>...]}` | Validates BCP 47 tag and UTF-8 nonblank lines; atomically writes `stopwords/<languageTag>.txt` (or deletes the file if `words` is empty); returns `{"saved": true, "deleted": <boolean>, "wordCount": <int>}`. |

### Discovery and invocation methods

- **`operation.list`** (`params: {"includeUnavailable": <boolean, default false>}`):
  - When `includeUnavailable` is `false`, returns only currently invocable built-ins and active Routines. When `true`, also includes unavailable optional built-ins (`availability.invocable = false`), **never** uncompiled or failed Routines (those appear only in `routine.list`).
  - Result: `{"operations": [OperationDescriptor...], "families": [FamilySummary...]}`:
    - **`OperationDescriptor`:** `operationId` (`string`), `kind` (`"BUILTIN" | "ROUTINE"`), `displayName` (`string`), `description` (`string`), `domain` (`"files-documents" | "computer-interaction" | "semantic-selection" | "text-transformation" | "learning-structural" | "recognition" | "routines"`), `familyInterface` (`FQCN|null`), `familySimpleName` (`string|null`), `isPreferredForFamily` (`boolean`), `availability` (`{"status", "invocable", "reason", "supportedLanguages"}`), `hasSideEffects` (`boolean`), `warnings` (`string[]`), `inputType` (`TypeDescriptor`), `outputType` (`TypeDescriptor`), `directInputMode` (`"SAME_AS_INPUT" | "EXPLICIT_DIRECT" | "NO_INPUT" | "UNSUPPORTED"`), `directInputType` (`TypeDescriptor|null`), `directInputDefaults` (`JSON object|null`).
    - **Unified 6-state `availability.status`** (shared identically across `operation.list` and `resources.status`): `"AVAILABLE" | "DISABLED" | "UNCONFIGURED" | "MISSING_ARTIFACT" | "INVALID_CONFIG" | "UNSUPPORTED_OS"`.
    - **`FamilySummary`:** `familyInterface` (`FQCN`), `simpleName` (`string`), `description` (`string`), `inputType` (`TypeDescriptor`), `outputType` (`TypeDescriptor`), `preferredOperationId` (`string|null`), `resolutionStatus` (`"RESOLVED_PREFERENCE" | "SOLE_AVAILABLE" | "AMBIGUOUS_NO_PREFERENCE" | "PREFERRED_UNAVAILABLE" | "NO_AVAILABLE_IMPLEMENTATIONS"`), `resolvedTargetId` (`string|null`), `implementations` (`[{"operationId", "kind": "BUILTIN" | "ROUTINE", "available", "unavailableReason"}]`).
    - **`TypeDescriptor` (recursive):** `kind` (`"NO_INPUT" | "RECORD" | "LIST" | "MAP" | "OPTIONAL" | "ENUM" | "STRING" | "PATH" | "URI" | "BIG_DECIMAL_STRING" | "INSTANT" | "DURATION" | "BOOLEAN" | "INT" | "LONG" | "DOUBLE" | "FLOAT_ARRAY" | "BYTES_BASE64" | "RASTER" | "OPAQUE"`), `javaType` (full generic signature string, e.g., `"java.util.List<escoria.operations.semantic.PreparedCandidate<escoria.operations.semantic.DenseText>>"`), `nullable` (`boolean`), `nonBlank` (`boolean`), `min` (`number|null`), `max` (`number|null`), `multiline` (`boolean`), `pathRole` (`"OPEN_FILE" | "SAVE_FILE" | "DIRECTORY" | null`), `components` (for `RECORD`: `[{"name", "type": TypeDescriptor, "nullable"}]`), `elementType` (for `LIST`/`OPTIONAL`), `keyType`/`valueType` (for `MAP`), `enumConstants` (`string[]` for `ENUM`).
- **`callable.types`** (`params: {}`):
  - Returns `{"types": [TypeDescriptor...], "families": [FamilySummary...]}` exposing the closed set of public reifiable callable-API types (`NoInput`, `String`, `Path`, `URI`, `byte[]`, `BufferedImage`, and all public Operation records/enums) alongside concrete family contracts for Routine authoring.
- **`operation.invoke`**:
  - Params: `{"operationId": "<string>", "arguments": {"input": <JSON>}}` **or** `{"familyInterface": "<FQCN>", "usePreferred": true, "arguments": {"input": <JSON>}}`. Supplying both or neither returns `INVALID_REQUEST`.
  - Result (returned immediately before completion): `{"executionId": "<string>", "resolvedOperationId": "<string>"}`.
  - Pre-invocation errors (`ok: false`): `{"code": "<string>", "message": "<string>", "fieldPath": <string|null>}` (e.g., `"arguments.input.maxPixels"`). Standard error codes include `INVALID_REQUEST`, `VALIDATION_ERROR`, `UNKNOWN_OPERATION`, `UNAVAILABLE_OPERATION`, `AMBIGUOUS_FAMILY_PREFERENCE`, `PREFERRED_UNAVAILABLE`, `UNSUPPORTED_DIRECT_INPUT`.

The callable design determines Java argument/result types, reference resolution, Routine metadata and compiler diagnostics. For `operation.invoke`, `arguments` has one field, `input`, containing the selected Operation's JSON-compatible input representation. The core resolves the registered Operation **before** converting that value to its declared Java input type. JSON-native scalars and record fields can be converted directly; other exposed types need an explicit Operation-specific conversion. Invalid or unsupported inputs return request errors without starting execution. The wire carries JSON-compatible values needed by a frontend; the core converts those values according to the relevant callable contract. Nested Java calls use ordinary in-process Java values, not JSON or a universal serialized argument type. A frontend cannot instantiate an arbitrary owner class by accepting an untrusted type name from JSON. If a particular value cannot be represented for direct UI invocation, report that limit (`UNSUPPORTED_DIRECT_INPUT`) rather than silently coercing it. The caller's returned value is separate from any effects or data it may retain internally.

### Routine lifecycle methods

All Routine lifecycle methods share the 5-state `RoutineActivationStatus`: `"DRAFT_NEVER_ACTIVATED" | "ACTIVE_MATCHES_SAVED" | "ACTIVE_DIFFERS_FROM_SAVED" | "INVALID_NO_ACTIVE" | "INVALID_PRIOR_ACTIVE_RETAINED"`. See [CALLABLES-TECHNICAL.md](CALLABLES-TECHNICAL.md) for the 10-field `RoutineDiagnostic` schema, generator invariants (`escoria.routines.generated`, `bodyIndentWidth = 0`), and the `routines/<id>/active/` startup activation manifest.

| Method | Params | Result & behavior |
|---|---|---|
| `routine.list` | `{}` | Returns `{"routines": [{"routineId", "displayName", "description", "inputType", "outputType", "familyInterface", "activationStatus", "hasActiveCallable", "savedMatchesActive", "errorCount", "updatedAt"}]}`. |
| `routine.get` | `{"routineId": "<string>"}` | Returns `{"routineId", "displayName", "description", "inputType", "outputType", "familyInterface", "executeBody", "savedDigest", "activationStatus", "hasActiveCallable", "savedMatchesActive", "activeCallable", "generatedSourcePreview", "diagnostics"}`, where `activeCallable` is `null` or `{"operationId", "activeDigest", "activeClassName", "activatedAt", "inputType", "outputType", "familyInterface", "directInputMode"}` and `generatedSourcePreview` is `{"source", "packageName", "className", "bodyStartLine", "bodyEndLine", "bodyIndentWidth", "bodyStartCharOffset"}`. |
| `routine.save` | `{"routineId": <string\|null>, "requestedSlug": <string\|null>, "displayName": "<string>", "description": "<string>", "inputType": "<FQCN>", "outputType": "<FQCN>", "familyInterface": <FQCN\|null>, "executeBody": "<verbatim>", "compileCheck": <boolean, default true>}` | On creation (`routineId: null`), validates optional `requestedSlug` against `[a-z0-9-]+` and assigns/returns authoritative unique `routineId` (`routine.<slug>` or `routine.<n>`). Signature/type errors (unknown types, raw generics, non-reifiable types, family mismatch) fail with `INVALID_SIGNATURE`; `executeBody` compile errors succeed as a source save (`ok: true`) with `diagnostics` without altering any active callable. Returns `{"routineId", "savedDigest", "activationStatus", "hasActiveCallable", "savedMatchesActive", "activeCallable", "generatedSourcePreview", "diagnostics"}`. |
| `routine.activate` | `{"routineId": "<string>", "expectedSavedDigest": <string\|null>}` | Compiles saved source with `jdk.compiler`, loads via fresh child `URLClassLoader(parent = appClassLoader)`, updates `routines/<id>/active/`, atomically registers under `routineId`, and emits `operation.list.changed`. Invalid compile/load retains any prior working callable (`INVALID_PRIOR_ACTIVE_RETAINED`) and returns `activated: false` with diagnostics. Returns `{"routineId", "activated", "activationStatus", "hasActiveCallable", "savedMatchesActive", "activeCallable", "diagnostics"}`. |
| `routine.deactivate` | `{"routineId": "<string>"}` | Unregisters active callable from live registry and `operation.list`, marks `activation.json` `activated: false`, preserves saved `definition.json` and `execute.body` as `DRAFT_NEVER_ACTIVATED`, and emits `operation.list.changed`. In-flight calls finish cleanly. Returns `{"routineId", "deactivated": true, "activationStatus"}`. |
| `routine.delete` | `{"routineId": "<string>"}` | Deactivates if active (in-flight calls finish cleanly), deletes `routines/<id>/`, and emits `operation.list.changed`. Returns `{"routineId", "deleted": true}`. |

### Execution inspection, export and interaction methods

- **`execution.list`**:
  - Params: `{"sessionScope": "CURRENT" | "ALL", "statuses": ["RUNNING", ...]|null, "rootOperationId": <string|null>, "includeUnbound": <boolean, default true>, "limit": <int, default 100>, "cursor": <string|null>}`.
  - Result: `{"currentSessionId": "<string>", "executions": [ExecutionSummary...], "nextCursor": <string|null>, "hasMore": <boolean>}`.
  - `ExecutionSummary`: `{"sessionId", "executionId", "rootOperationId", "rootImplementationId", "displayName", "unboundThreadBucket", "status", "startedAt", "endedAt", "elapsedNanos", "observedCallCount", "effectCount", "pendingInteractionIds", "failureSummary"}`.
  - `status` enum: `"RUNNING" | "WAITING_OWNER" | "COMPLETED" | "FAILED" | "INTERRUPTED"`. `INTERRUPTED` applies strictly to prior-session JUL log entries lacking a root exit record. Calls executed on owner-spawned `new Thread(...)` without propagated execution context appear under `<unbound-thread>` (`unboundThreadBucket: true` in `ExecutionSummary`; independent top-level `CallObservation` nodes with `parentCallId: null`, `unboundThread: true`, and `threadName`).
- **`execution.inspect`**:
  - Params: `{"executionId": "<string>", "sessionId": <string|null>, "offset": <int, default 0>, "limit": <int, default 200>, "callId": <string|null>}` (`sessionId` defaults to the execution's actual/current session).
  - Result: `{"execution": ExecutionSummary, "observations": [CallObservation...], "totalCalls": <int>, "offset": <int>, "hasMore": <boolean>}`.
  - `CallObservation`: `{"sessionId", "executionId", "callId", "parentCallId", "operationId", "familyInterface", "implementationId", "resolutionKind" ("DIRECT" | "FAMILY_REQUIRE" | "FAMILY_PREFERRED" | "STANDALONE_REQUIRE" | "UNREGISTERED"), "threadName", "unboundThread", "entryInput" (ObservedValue), "exitOutcome": {"state": "IN_PROGRESS" | "RETURNED" | "THROWN", "output" (ObservedValue|null), "exceptionClass", "message", "causeSummary"}, "startedAt", "endedAt", "elapsedNanos", "effects": [{"timestamp", "description"}], "logs": [{"timestamp", "level", "loggerName", "message"}]}`.
  - **Unified `ObservedValue` schema:** `{"javaType": "<string>", "valueKind": "JSON_NATIVE" | "TEXT" | "BYTES" | "RASTER" | "COLLECTION" | "OPAQUE", "representation": "EXACT" | "TRUNCATED_TEXT" | "TRUNCATED_BYTES" | "PARTIAL_IMAGE_PREVIEW" | "BOUNDED_COLLECTION" | "TEXTUAL_SUMMARY", "partial": <boolean>, "value": <JSON value, bounded slice/Base64 PNG, or null>, "metadata": {"omittedReason", "imageType", "actualWidth", "actualHeight", "previewWidth", "previewHeight", "actualLength", "shownLength", "actualCount", "shownCount"}}`, preserving the invariant `partial == (representation != "EXACT")`.
- **`execution.exportResult`**:
  - Params: `{"sessionId": <string|null>, "executionId": "<string>", "callId": <string|null>, "destinationPath": "<absolute path>", "collision": "FAIL_IF_EXISTS" | "REPLACE"}`.
  - Result: `{"path", "bytesWritten", "format": "JSON" | "PNG"}`.
  - Exports the full un-truncated in-memory core result while retained in the live session; fails with `RESULT_NOT_RETAINED_IN_FULL` if evicted or from a prior session (never writes a truncated preview).
- **`interaction.pending`**:
  - Params: `{}`.
  - Result: `{"interactions": [{"interactionId", "sessionId", "executionId", "callId", "rootOperationId", "prompt", "answerType", "requestedAt"}]}`.
- **`interaction.reply`**:
  - Params: `{"interactionId": "<string>", "answer": <JSON>}`.
  - Result: `{"interactionId": "<string>", "accepted": true}`.

### Advisory events

All five events are strictly advisory; missed events never prevent state recovery on reconnect:

1. `execution.changed`: `{"sessionId", "executionId", "status", "observedCallCount", "effectCount", "updatedAt"}`
2. `interaction.requested`: `{"sessionId", "interactionId", "executionId", "callId", "rootOperationId", "prompt", "answerType", "requestedAt"}`
3. `interaction.resolved`: `{"sessionId", "interactionId", "executionId", "resolution": "ANSWERED" | "INTERRUPTED"}`
4. `operation.list.changed`: `{"sessionId", "reason", "affectedOperationIds"}`
5. `config.changed`: `{"sessionId", "sections", "reloadPending"}`

A client reads/writes sockets on non-JavaFX threads and sends UI changes through `Platform.runLater` (or equivalent JavaFX task completion). Long-running invocation, Routine compilation and inspection do not block the JavaFX event thread. A disconnected client may retry attachment; the core must not cancel work because an IPC writer fails.

## Replies to the originating call

When the built-in owner-input Operation needs an owner answer, the core creates an interaction ID associated with that **specific currently waiting call** and keeps its pending question and completion handle in memory. It notifies attached frontends via `interaction.requested` and exposes the request through `interaction.pending`. If no frontend is attached, the question stays pending until a client reconnects (or an available native interaction channel presents it). A dashboard can present the question and submit `interaction.reply`.

The core looks up the interaction ID, validates the response against the requesting functionality's expected interaction contract, and completes that call's pending `CompletableFuture` (or equivalent Java completion handle), emitting `interaction.resolved`. The callable code receives the answer as the result of its owner-interaction Operation. Another execution can proceed throughout. If several clients display the same question, only the first valid reply completes it; later replies receive an already-resolved error. A disconnected frontend cannot accidentally deliver an answer to a new or unrelated execution.

Pending interactions belong to the live core process. Restarting the core does not fabricate an answer or reattach a new execution to an old waiting call. `interaction.pending` supplies `prompt` and `answerType` (`"java.lang.String"` for Stage 1 `owner.ask` / `owner.choose`) with its existing IDs; `interaction.reply` takes `interactionId` and `answer` as its parameters. The core's `requestOwner(prompt, answerType)` bridge is supplied to the built-in owner-input Operation, not to the shared callable bindings. Routines call the Operation itself (`owner.ask` / `owner.choose`) through its normal observed `call` boundary. Its text prompt is presentation data; `interaction.reply` carries a JSON-compatible response that the core converts and validates against `answerType` before completing the waiting call. Empty string `""` is a valid `String` answer; an invalid reply (e.g., `null` or non-string for `String`) returns a validation error and leaves the pending question and its `CompletableFuture` untouched. This document owns delivery and correlation, not the Operation's question or interpretation of the answer. No universal approval step, timeout or retry policy is imposed on unrelated Operations.

## Retained information and OS integration

An Operation can explicitly save data to an ordinary file and another execution can read it later, and `execution.exportResult` can write a live session's still-retained un-truncated result (JSON or lossless PNG) to an owner-chosen `Path`. Application-owned settings (`preferences.json`, per-implementation configuration files, `computer-applications.json`, `stopwords/<languageTag>.txt`), saved Routine source (`routines/<id>/`) and logs reside under the user's application data; owner-selected files may remain wherever the owner chooses. Use `java.nio.file` and an appropriate producer/consumer format, with atomic file replacement where needed for application-managed writes. Add SQLite through JDBC **only** when concrete structured shared data requires transactions or queries. No universal retained-result schema, automatic inter-execution association, semantic store or mandatory database is introduced. Routine-source representation belongs to the callable design.

Common code uses Java's portable facilities for files, time, processes and networking. A built-in Operation may call a Windows-specific API through JNA when the particular function requires it, or use an ordinary system program. Such code remains inside the relevant implementation, with a platform-appropriate equivalent where the same functional behavior can be supported elsewhere. An Operation with genuinely Windows-only meaning can simply be unavailable on other OSs. Do not make Windows paths, Win32 types, notifications or installation assumptions part of core execution/IPC contracts. Stage 1 verifies these integrations on Windows; other OS behavior must be tested rather than inferred from JVM portability.

## Execution inspection

Actual Operation calls are observed **in the resident core**, including calls made inside Routines; observing only top-level IPC invocations would miss nested work. The callable invocation path must supply call-boundary notifications, not arbitrary inspection or instrumentation of the owner's Java statements. For each observed call, record:

- Core session ID, top-level execution ID, call ID and parent call ID where nested (or `<unbound-thread>` with `parentCallId: null` for owner-spawned threads without propagated context); Operation identity and implementation identity where relevant.
- Actual arguments at call entry, returned result or thrown failure at exit, and start/end time or elapsed duration (`System.nanoTime()`).
- Effects **explicitly reported by the Operation** and additional logs deliberately emitted by a Routine; never inferred side effects.

Use `java.util.logging` with structured, locally retained records (a JSON-lines formatter writing `observations.jsonl`). The dashboard's inspection view queries `execution.list` and paginated `execution.inspect` from the core. File-backed records remain inspectable after the frontend detaches or the core restarts (with prior-session executions lacking a root exit record classified as `INTERRUPTED`), while in-memory execution and pending-interaction handles do not. A frontend reconnect retrieves the current listing and logs instead of depending on delivery of past socket events.

In-process Java values remain unclipped at the callable boundary. Over IPC (`execution.inspect`) and in persisted inspection records, `ObservedValue` preserves JSON-native values with their Java types and enforces fixed, non-bypassable Stage 1 payload bounds:

- Max NDJSON IPC line frame: `4,194,304` bytes (`4 MiB`)
- Max inline `String` per `ObservedValue`: `32,768` UTF-16 chars (`TRUNCATED_TEXT`)
- Max inline `byte[]` per `ObservedValue`: `65,536` bytes (`TRUNCATED_BYTES`)
- Max inline collection (`List` / `Map` / `float[]`) elements per `ObservedValue`: `200` (`BOUNDED_COLLECTION`)
- Max inline PNG for `BufferedImage` / `PageImage.image`: `524,288` bytes (`512 KiB`) lossless; if exceeded, downscale the longest edge to `<= 1024 px` PNG within `512 KiB` (`PARTIAL_IMAGE_PREVIEW`, `partial: true`), or emit `TEXTUAL_SUMMARY` (`value: null`) if still over budget.

Any non-`EXACT` `ObservedValue` carries `partial: true` and explicit `metadata` (`omittedReason`, dimensions, or actual vs. shown counts/lengths), never presenting a bounded or textual preview as a reconstructed object graph. These locally stored logs can contain owner data and therefore use the same per-user OS access protections as other application data (`AclFileAttributeView` on Windows, `0600` on POSIX). This is not a semantic effects analyzer, telemetry service or audit system.

## Implementation seams and verification

Integration with `CALLABLES-TECHNICAL.md` must match: Operation identities/descriptors and invocation argument conversion; Routine source/compilation requests; observation of direct and nested Java calls; and the Java owner-interaction request/result contract. This application design does **not** prescribe Operation class signatures, optional family interfaces or class-loading mechanics.

Stage 1 implementation should demonstrate the following on a packaged Windows build:

1. Open the dashboard, start or attach to one resident core, run a built-in OS Operation, close the dashboard during a running Routine, and reconnect to the **same** core to inspect the result.
2. Start a Routine that calls the owner-input Operation, detach and reattach the dashboard, reply to its interaction ID, and verify the answer reaches that nested Operation and its Routine caller while a second call completes independently.
3. Save information explicitly during one run, use it from a separate run, and inspect actual direct/nested inputs, outputs, duration and reported effects.
4. Save/edit/reopen a Java Routine through the dashboard and invoke its loaded definition after any needed reload/restart, using the compiler included with the installer.
5. Stop and restart the core: confirm saved data and logs remain, a stale descriptor with no live core permits startup, and interrupted in-memory execution/pending questions are **not** falsely resumed. Attempt attachment to a live incompatible core: verify a clear error and owner-controlled stop/restart without another core launch.

These are required verification scenarios, **not completed tests**. Windows UI behavior, packaged JavaFX/native dependencies, memory/CPU cost and cross-platform OS integrations remain subject to implementation testing and measurement.
