# Stage 1 application technical architecture

This design realizes [APPLICATION.md](APPLICATION.md) using Java 25, JavaFX, ordinary Java concurrency, local IPC, files and logging. Windows is the first delivery platform. [CALLABLES-TECHNICAL.md](CALLABLES-TECHNICAL.md) owns the Java callable API, lookup, compilation and call boundary; the [Operation designs](operations/README.md) own functional inputs, results and settings.

## Processes and lifetime

The resident core and JavaFX dashboard are independent JVM processes. The core constructs and registers built-ins, loads saved Routines, executes calls and owns pending questions, settings and call observations. The dashboard discovers, invokes, edits, configures and inspects through the core. A later companion can use the same local exchanges. Zero or several frontends may be connected; closing a frontend does not cancel execution.

Use a separate executor for execution from the IPC readers/writers. A top-level invocation is submitted to the core and acknowledged with an execution ID before completion. Ordinary synchronous nested Java calls stay in that invocation. Keep blocking socket I/O on ordinary platform threads where the Windows transport regression demonstrated the need. Virtual threads are appropriate for execution waiting and owner replies; CPU work and native library threading follow the needs of the particular implementation. Do not occupy the IPC reader or the JavaFX application thread with a call. Marshal frontend updates onto the JavaFX application thread. A broken connection ends its message exchange, not the work it started.

### Local endpoint and startup

Use ordinary JDK TCP sockets bound to loopback. The core listens on a port assigned by the OS and publishes the port in `core.json` in the user's application data directory (Windows: `%LOCALAPPDATA%\escorIA`).

- On dashboard launch, read the port and attempt connection. If the core responds, attach. Otherwise launch the packaged core launcher and retry attachment while it starts. Report an actual startup or connection failure.
- The core takes an exclusive Java file lock on `core.lock` before initializing. A second launcher that cannot obtain the lock exits; the dashboard attaches to the existing core. The core loads built-ins and saved Routines, binds its endpoint and replaces the descriptor. On clean stop, close the socket, remove the descriptor and release the lock. A stale descriptor does not prevent a new core from starting.
- Reattachment requests current state and recorded work. Explicit owner stop or ordinary OS termination ends current calls and pending questions; saved source, settings, information and inspection records survive. There is no automatic resumption.

