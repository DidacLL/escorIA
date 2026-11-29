# Stage 1 application technical architecture

This design implements the accepted [application model](APPLICATION.md) with the stack selected in [TECHNOLOGY.md](TECHNOLOGY.md): Java 25 on OpenJDK HotSpot, JavaFX, local TCP/JSON, standard Java concurrency, files and Java logging. Windows is the first delivery target; common application behavior remains OS-independent. The [callable technical design](CALLABLES-TECHNICAL.md) owns Java Operation, family, Routine, compilation and invocation contracts. This document owns the process boundary, messages, interaction delivery, retained-information access and inspection path.

## Processes and ownership

The installed application has two independently started JVM processes:

- **Resident core:** owns available Operations and Routines, their execution, pending owner interactions, retained application data and inspection records. It provides the local TCP endpoint. Operations and their Java objects execute here, not inside the dashboard.
- **JavaFX dashboard:** discovers and invokes functionality, edits Routine source, displays execution observations and presents owner interactions. It communicates only through IPC. Closing its window ends its connection and process, not the resident core or calls running there.

A JavaFX companion can later use the same core protocol without defining its Stage 2 presentation here. Several frontend connections may coexist; none owns the lifetime of a call. The core can also run without any connected frontend. No service manager, broker, generic workflow runtime or Windows service is necessary.

The core accepts IPC connections and dispatches execution separately from socket handling. Standard Java executors provide concurrent call progress; virtual threads are suitable for calls waiting on I/O or owner replies, while CPU-bound work uses platform threads and resource limits appropriate to the actual implementation. A waiting call does not consume the IPC reader or JavaFX application thread. Each Operation or computational implementation remains responsible for its actual resource use and failures.

## Startup, detachment and reattachment

Use two launchers from the packaged application image (core and dashboard). On dashboard launch:

1. Read the current user's core endpoint descriptor from the application's per-user data directory; attempt a versioned connection and handshake. The descriptor is not proof that a process is alive.
2. If a compatible core answers, attach to it. If a live core rejects the handshake (for example because its protocol version differs), report the attachment error and let the owner stop the existing core and restart using compatible launchers. Do not launch another core or terminate the live one automatically.
3. If no endpoint answers and the per-user instance lock is free, start the packaged core launcher as an **independent process**, not as a frontend child whose lifetime is coupled to the window. Wait for the newly announced endpoint and connect. If the lock is held, allow the existing core to announce its endpoint; if attachment still fails, report the problem and offer ordinary owner-controlled stop/restart rather than launching another instance.
4. The core holds an exclusive Java file lock for its per-user instance. The lock prevents simultaneous launch attempts from creating duplicate resident cores. It binds a loopback TCP port, creates a fresh session identifier and connection secret, and atomically writes its descriptor (protocol version, loopback address, port, session identifier and secret). A launcher that loses the lock follows the same attachment path, including its error handling. On clean core exit, remove its descriptor and release its lock. Do not kill a process merely because a stored PID or port differs.

Put the descriptor and lock under the current user's application data directory (Windows: `%LOCALAPPDATA%\escorIA`; other systems: their user-specific application-data location). Restrict the descriptor to that OS user with the supported filesystem permissions/ACLs. Accept connections only on a loopback address and require the current session secret in the initial handshake. Loopback binding alone does not distinguish local users. This protects access to the application's powerful local functionality; it does not restrict or sandbox owner-selected code, which runs with the owner's usual OS permissions. A mismatched protocol version or secret is rejected before executing commands.

Closing or disconnecting a frontend leaves core execution, pending interactions and retained data untouched. Reopening the dashboard attaches to the live core and queries current execution/interaction information rather than relying on events that may have been missed. An explicit owner stop action (`core.shutdown` over an authorized connection, acknowledging before closing the endpoint, removing its descriptor and releasing its lock) or ordinary OS process termination ends the core. Work interrupted by core termination is **not automatically resumed** after restart: only explicitly saved information and inspection logs survive. No recovery policy or persistent execution state machine is inferred.

