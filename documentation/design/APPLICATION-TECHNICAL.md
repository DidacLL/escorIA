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
3. If no endpoint answers and the per-user instance lock is free, start the packaged core launcher as an **independent process**, not as a frontend child whose lifetime is coupled to the window. Wait for the newly announced endpoint and connect. If the lock is held, wait for the existing core to announce its endpoint, allowing for startup compilation. If attachment still fails, report the problem and offer ordinary owner-controlled stop/restart rather than launching another instance.
4. The core holds an exclusive Java file lock for its per-user instance. The lock prevents simultaneous launch attempts from creating duplicate resident cores. After taking the lock, remove any old descriptor; load the saved Routines and catalogue, bind a loopback TCP port, create a fresh session identifier and connection secret, and atomically write the new descriptor (protocol version, loopback address, port, session identifier and secret). A launcher that loses the lock follows the same attachment path, including its error handling. On clean exit remove this session’s `core.json` while holding `core.lock`, then release the file lock. Keep the lock file at its stable path; its existence alone says nothing about ownership. Do not kill a process merely because a stored PID or port differs.

Put the descriptor and lock under the current user's application data directory (Windows: `%LOCALAPPDATA%\escorIA`; other systems: their user-specific application-data location). Restrict the descriptor to that OS user with the supported filesystem permissions/ACLs. Accept connections only on a loopback address and require the current session secret in the initial handshake. Loopback binding alone does not distinguish local users. This protects access to the application's powerful local functionality; it does not restrict or sandbox owner-selected code, which runs with the owner's usual OS permissions. A mismatched protocol version or secret is rejected before executing commands.

Closing or disconnecting a frontend leaves core execution, pending interactions and retained data untouched. Reopening the dashboard attaches to the live core and queries current execution/interaction information rather than relying on events that may have been missed. An explicit owner stop action or ordinary OS process termination ends the core. Work interrupted by core termination is **not automatically resumed** after restart: only explicitly saved information and inspection logs survive. No recovery policy or persistent execution state machine is inferred.

Windows startup can initially be the installed dashboard/core launchers. Login autostart, tray controls and native notifications are optional later OS integrations, not a condition for detached execution. Maven builds the Java application; `jlink`/`jpackage` deliver the runtime and both launchers, retaining `jdk.compiler` for callable-side Routine compilation in installed builds. Package native JavaFX/runtime dependencies per target OS rather than assuming a Windows bundle runs elsewhere.

## Implementation modules and dependencies

Build the application as ordinary Maven JARs with the two launchers. The public Java classes are shared with compiled Routines. Keep the six implementation domains as core packages. These are build outputs, not independently deployed services or a classpath-isolation scheme.

