# Stage 1 application technical architecture

This design realizes [APPLICATION.md](APPLICATION.md) using Java 25, JavaFX, ordinary Java concurrency, local IPC, files and logging. Windows is the first delivery platform. [CALLABLES-TECHNICAL.md](CALLABLES-TECHNICAL.md) owns the Java callable API, lookup, compilation and call boundary; the [Operation designs](operations/README.md) own functional inputs, results and settings.

## Processes and lifetime

The resident core and JavaFX dashboard are independent JVM processes. The core constructs and registers built-ins, loads saved Routines, executes calls and owns pending questions, settings and call observations. The dashboard discovers, invokes, edits, configures and inspects through the core. A later companion can use the same local exchanges. Zero or several frontends may be connected; closing a frontend does not cancel execution.

Use a separate executor for execution from the IPC readers/writers. A top-level invocation is submitted to the core and acknowledged with an execution ID before completion. Ordinary synchronous nested Java calls stay in that invocation. Virtual threads are appropriate for blocking I/O and owner replies; CPU work and native library threading follow the needs of the particular implementation. Do not occupy the IPC reader or the JavaFX application thread with a call. Marshal frontend updates onto the JavaFX application thread. A broken connection ends its message exchange, not the work it started.

### Local endpoint and startup

Use ordinary JDK TCP sockets bound to loopback. The core listens on a port assigned by the OS and publishes the port in `core.json` in the user's application data directory (Windows: `%LOCALAPPDATA%\escorIA`).

- On dashboard launch, read the port and attempt connection. If the core responds, attach. Otherwise launch the packaged core launcher and retry attachment while it starts. Report an actual startup or connection failure.
- The core takes an exclusive Java file lock on `core.lock` before initializing. A second launcher that cannot obtain the lock exits; the dashboard attaches to the existing core. The core loads built-ins and saved Routines, binds its endpoint and replaces the descriptor. On clean stop, close the socket, remove the descriptor and release the lock. A stale descriptor does not prevent a new core from starting.
- Reattachment requests current state and recorded work. Explicit owner stop or ordinary OS termination ends current calls and pending questions; saved source, settings, information and inspection records survive. There is no automatic resumption.