The [PR #19 IPC proof](https://github.com/DidacLL/escorIA/pull/19#issuecomment-7241719962) exercised separate Java processes, TCP message correlation, detachment and independent waiting on Windows and WSL. The installed application still needs verification.

## Implementation modules

Use three ordinary Maven JARs: core (including the small Java callable model, family/value types, implementations, compilation/loading, execution and observations), local-protocol (shared TCP/JSON message handling) and dashboard (JavaFX presentation). There is no separate callable-api or plugin runtime requirement; compiled Routines use the actual core and library classpath. Core and frontend remain independent processes. Organize code into focused Java packages and inject actual dependencies where needed. Do not create a class, interface or module just to represent an ordinary method or intermediate computation.

The core registers the selected exposed instances in a simple catalogue with the information necessary for lookup and direct invocation. Only actual implementation settings are managed, with ordinary files. The frontend depends on the local protocol rather than implementation classes.

## Local messages

Use UTF-8 JSON, one object per newline. Use ordinary JSON handling for these messages and their inputs. Each client has a reader and serialized writer; the core handles requests independently and returns a matching response even when completion order differs. Invalid requests receive an informative error; an unreadable connection can be closed. Use ordinary stream/file I/O where useful.

```json
{"kind":"request","id":"r1","method":"operation.invoke","params":{"operationId":"example","arguments":{"input":"value"}}}
{"kind":"response","id":"r1","ok":true,"result":{"executionId":"e1"}}
{"kind":"event","name":"execution.changed","data":{"executionId":"e1"}}
```

A failed request returns `{kind,id,ok:false,error:{message}}`. Request IDs are local to the connection; execution IDs identify work independent of the client. Generate execution, call and interaction IDs with UUIDs to distinguish records across starts without a session-based addressing scheme. Parent call IDs describe actual nested calls.

| Method / event | Parameters and result |
|---|---|
| `operation.list` | No parameters; `operations` with `operationId,name,description,inputType,outputType,family,available` and reason when unavailable. `families` gives the public family name, applicable signature, compatible available IDs and saved preference. Families remain discoverable even if no member is currently available. |
| `operation.invoke` | `{operationId,arguments:{input}}` or `{family,implementationId?,arguments:{input}}`. Return `{executionId}` after successful argument acquisition. Core owns reference resolution. |
| `routine.list`, `routine.get`, `routine.save` | List saved definitions with `routineId,displayName,declaration,loaded` and startup diagnostics; get by `routineId` includes the saved body. Save takes `{routineId?,displayName,declaration,body}` and returns the ID, allocated on first save. |
| `execution.list`, `execution.inspect` | List current and recorded executions with `executionId,operationId,name,startedAt,state,endedAt` (where applicable); distinguish running, waiting for an answer, returned, failed and no recorded end. Inspect by `executionId` returns the execution and its calls, including actual input, result/failure, timings, effects and deliberate logs. |
| `interaction.pending`, `interaction.reply` | List `interactionId,executionId,callId,operationId,prompt` for unanswered questions. Reply with `{interactionId,answer}`; acknowledge acceptance or return an informative error. |
| `settings.get`, `settings.save` | Read or save actual application/resource configuration by its name where core access is needed. Ordinary file access is sufficient otherwise. Return the actual value or ordinary error; indicate restart when needed. No generic settings registry or mandatory per-Operation group. |
| `core.stop` | No parameters; acknowledge the deliberate stop and end the core, closing owned resources. |
| `execution.changed`, `interaction.requested` | Notifications identify the changed execution or pending question; refresh relevant state. |

The dashboard connection uses `CoreClient.attach` or `CoreClient.attachOrLaunch` on a background thread. Its `disconnected()` completion also reports idle disconnects. The packaged sibling launches `escoria.core.CoreMain`, which uses the shared `CoreEndpoint.applicationData()` directory by default.

The core returns these payload fields:

- `operation.list` includes `operations` and `families` arrays. Family names are fully qualified interface names. A family row has `availableIds` and nullable `preferredId`. Unavailable registrations expose `reason`.
- `execution.list` returns `{executions:[...]}`. `execution.inspect` returns `{execution,calls}`. States are `running`, `waitingForAnswer`, `returned`, `failed` and `noRecordedEnd`. Calls appear in entry order with nullable `parentCallId`, recorded `inputType` and `outputType` where present, `input`, and the applicable `result` or `exception:{type,message,stackTrace}`. Completed calls have `elapsedNanos`. Each call includes explicit log messages, including any effects its code reports. An observation problem appears in `execution.observationProblems` when available. Ordinary values use readable representations; actual rasters can be referenced by their saved image path.
- `interaction.pending` returns `{interactions:[...]}`. `interaction.requested` carries a pending row and `execution.changed` carries the `executionId` for refresh.
- `routine.list` returns `{routines:[...]}`. A Routine declaration is `{family}` or `{inputType,outputType}`. `routine.get` also returns the exact `body` and, when the declaration resolves, `wrapper:{prefix,suffix}`. `loaded` and `diagnostics` refer to the current core startup. `restartRequired` indicates a new or changed saved definition. A diagnostic includes `kind` and `message`. When located within the body it also includes one-based `line` and compiler `column`, with a zero-based UTF-16 `offset` for editor selection.
- `familyPreferences` is an ordinary JSON object keyed by fully qualified family name, with callable IDs or null, stored in `family-preferences.json`. Explicit selection bypasses the saved preference for that call. Resource configuration follows the actual implementation; do not require a separate validation or activation framework.

Discovery and replies are independent of frontend presentation. Invocation uses the same lookup as a Java Routine, including a saved preference or explicit override. Return lookup or input acquisition errors before entering the callable. Once an invocation starts, inspect its actual outcome by execution ID. An observer or frontend failure must not change its Java result.

### Direct invocation

Resolve the registered callable and construct its actual declared Java input using ordinary Jackson conversion and focused conversion for the real input (such as a selected image file). Invoke the installed Java object. Ordinary code and library calls inside a Routine do not use direct-input conversion. No special schema or per-method wrapper is required; ordinary Java declarations are sufficient. A relative Path is a normal Java value.

Argument acquisition runs off the IPC reader and UI thread. In-process constituent calls pass Java values directly.

## Saved source, settings and retained information

Keep one UTF-8 JSON file per saved Routine with its stable ID, display name, declaration and raw body string. JSON escaping does not change the body delivered to the compiler. Saving writes the definition without changing the running instance. At core startup compile and load saved Routines with the bundled compiler. Present compiler diagnostics from startup, including body-relative source positions where available. Invalid source remains editable and other valid definitions still load. Restart the core to apply an edit.

Application-managed settings are ordinary editable files. Keep family preferences as chosen callable IDs. Each actual resource implementation owns only the settings it needs. No mandatory settings workflow for every Operation or retained information type. Show actual settings and ordinary errors; restart is sufficient when a loaded resource requires it.

Use `java.nio.file` and ordinary atomic replacement where needed for application-managed writes. Operations and Routines can explicitly save and read their own information in suitable formats and locations, including owner-selected files; the dashboard can inspect/edit that information or open it in ordinary OS tools. Use SQLite through JDBC only for concrete data that warrants it. There is no compulsory retained-result representation or implicit relationship between separate executions.

## Owner replies

The owner-input Operation receives the actual owner-interaction facility as an ordinary dependency. It creates an interaction ID associated with the originating call, stores the prompt and a pending `CompletableFuture<String>` in memory, and notifies connected frontends. It waits for the future on the execution thread, not an IPC or UI thread. A question remains pending while no frontend is connected.

A frontend obtains outstanding questions through `interaction.pending`; `interaction.reply` sends the interaction ID and a string, including an empty reply. A non-string reply does not complete the future. The first valid reply completes exactly that future, removes the question and returns the answer to the waiting Java call. Later replies to an already-resolved or unknown ID report that fact. Unrelated execution continues. Choice interpretation is ordinary code. Native interaction channels can later use the same delivery path.

## Actual call inspection

Use the common final `call` boundary from [CALLABLES-TECHNICAL.md](CALLABLES-TECHNICAL.md#invocation-and-inspection). Log the Operation, execution and parent-call relationships, actual input, result or exception, elapsed time and reported effects. Measure the execution of the callable body with `System.nanoTime()`, not its own log formatting or frontend input acquisition. An enclosing Routine's elapsed time includes the time actually spent making constituent calls. Deliberate Routine logs can supply additional information.

Use `java.util.logging` with ordinary files. Log entries and exits against `executionId,callId,parentCallId,operationId`; include start time, the executed callable's declared `inputType` and `outputType` (the same class names used for registration) and input at entry, result or exception and `elapsedNanos` at exit. Use the recorded declaration for specialized presentation when its meaning is known; older observations without a known declaration remain ordinary values. A later Routine declaration or JSON field names do not establish an earlier call's contract. This is inspection metadata, not a type-loading or provenance mechanism. Associate effect messages and deliberate Routine logs with the current call where applicable. Ordinary JSON log lines are suitable for these records. Use Jackson for scalar, record, collection and array values and render each Path with its actual Java path string. Use suitable ordinary representations for the actual values, including a PNG at the original dimensions for a BufferedImage when useful for inspection. Put the PNG reference in the log in place of that raster value. The dashboard can open such a local image for display. This is presentation of the actual value, not a reconstruction of its Java object or a direct-invocation representation.

Current execution state comes from the running core; earlier call details come from the log. `execution.list` and `execution.inspect` assemble the relevant records by execution and call IDs, including unfinished calls. An unfinished record from an ended process is not running work. Report a logging failure as such without changing the Java argument or outcome. Ordinary log records remain available after restart. Retaining information for subsequent computation remains the responsibility of the functionality that uses it.

## Installation and verification

Build the Maven outputs and resolve the [selected libraries and runtime dependencies](operations/README.md#dependencies-and-packaging) once for the target OS. Package the core, protocol and actual implementation dependencies on the classpath used by the bundled compiler and class loader.

For Windows x64, use `jlink` with Java 25 and matching OpenJFX 25.0.5.1 JMODs (the JavaFX version used in the earlier dashboard proof). Include `javafx.controls`, `jdk.compiler` and the JDK modules actually used by the application and its selected dependencies. Use `jpackage --runtime-image` with the dashboard as the main launcher and `--add-launcher` for the core, staging the three JARs and resolved libraries on the normal application classpath. Launch the sibling core by its installed path. Use the dashboard's `--add-modules=javafx.controls --enable-native-access=javafx.graphics` and the core's `--enable-native-access=ALL-UNNAMED`.

Keep the installation image separate from writable application data. Use `jpackage --type msi --win-per-user-install --install-dir escorIA-app` for the per-user Windows installer. With the tested JDK/WiX toolchain, a single install directory under `%LOCALAPPDATA%` avoids ICE64 on the extra parent directory. Settings, Routine source/generated classes and logs reside in the separate `%LOCALAPPDATA%\escorIA` data directory. Keep configured models and other local assets in the locations specified by their owners. Stage the [native libraries and notices](operations/README.md#dependencies-and-packaging) with the image and verify them from the installed launchers. Build equivalent platform-specific bundles when supporting another OS; Windows-specific code remains in the relevant implementation.

Verify the actual installed application using [READINESS](READINESS.md). The selected packaging and native facilities must be exercised in their real configuration.