| Maven output | Owns | Dependencies and consumers |
|---|---|---|
| `callable-api` | `OperationCall`, `Operation`, `Routine`, lookup/bindings interfaces, the concrete family interfaces and the public domain request/result types | Depends on the JDK, including desktop image types. The core implements the bindings. Compiled Routines import this same API. Its signatures use Java and public domain types; current computation libraries are implementation details. |
| `local-protocol` | The small set of shared request, response and notification shapes below, UTF-8 framing and ordinary JSON reading/writing | Used by core and dashboard. Use Jackson 2.19.4 (databind, datatype-jdk8 and datatype-jsr310, with matching Jackson core/annotations) for the actual JSON values, records, optional values and time types. Domain values crossing this boundary use the documented JSON for the selected action or recorded observation. Core-side domain code acquires files, constructs Java inputs and validates them. |
| `core` | Core launcher, instance lock, endpoint, dispatch, execution and pending-reply state, logging, Routine source/compiler/loader and shipped Operation implementations | Depends on the API, protocol and the libraries of the selected repertoire. Its startup code constructs the shared runtime bindings, registers built-ins, supplies the private reply bridge to `owner.ask` and loads valid owner Routines. It serves clients after the catalogue is ready. |
| `dashboard` | JavaFX launcher, core client and the components in [Dashboard §7](DASHBOARD.md#7-frontend-components-and-core-exchanges) | Depends on the protocol and JavaFX. Ship the callable reference with the dashboard for authoring help. It uses IPC for live registrations, execution, settings and source. Presentation and core have no build dependency on each other. |

Within the core, keep public types in the API artifact and implementation classes in their respective domain packages. The six [Operation specifications](operations/README.md) identify which code owns each setting, resource and direct input. Construct the shared E5 encoder once for its callers and the shared Qwen adapter once for its five Operations. Acquire expensive resources on use. The lexical tokenizer shared by semantic selection and learning and the image reader shared by image acquisition and direct OCR are ordinary implementation dependencies. A Routine needing a different composition calls registered Operations through `OperationLookup`.

**Example through the modules.** Home sends a family target and the owner's query and candidates through the protocol. The core resolves `ChooseText` using the same lookup and preferences a Java Routine uses. For `choose.ranked.lexical`, the core builds the `SelectionRequest` and starts the built-in Routine. If exact alias logic leaves the choice for ranking, its Java body calls `rank.lexical` with the original candidates. The common `call` boundary records both entries, their parent relationship and their actual exits. The outer Routine applies its configured policy to the returned ranking. Home follows the accepted execution address and presents the selected candidate or absence. Playground can reopen those same records. Changing the rank viewer affects neither call. [Chooser semantics](operations/semantic-selection.md)

## Windows build and installation

1. Build the application JARs and resolve the Java dependencies on the target platform. Keep the public API available as a JAR on disk. Package the resolved libraries and notices with the image. The [repertoire dependency list](operations/README.md#dependencies-runtime-packaging-and-evidence-boundaries) owns versions, exclusions and per-adapter native requirements. In particular, use the single JNA version and PDFBox dependency set across the core.
2. Use `jlink` with Java 25 and Windows x64 OpenJFX 25.0.5.1 JMODs matching the JavaFX compile version (the SDK version exercised in the dashboard proof). Include `javafx.controls` and its dependencies alongside the listed JDK modules, including `jdk.compiler` for owner source, `jdk.management` for system observation and `jdk.localedata` for the supported locales. Package Vosk's four x64 DLLs together under the application image at app/native/vosk; the speech implementation loads them as described in [recognition](operations/recognition.md). DJL uses its ordinary writable per-user native cache offline; Tess4J and ONNX Runtime use their ordinary writable native extraction locations. Installed binaries are not modified by these libraries. Assets such as traineddata, speech models, E5 weights and the optional generator executable/GGUF are located through the owning settings.
3. Give `jpackage` the linked image via `--runtime-image`. Use the dashboard as the main launcher and `--add-launcher` with the core main JAR/class for the resident process. Stage the four application JARs and resolved library JARs together in the jpackage input directory and use the normal shared application classpath. The launchers select different main classes; source-level Maven dependencies establish the module boundaries. Start the sibling core launcher by its installed path. The Routine compiler uses that same core classpath and the core's linked modules; its class loader is described in [callable design](CALLABLES-TECHNICAL.md#compilation-loading-and-edits). Use `--add-modules=javafx.controls --enable-native-access=javafx.graphics` for the dashboard, and `--enable-native-access=ALL-UNNAMED -Dai.djl.offline=true` for the core. Both are ordinary Windows application launchers.
4. Use a per-user Windows installer (`--win-per-user-install --install-dir Programs\escorIA`) to keep the application image apart from `%LOCALAPPDATA%\escorIA` (settings, Routine sources, generated classes, descriptor/lock and inspection records). Owner-selected information can live elsewhere. A fresh installation must start and expose the base repertoire before optional assets are configured. Verify the image first and exercise the resulting installer on a clean Windows account without a developer JDK, Maven cache or model downloads. [Installed checks](READINESS.md#installed-windows-acceptance). The two-launcher layout and clean-host native loading are concrete design choices; the earlier isolated proofs did not test this combined image. Substantiate the packaging and native-loading choices through the [remaining feasibility witness](READINESS.md#remaining-design-feasibility) before accepting the SDD. [JDK 25 packaging reference](https://docs.oracle.com/en/java/javase/25/docs/specs/man/jpackage.html).

## Local TCP/JSON exchanges

The core is the TCP server; each frontend is a client. Use UTF-8 one JSON object per newline, ordinary JSON parsing, independent request handling and a serialized writer per connection. Validate messages and reject malformed input. Transport and storage should accommodate the actual information the application needs; use ordinary file access or fetch detail separately for large data where useful. Keep expensive work away from the socket and JavaFX event threads.

Requests are `{kind:"request",id,method,params}`; replies are `{kind:"response",id,ok:true,result}` or `{kind:"response",id,ok:false,error:{code,message,details?}}`. IDs correlate outstanding requests on one connection. An advisory event is `{kind:"event",name,data}`. `hello {protocolVersion,sessionSecret}` returns `{protocolVersion,sessionId}`; reject incompatible versions or invalid secrets before accepting commands. An attached connection belongs to one session. On reconnect discard old connection updates and read current state. A missing reply does not undo an accepted action; inspect its outcome before repeating it.

### Discovery and direct invocation

`operation.list {}` returns `{operations,families}`. Each operation descriptor provides `operationId,name,description,inputType,outputType,family,available,unavailableReason,directInput`, with null for absent family, reason or unsupported direct input. Loaded Routines appear like built-ins. A supported direct input can provide a short description and example of the accepted JSON value; the Java type is not itself the wire representation. The domain specifications describe concrete fields and conversions. Each family entry gives `family,inputType,outputType,preferredId,resolvedId,reason,eligibleIds` using the same resolver as Java lookup. Include known unavailable registrations and families so the owner can understand what is missing.

`operation.invoke` accepts either `{operationId,arguments:{input}}` or `{family,implementationId?,arguments:{input}}`. The core resolves the intended target using [the callable selection rules](CALLABLES-TECHNICAL.md#registration-references-and-selection), checks any explicit override for compatibility, converts the direct input using that registration and starts the execution. Family invocations use the family's supported direct input meaning; if the resolved member cannot accept direct input, report that rather than choosing an unrelated implementation. For example:

~~~json
{"kind":"request","id":"r1","method":"operation.invoke","params":{"family":"ChooseText","arguments":{"input":{"query":"editor","candidates":[{"id":"a","text":"My editor","aliases":["editor"]}]}}}}
{"kind":"response","id":"r1","ok":true,"result":{"sessionId":"s1","executionId":"e1","operationId":"choose.alias"}}
~~~

The example assumes `choose.alias` is preferred or the sole eligible member. Unknown target, incompatible choice, unavailable member, unresolved family (`SELECTION_REQUIRED` with eligible IDs), unsupported direct input and invalid input are request errors (`UNKNOWN_TARGET`, `INCOMPATIBLE`, `UNAVAILABLE`, `DIRECT_UNSUPPORTED`, `INVALID_INPUT` as applicable). Include a useful explanation. No execution starts for a rejected input. A failure during an actual call belongs to that execution; an ordinary empty result is not failure.

### Routine source and activation

| Method | Parameters | Result |
|---|---|---|
| `routine.list` | `{}` | `{routines:[summary,…]}` for saved definitions, including unloaded drafts. |
| `routine.get` | `{routineId}` | Summary, declaration, exact saved body and applicable diagnostics. |
| `routine.save` | `{displayName,declaration,body,routineId?}` | Save source; allocate stable ID on creation; return summary. |
| `routine.check` | `{routineId}` | Compiler diagnostics for the saved body, without changing the loaded definition. |

The declaration specifies an existing family or standalone Java input/output types. The list summary contains `routineId,displayName,declaration,loaded,matchesSaved`; get/check also return the relevant compiler/load diagnostics. The dashboard reads those when a saved definition is selected. Diagnostic messages identify the source checked and body-relative UTF-16 range where available. Report filesystem or declaration errors; invalid Java source can still be saved. If the owner changes a file outside the editor, make its current contents accessible on reopen. Deliberate restart activates successfully compiled and loaded source as described in the [callable design](CALLABLES-TECHNICAL.md#compilation-loading-and-edits). An older loaded class remains callable until restart. A failed startup compilation or load leaves the saved source available with its error. Refresh saved and available lists on attachment.

### Settings and preferences

Each Operation or shared adapter owns its ordinary settings file, defaults and validation. The owner can edit the relevant values from Configuration; `settings.get {page}` returns `{page,saved,effective,requiresRestart,problems}` as applicable, and `settings.save {page,value}` writes the page using the owning code and returns the same information. A page is an identifier for the concrete settings being edited. The core dispatches to the same reader/writer and validation used by its implementation. Invalid submitted values return `INVALID_SETTINGS` with useful problems; malformed external files remain accessible for correction. Show saved changes awaiting restart where appropriate.

| Setting | Owner and effect |
|---|---|
| `computer-applications` | [Computer interaction](operations/computer-interaction.md#application-discovery-and-launch); reread on discovery/launch. |
| `family-preferences` | Core's map from family to selected implementation ID. Set or clear an available compatible choice; preserve saved preferences until changed. Applies to subsequent resolutions. |
| `choose.ranked.lexical`, `choose.ranked.e5`, `encoder.e5` | [Semantic selection](operations/semantic-selection.md); owning policy and encoder settings. |
| `generator.qwen`, `summary.stopwords` | [Text transformation](operations/text-transformation.md); shared generator and extractive-summary settings. |
| `classify.examples.nearest`, `classify.examples.nb`, `decimal-limits`, `matching-limits`, `allocation-limits` | [Learning and structural computation](operations/learning-structural.md); owning policy and resource settings. |
| `recognition.ocr.tesseract`, `recognition.speech.vosk` | [Recognition](operations/recognition.md); local recognition assets and resource settings. |

Concrete fields, defaults, validation and activation timing are defined by the respective owners, not repeated in the protocol. Use ordinary file replacement where appropriate; when an editor detects changed contents since opening, let the owner reload or deliberately save their edits. Retained user files and dashboard pins have their own ordinary storage.

### Deliberate shutdown

`core.stop {}` on an authenticated connection requests shutdown of its own session and returns `{sessionId,stopping:true}`. The core serializes the transition to stopping with execution admission, rejects new work with `STOPPING`, and flushes the acknowledgement before closing sockets when the connection is writable. A failed acknowledgement cannot block shutdown indefinitely. End waits, interrupt running work, close owned model processes/resources, flush recorded observations where possible and remove the session descriptor while holding the instance lock, then release the lock. Ordinary OS termination remains available if the core cannot respond or trusted code will not stop. A restart launches a new core only after the prior instance releases the lock; attach to the newly published session, not the stopped session. Closing a frontend never requests shutdown.

## Replies to the originating call

Only `owner.ask` receives the core's `requestOwner(prompt, String.class)` bridge. Bind a fresh interaction ID to the actual waiting call and its completion handle before notifying clients. `interaction.requested` carries `{sessionId,executionId,callId,interactionId}`. `interaction.pending {}` returns `{interactions:[{sessionId,executionId,callId,interactionId,operationId,prompt,answerType},…]}`; `answerType` is `String` for Stage 1. Reattach and query even when no event arrived. The prompt preserves ordering, duplicates and newlines supplied by the Operation.

`interaction.reply {sessionId,interactionId,answer}` must match the current session and an open question. Check the JSON string type, including the valid empty string, before atomically completing exactly one handle. Return `{accepted:true,interactionId}`; an invalid type leaves it pending (`INVALID_ANSWER`), and a second valid answer or a stale session returns `STALE_INTERACTION`. Notify attached clients of the execution change after acceptance. An answer delivered before a disconnect stays delivered. A waiting virtual thread releases its call scope normally when it resumes or fails; socket handling and unrelated executions continue. Restart ends pending interactions. No earlier ID can answer a new question.

`owner.choose` is a built-in Routine. It formats the ordered choices, calls `owner.ask`, then maps the returned string to a zero-based selected index or no selection according to the [owner Operation](operations/computer-interaction.md#owner-answer-and-choice). The transport neither interprets choices nor repeats questions.

## Retained information and OS integration

An Operation can explicitly save data to an ordinary file and another execution can read it later. Application-owned settings, saved Routine source and logs reside under the user's application data; owner-selected files may remain wherever the owner chooses. Use `java.nio.file` and an appropriate producer/consumer format, with atomic file replacement where needed for application-managed writes. Producers and consumers use the ordinary formats appropriate to their functionality. Routine-source representation belongs to the callable design.

Common code uses Java's portable facilities for files, time, processes and networking. A built-in Operation may call a Windows-specific API through JNA when the particular function requires it, or use an ordinary system program. Such code remains inside the relevant implementation, with a platform-appropriate equivalent where the same functional behavior can be supported elsewhere. An Operation with genuinely Windows-only meaning can simply be unavailable on other OSs. Do not make Windows paths, Win32 types, notifications or installation assumptions part of core execution/IPC contracts. Stage 1 verifies these integrations on Windows; other OS behavior must be tested rather than inferred from JVM portability.

## Execution inspection

At the final Java call boundary record the actual input at entry and output or thrown failure at exit, elapsed time, implementation ID, reported effects and deliberate logs. Use ordinary local `java.util.logging` records, associated with session, execution, call and immediate parent IDs. Snapshot the observed value before later mutation. Store an input/output representation suitable for inspection: JSON for ordinary values, a focused representation for other types (e.g. the actual recorded raster for OCR). Identify a partial/textual or unavailable representation honestly. Preserve the context needed to interpret results, such as original text and candidate IDs. A recorded path does not establish historical file contents.

The core serves live information and retained records through simple queries:

| Method | Parameters and result |
|---|---|
| `execution.list` | `{scope}` (`current` or `recorded`); `{items}` with `sessionId,executionId,operationId,name,startedAt,status,endedAt`. |
| `execution.inspect` | `{sessionId,executionId}` returns `{summary,calls}` with observed call headers. Adding `callId` returns `{call}` with that call's actual input, output/failure, effects and logs. |
| `execution.changed` event | `{sessionId,executionId}` indicates that the client should refresh relevant information. |

Call headers identify `callId,parentCallId,operationId,startedAt,elapsedNanos,outcome`; call details add `input,output,failure,effects,logs` as applicable. A recorded value includes `javaType,value` and, when incomplete or textual, a label and reason. If capture failed, record that instead of a value. The actual recorded values need not be direct-invocation arguments. Current execution status distinguishes `running`, `waiting`, `returned` and `failed`; an earlier session without a recorded exit shows `noRecordedEnd`. Use the actual recorded identities rather than today's catalogue. Read summaries and detail on demand and use straightforward filtering, virtualized display or incremental loading where actual record volume warrants it. The logs are the observation record; they are independent of data retained explicitly by Routines for later use.

The measured call duration is inclusive wall time for the observed Java call. Direct argument acquisition/conversion and frontend waiting can add time outside that interval. When evaluating practical latency or advance preparation, identify what each measurement includes. Use ordinary timings, including additional measurements supplied by the actual functionality if needed.

## Implementation seams and verification

The [IPC and compilation proofs](https://github.com/DidacLL/escorIA/pull/19#issuecomment-7241719962), [Windows Operation fixtures](../../.agents/worker/operation-design/windows-proof/REPORT.md) and [dashboard mechanism checks](../../.agents/orchestrator/dashboard-design/proofs/README.md) establish isolated mechanisms, not production behavior. The [readiness checks](READINESS.md) govern installed verification. In particular, exercise direct and nested calls, shared family resolution, saving/checking/activating Routines, settings and owner replies, retained information, detach/reconnect, historical inspection and actual resource use on Windows.

These are verification obligations, **not completed tests**. Windows UI behavior, packaged JavaFX/native dependencies, memory/CPU cost and cross-platform OS integrations remain subject to implementation testing and measurement.