The [PR #19 IPC proof](https://github.com/DidacLL/escorIA/pull/19#issuecomment-7241719962) exercised separate Java processes, TCP message correlation, detachment and independent waiting on Windows and WSL. The installed application still needs verification.

## Local messages

Use UTF-8 JSON, one object per newline. Use ordinary JSON handling for these messages and their inputs. Each client has a reader and serialized writer; the core handles requests independently and returns a matching response even when completion order differs. Invalid requests receive an informative error; an unreadable connection can be closed. Use ordinary stream/file I/O where useful.

```json
{"kind":"request","id":"r1","method":"operation.invoke","params":{"operationId":"example","arguments":{"input":"value"}}}
{"kind":"response","id":"r1","ok":true,"result":{"executionId":"e1"}}
{"kind":"event","name":"execution.changed","data":{"executionId":"e1"}}
```

A failed request returns `{kind,id,ok:false,error:{message}}`. Request IDs are local to the connection; execution IDs identify work independent of the client. Generate execution, call and interaction IDs with UUIDs to distinguish records across starts without a session-based addressing scheme. Parent call IDs describe actual nested calls.

| Method / event | Exchange |
|---|---|
| `operation.list` | Available registrations: ID, readable name/description, declared Java input/output classes, optional family, and availability. Include the current compatible family preferences for discovery, not a second selection policy. |
| `operation.invoke` | Concrete `operationId` or family target, optional explicit implementation for a family, and `arguments.input`. Return the execution ID after successful argument acquisition. Core owns reference resolution. |
| `routine.list`, `routine.get`, `routine.save` | List saved definitions including uninstalled ones; read or save ID, display name, declaration and verbatim body. List and read include installed status and diagnostics from the last core startup. Save persists the definition and returns its ID, allocated on first save. |
| `execution.list`, `execution.inspect` | List current and recorded roots with identity, state and times. Inspect a selected execution by ID: nested calls, input/output observations, failures, effects and measurements. |
| `interaction.pending`, `interaction.reply` | Pending interaction ID, originating execution/call IDs and prompt; reply supplies interaction ID and answer. |
| `settings.get`, `settings.save` | Read or replace the named settings group, including configured applications and family preferences. Return actual saved/effective values, validation problems and whether restart is needed. |
| `core.stop` | Acknowledge the owner's deliberate stop, then end the core; frontend can start it again. |
| `execution.changed`, `interaction.requested` | Notify attached frontends of changed work or questions; refresh the relevant state. |

Discovery and replies are independent of frontend presentation. Invocation uses the same lookup as a Java Routine, including a saved preference or explicit override. Return lookup or input acquisition errors before entering the callable. Once an invocation starts, inspect its actual outcome by execution ID. An observer or frontend failure must not change its Java result.

### Direct invocation

Resolve the registered callable, construct its declared input and call it. Use ordinary input conversion and any acquisition needed by the actual Operation contract. Built-ins and installed Routines use the same invocation mechanism. The dashboard presents the inputs and outcomes of that functionality.

Argument acquisition runs off the IPC reader and UI thread. In-process constituent calls pass Java values directly.

## Saved source, settings and retained information

Keep one UTF-8 JSON file per saved Routine with its stable ID, display name, declaration and raw body string. JSON escaping does not change the body delivered to the compiler. Saving writes the definition without changing the running instance. At core startup compile and load saved Routines with the bundled compiler. Present compiler diagnostics from startup, including body-relative source positions where available. Invalid source remains editable and other valid definitions still load. Restart the core to apply an edit.

Application-managed settings are ordinary editable files. Store family preferences by family and chosen callable ID; the core's lookup uses the saved choice on the next resolution. Preserve a choice whose implementation is unavailable so the owner can change it. Configured applications use the existing file and owning implementation. Operation/engine settings use the fields, validation, defaults and activation behaviour established in the relevant [domain designs](operations/README.md). Read and save through the owning core code; immediate settings take effect on subsequent uses, and startup-loaded settings apply after core restart. The dashboard displays actual saved and effective values when they differ and actual validation errors. It may keep its own presentation preferences (e.g. pinned actions) in a simple local file. No application-level revision or concurrent-edit protocol.

Use `java.nio.file` and ordinary atomic replacement where needed for application-managed writes. Operations and Routines can explicitly save and read their own information in suitable formats and locations, including owner-selected files; the dashboard can inspect/edit that information or open it in ordinary OS tools. Use SQLite through JDBC only for concrete data that warrants it. There is no compulsory retained-result representation or implicit relationship between separate executions.

## Owner replies

The existing `owner.ask` Operation receives a private core dependency `requestOwner(prompt, String.class)`. It creates an interaction ID associated with the originating call, stores the prompt and a pending `CompletableFuture<String>` in memory, and notifies connected frontends. It waits for the future on the execution thread, not an IPC or UI thread. A question remains pending while no frontend is connected.

A frontend obtains outstanding questions through `interaction.pending`; `interaction.reply` sends the interaction ID and a string, including an empty reply. A non-string reply does not complete the future. The first valid reply completes exactly that future, removes the question and returns the answer to the waiting Java call. Later replies to an already-resolved or unknown ID report that fact. Unrelated execution continues. `owner.choose` composes `owner.ask` normally and interprets its answer as defined by its own contract. Native interaction channels can later use the same delivery path.

## Actual call inspection

Use the common final `call` boundary from [CALLABLES-TECHNICAL.md](CALLABLES-TECHNICAL.md#invocation-and-inspection). Log the Operation, execution and parent-call relationships, actual input, result or exception, elapsed time and reported effects. Measure the execution of the callable body with `System.nanoTime()`, not its own log formatting or frontend input acquisition. An enclosing Routine's elapsed time includes the time actually spent making constituent calls. Deliberate Routine logs can supply additional information.

Use `java.util.logging` and ordinary log files. The dashboard presents current and recorded calls, with representations suited to understanding their actual inputs and outcomes. Inspection is independent of direct invocation and does not change the Java argument or result. Ordinary log records remain available after restart. An unfinished record from an ended process is not running work. Retaining information for subsequent computation remains the responsibility of the functionality that uses it.

## Installation and verification

Maven builds the ordinary Java code, keeping the shared callable API available on the compiler classpath and OS/computation dependencies inside the implementations that need them. Package the core and JavaFX dashboard launchers with `jlink`/`jpackage`, including `jdk.compiler` and all required JavaFX/JDK/native modules and libraries. Build platform-specific packages. The core uses ordinary Java file, process, time and other OS APIs, plus focused native integration where needed. Windows-specific types do not define common callable or IPC contracts.

Required implementation checks:

1. On installed Windows, start/attach to one resident core; verify loopback attachment, stale descriptor handling after termination, deliberate stop/restart and multiple frontend attachment. Run real OS functionality and close the dashboard during a Routine; reconnect to the same core and inspect the completed result.
2. Run an owner-question Routine, detach/reconnect, send a valid reply to the originating call, reject a duplicate/invalid reply and demonstrate independent progress during the wait.
3. Save and reopen a Routine body, restart the core to compile and load it using the installed compiler, and invoke it directly from the dashboard and from another Routine. Verify an invalid saved body remains editable with compiler diagnostics.
4. Save/read retained information across calls; configure applications, family preference and an actual startup-loaded setting, then verify the effective behaviour. Stop/restart and inspect earlier work without resuming interrupted calls.
5. Inspect nested input/output values, timings, thrown failures and effects. Verify that the dashboard displays the actual values and outcomes of representative direct and nested calls, including after reattachment.

Relevant evidence remains the [isolated PR #19 proofs](https://github.com/DidacLL/escorIA/pull/19#issuecomment-7241719962). These do not establish combined installed Windows behaviour or actual application resource cost. The checks above remain required, not completed production tests.