Windows startup can initially be the installed dashboard/core launchers. Login autostart, tray controls and native notifications are optional later OS integrations, not a condition for detached execution. Maven builds the Java application; `jlink`/`jpackage` deliver the runtime and both launchers, retaining `jdk.compiler` for callable-side Routine compilation in installed builds. Package native JavaFX/runtime dependencies per target OS rather than assuming a Windows bundle runs elsewhere.

## Local TCP/JSON exchanges

The core is the TCP server; each frontend is a client. Use UTF-8 **one JSON object per newline** framing, with independent request handling and a serialized writer per connection. Validate message shape, supported protocol version and payload size; reject malformed requests without terminating the core. Large files and Java runtime objects do not travel over IPC by default.

There are three message envelopes:

- `request`: `{kind, id, method, params}`, where `id` is unique on that connection.
- `response`: `{kind, id, ok, result}` or `{kind, id, ok:false, error:{code,message}}`. It returns the matching request ID, even if processing finishes out of order.
- `event`: `{kind, name, data}` for a notification while a frontend is attached. Events are advisory; authoritative information can be queried again after reconnect.

For example, invocation returns an execution identifier **before** the call completes:

```json
{"kind":"request","id":"r1","method":"operation.invoke","params":{"operationId":"example","arguments":{"input":"value"}}}
{"kind":"response","id":"r1","ok":true,"result":{"executionId":"e1"}}
```

Request IDs correlate individual IPC round trips. Execution IDs identify a top-level invocation independently of its initiating connection; call IDs and parent-call IDs identify actual nested Operation calls. Interaction IDs identify owner questions. These identifiers are not interchangeable. A new core session has its own session ID; no in-memory IDs are promised to remain live after core restart.

| Method / event | Data crossing IPC | Core behavior |
|---|---|---|
| `hello` | Protocol version and session secret; reply includes core session ID | Establish an authorized connection before other methods |
| `operation.list` | No arguments; available Operation descriptors (stable ID, built-in/Routine kind, optional display name/description, declared Java input/output types, optional concrete family interface, and whether direct JSON input conversion is supported) | Supply client discovery without imposing family membership or UI widget schemas on Operations |
| `operation.invoke` | Registered Operation identifier and `arguments.input`; reply includes execution ID | Resolve the registered callable and begin the call in the core; its completion does not depend on the socket |
| `routine.list`, `routine.get`, `routine.save`, `routine.reload` | `list` returns saved Routine declarations and active-definition status (including unloaded or invalid definitions); `get` returns saved source/declaration, active-definition identity/status, whether it matches saved source, and mapped compiler diagnostics; `save` persists source/declaration and returns the assigned ID and active-definition status (with diagnostics if compilation was attempted); `reload` compiles and loads saved source when in-process reload is used | Persist editable source independently of compilation/loading; only a successfully loaded definition is callable |
| `preference.get`, `preference.set`, `config.get`, `config.save` | Family preference mappings (`family` to registered Operation ID or none) and per-component configuration (`configId` and typed JSON settings owned by the relevant implementation) | Read, validate and atomically persist core-owned preferences and implementation settings, reporting whether saved settings are active or require core restart |
| `execution.list`, `execution.inspect` | Paged `current`/`recorded` summaries with `sessionId` and `executionId`; inspection by `(sessionId, executionId)` with call-record pagination (`cursor`, `limit`) or single-call lookup (`callId`) | Include calls started by any frontend or continuing while detached, and keep all retained nested calls and values reachable across sessions |
| `interaction.pending` | No arguments; pending questions with interaction, session, execution and call IDs plus presentation data | Let a newly attached frontend display requests it missed |
| `interaction.reply` | Interaction ID and owner response; acknowledge acceptance or return an explicit stale/invalid reply error | Complete exactly the waiting originating call, not the IPC request that originally launched the execution |
| `core.shutdown` | No arguments; acknowledge before clean endpoint closure | Perform clean owner-requested core exit, removing descriptor and releasing lock |
| `execution.changed`, `interaction.requested` events | Relevant execution/interaction ID and changed presentation data | Prompt attached clients to refresh or display new work; never require event replay to reconstruct state |

For a new Routine, `routine.save` omits `routineId`; the core assigns a stable ID and returns it. Existing saves supply that ID. Saved source remains accessible through `routine.list` and `routine.get` even if it cannot be compiled; `operation.list` exposes only callable definitions. Saving does not imply activation. A frontend uses the core's supported activation path (`routine.reload` for in-process child-classloader reload, or `core.shutdown` and restart) and presents compilation diagnostics and the resulting active-definition status. If compilation is attempted during save or reload, compilation failure returns diagnostics rather than an IPC transport error.

The callable design determines Java argument/result types, reference resolution, Routine metadata and compiler diagnostics. For `operation.invoke`, `arguments` has one field, `input`, containing the selected Operation's JSON-compatible input representation (family choice resolves via `preferred(...)` in Java or by selecting a compatible registered `operationId`). Discovery exposes its stable ID, declared Java input/output types and whether direct invocation is supported. The core resolves the registered Operation **before** converting that value to its declared Java input type. JSON-native scalars, public `record` compositions and explicit standard conversions defined by the Operation contracts (`NoInput`, `Path`, `URI`, `Charset`, `BigDecimal`, `Instant`, `Duration`, `byte[]`, enums, `Optional`/primitive optionals, `List`, `Map`, preserving `null` versus omitted optional keys, empty strings and empty collections) apply uniformly to built-ins and standalone Routines; other Java input types report `directInputSupported: false` while remaining callable in-process. Invalid or unsupported inputs return request errors without starting execution. Nested Java calls use ordinary in-process Java values, not JSON or a universal serialized argument type. A frontend cannot instantiate an arbitrary owner class by accepting an untrusted type name from JSON. If a particular value cannot be represented for direct invocation, report that limit rather than silently coercing it. The caller's returned value is separate from any effects or data it may retain internally.

A client reads/writes sockets on non-JavaFX threads and sends UI changes through `Platform.runLater` (or equivalent JavaFX task completion). Long-running invocation, Routine compilation and inspection do not block the JavaFX event thread. A disconnected client may retry attachment; the core must not cancel work because an IPC writer fails.

## Replies to the originating call

When the built-in owner-input Operation needs an owner answer, the core creates an interaction ID associated with that **specific currently waiting call** and keeps its pending question and completion handle in memory. It notifies attached frontends and exposes the request through `interaction.pending`. If no frontend is attached, the question stays pending until a client reconnects (or an available native interaction channel presents it). A dashboard can present the question and submit `interaction.reply`.

The core looks up the interaction ID, validates the response against the requesting functionality's expected interaction contract, and completes that call's pending `CompletableFuture` (or equivalent Java completion handle). The callable code receives the answer as the result of its owner-interaction Operation. Another execution can proceed throughout. If several clients display the same question, only the first valid reply completes it; later replies receive an already-resolved error. A disconnected frontend cannot accidentally deliver an answer to a new or unrelated execution.

Pending interactions belong to the live core process. Restarting the core does not fabricate an answer or reattach a new execution to an old waiting call. `interaction.pending` supplies `prompt` and `answerType` with its existing IDs; `interaction.reply` takes `interactionId` and `answer` as its parameters. The core's `requestOwner(prompt, answerType)` bridge is supplied to the built-in owner-input Operation, not to the shared callable bindings. Routines call the Operation itself. Its text prompt is presentation data; `interaction.reply` carries a JSON-compatible response that the core converts and validates against `answerType` before completing the waiting call. An invalid reply leaves the question pending. This document owns delivery and correlation, not the Operation's question or interpretation of the answer. No universal approval step, timeout or retry policy is imposed on unrelated Operations.

## Retained information and OS integration

An Operation can explicitly save data to an ordinary file and another execution can read it later. Application-owned settings, saved Routine source and logs reside under the user's application data; owner-selected files may remain wherever the owner chooses. Use `java.nio.file` and an appropriate producer/consumer format, with atomic file replacement where needed for application-managed writes. Add SQLite through JDBC **only** when concrete structured shared data requires transactions or queries. No universal retained-result schema, automatic inter-execution association, semantic store or mandatory database is introduced. Routine-source representation belongs to the callable design.

Common code uses Java's portable facilities for files, time, processes and networking. A built-in Operation may call a Windows-specific API through JNA when the particular function requires it, or use an ordinary system program. Such code remains inside the relevant implementation, with a platform-appropriate equivalent where the same functional behavior can be supported elsewhere. An Operation with genuinely Windows-only meaning can simply be unavailable on other OSs. Do not make Windows paths, Win32 types, notifications or installation assumptions part of core execution/IPC contracts. Stage 1 verifies these integrations on Windows; other OS behavior must be tested rather than inferred from JVM portability.

## Execution inspection

Actual Operation calls are observed **in the resident core**, including calls made inside Routines; observing only top-level IPC invocations would miss nested work. The callable invocation path must supply call-boundary notifications, not arbitrary inspection or instrumentation of the owner's Java statements. For each observed call, record:

- Core session ID, top-level execution ID, call ID and parent call ID where nested; Operation identity and implementation identity where relevant.
- Actual arguments at call entry, returned result or thrown failure at exit, and start/end time or elapsed duration.
- Effects **explicitly reported by the Operation** and additional logs deliberately emitted by a Routine; never inferred side effects.

Use `java.util.logging` with structured, locally retained records (for example a JSON-lines formatter and ordinary log files). Executions are addressed across restarts by `(sessionId, executionId)`. `execution.inspect` reads recorded observations and current execution state from the core using bounded call pagination (`cursor`, `limit`) and single-call lookup (`callId`, so values omitted from a multi-call page to respect message-size bounds remain retrievable in full). File-backed records remain inspectable after the frontend detaches or the core restarts, while in-memory execution and pending-interaction handles do not. A frontend reconnect retrieves the current listing and logs instead of depending on delivery of past socket events.

For JSON-native values, preserve the observed value and its Java type in the display record. For other Java values, record their type and a representation explicitly supplied by the callable/Operation implementation; label a partial or textual representation as such, never as a reconstructed object graph. The owner should be able to see the **actual argument/result observed at the Operation boundary**, subject to the representation that type makes available. These locally stored logs can contain owner data and therefore use the same per-user OS access protections as other application data. This is not a semantic effects analyzer, telemetry service or audit system.

## Implementation seams and verification

Integration with `CALLABLES-TECHNICAL.md` must match: Operation identities/descriptors and invocation argument conversion; Routine source/compilation requests; observation of direct and nested Java calls; and the Java owner-interaction request/result contract. This application design does **not** prescribe Operation class signatures, optional family interfaces or class-loading mechanics.

Stage 1 implementation should demonstrate the following on a packaged Windows build:

1. Open the dashboard, start or attach to one resident core, run a built-in OS Operation, close the dashboard during a running Routine, and reconnect to the **same** core to inspect the result.
2. Start a Routine that calls the owner-input Operation, detach and reattach the dashboard, reply to its interaction ID, and verify the answer reaches that nested Operation and its Routine caller while a second call completes independently.
3. Save information explicitly during one run, use it from a separate run, and inspect actual direct/nested inputs, outputs, duration and reported effects.
4. Save/edit/reopen a Java Routine through the dashboard and invoke its loaded definition after any needed reload/restart, using the compiler included with the installer.
5. Stop and restart the core: confirm saved data and logs remain, a stale descriptor with no live core permits startup, and interrupted in-memory execution/pending questions are **not** falsely resumed. Attempt attachment to a live incompatible core: verify a clear error and owner-controlled stop/restart without another core launch.

These are required verification scenarios, **not completed tests**. Windows UI behavior, packaged JavaFX/native dependencies, memory/CPU cost and cross-platform OS integrations remain subject to implementation testing and measurement.
