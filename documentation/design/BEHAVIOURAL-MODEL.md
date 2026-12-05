# Stage 1 behavioural model

Sequence and state views of the accepted [application](APPLICATION-TECHNICAL.md), [callable](CALLABLES-TECHNICAL.md), [dashboard](DASHBOARD.md) and [domain](operations/README.md) designs. Participants identify the specified responsibilities. Arrows show the calls, local messages and observed ordering of the illustrated interaction. Verify these paths against [READINESS](READINESS.md).

## 1. Launch, attach and reattach

~~~mermaid
sequenceDiagram
    actor O as Owner
    participant D as Dashboard lifecycle
    participant F as Endpoint descriptor / instance lock
    participant C as Core process / launch attempt
    participant R as Registry / compiler
    O->>D: Launch dashboard
    D->>F: Read endpoint descriptor
    D->>C: Attempt loopback connection
    alt Live core responds
        C-->>D: Connected
    else No responding core
        D-)C: Launch installed sibling core
        C->>F: Acquire exclusive file lock
        alt Lock obtained
            C->>R: Register built-ins
            C->>R: Compile and load valid saved Routines
            C->>C: Bind OS-assigned loopback port
            C->>F: Replace core.json with endpoint
        else Competing core owns lock
            C->>C: Competing launch attempt exits
        end
        D->>F: Read endpoint and retry
        alt Connected
            C-->>D: Attached
        else Startup or connection failure
            D-->>O: Report diagnostic
        end
    end
    opt Attached
        D->>C: operation.list / execution.list / interaction.pending
        C-->>D: Current state and recorded work
        D-->>O: Render available functionality and activity
    end
~~~

The core participant in the launch branch represents the new launch attempt; if that attempt exits because a core already holds the lock, the next successful attachment is to the existing resident process, not to the terminated attempt. Descriptor and lock have separate roles. A stale descriptor does not prevent startup; the lock prevents competing resident instances. Closing a frontend ends its connection, not its executions. On core.stop the core acknowledges, closes resources, removes the descriptor on clean shutdown and releases the lock. Abnormal termination can leave a stale descriptor but does not restore interrupted execution.

## 2. Direct invocation and nested Java calls

~~~mermaid
sequenceDiagram
    actor O as Owner
    participant D as Dashboard
    participant P as Core endpoint
    participant L as Registration / lookup
    participant X as Execution task
    participant R as Installed Routine
    participant WR as Routine CheckedWork callback
    participant B as RuntimeBindings / observer
    participant WA as Constituent CheckedWork callback
    participant A as Constituent Operation
    participant J as Call log
    O->>D: Choose callable and supply input
    D->>P: operation.invoke(requestId, target, arguments.input)
    P->>L: Resolve concrete ID or family selection
    alt Lookup failure
        L-->>P: Informative failure
        P-->>D: response(requestId, ok=false)
    else Compatible registration
        L-->>P: Callable and declared types
        P->>P: Acquire actual Java argument off reader
        alt Cannot construct declared Java argument
            P-->>D: response(requestId, ok=false)
        else Argument acquired
            P-)X: Submit execution with executionId and context
            P-->>D: response(requestId, ok=true, executionId)
            Note over P,X: Acknowledgement is independent of task completion
            X->>R: call(I input)
            R->>B: observe(this, input, () => execute(input))
            B->>J: Entry(executionId, rootCallId, no parent, operationId, start time, actual input)
            B->>WR: run()
            WR->>R: execute(input)
            R->>L: require(id, contract) or preferred(contract)
            L-->>R: Typed actual callable
            R->>A: call(J constituentInput)
            A->>B: observe(this, constituentInput, () => execute(constituentInput))
            B->>J: Entry(executionId, childCallId, rootCallId, constituent operationId, start time, actual constituentInput)
            B->>WA: run()
            WA->>A: execute(constituentInput)
            opt Explicit effect
                A->>B: reportEffect(description)
                B->>J: Effect for current call
            end
            alt Constituent returns
                A-->>WA: Actual result K
                WA-->>B: K
                B->>J: Exit(executionId, childCallId, rootCallId, constituent operationId, actual result K, elapsedNanos)
                B-->>A: K
                A-->>R: K
            else Constituent throws
                A-->>WA: Exception
                WA-->>B: Propagate original exception
                B->>J: Exit(executionId, childCallId, rootCallId, constituent operationId, exception, elapsedNanos)
                B-->>A: Propagate original exception
                A-->>R: Throw original exception
            end
            R->>R: Use result or handle exception in ordinary Java
            alt Routine returns
                R-->>WR: Actual result O
                WR-->>B: O
                B->>J: Exit(executionId, rootCallId, no parent, operationId, actual result O, elapsedNanos)
                B-->>R: O
                R-->>X: O
            else Routine fails
                R-->>WR: Exception
                WR-->>B: Propagate original exception
                B->>J: Exit(executionId, rootCallId, no parent, operationId, exception, elapsedNanos)
                B-->>R: Propagate original exception
                R-->>X: Throw original exception
            end
            Note over X,P: Changed state is available from the core
            P-)D: event execution.changed(executionId)
            D->>P: execution.inspect(executionId)
            P->>J: Read observations
            P-->>D: Execution and nested call records
            D-->>O: Actual values, measurements and reported effects
        end
    end
~~~

Source: [Java call boundary](CALLABLES-TECHNICAL.md#java-callable-model), [invocation and inspection](CALLABLES-TECHNICAL.md#invocation-and-inspection), [local messages and direct invocation](APPLICATION-TECHNICAL.md#local-messages). Entry and exit labels show the recorded information, not new Java methods or IPC messages. Both root and constituent calls use the same final call boundary: Operation.call supplies a CheckedWork callback to bindings.observe; the observer invokes its run() method, which executes the Operation body. The callback lifelines represent those supplied Java lambdas, not separate services or newly prescribed classes. The observer records the actual arguments and outcomes. The example shows a Routine whose body reaches a constituent call; other valid bodies can take different branches, call multiple Operations or fail before reaching that constituent. Lookup or input acquisition errors are returned before the direct call. Direct argument construction includes the wire-type checks and focused acquisition described in the owning contracts. Once the installed Java instance is called, the observer records its actual input and result or failure, including failures from the body. Execution IDs are independent of request IDs and frontend connections. Acknowledgement does not prescribe that the worker must wait for the response to be sent before starting. Events identify changed state for refresh; the diagram does not require an internal notification interface. Observation failure does not alter actual Java results. Measure execute, excluding its own log formatting and direct input acquisition, including owner wait and constituent calls; overlapping durations are not additive.

### Concurrent call scopes

The [accepted call-scope design](CALLABLES-TECHNICAL.md#invocation-and-inspection) uses ordinary thread-local scope and core-managed transfer where needed. This example distinguishes actual nesting from work merely running concurrently.

~~~mermaid
sequenceDiagram
    participant A as Root A execution thread
    participant B as Root B execution thread
    participant C as Owner-created thread without scope
    participant L as Actual call observations
    A->>L: Enter root A
    A-)C: Start ordinary thread without call scope
    par Nested calls in A
        A->>L: Enter call A1, parent A
        A->>L: Enter call A2, parent A1
        A->>L: Exit A2
        A->>L: Exit A1
        A->>L: Enter call A3, parent A
        A->>L: Exit A3
        A->>L: Exit A
    and Independently submitted execution
        B->>L: Enter root B, no parent
        B->>L: Exit B
    and Calls on owner-created thread
        C->>L: Enter separate root, no inferred parent
        C->>L: Exit separate root
    end
~~~

Call identities in the example are symbolic. Actual IDs are UUIDs. The parallel branches impose no join, wait or ordering on the owner-created thread or independently submitted work. The owner-created thread can outlive the caller. On return or failure the previous scope is restored. Calls after a core-managed thread transfer retain scope when applicable. Owner-created calls without scope are observed as their own roots, not attributed to a previous execution by inference. This requires neither instrumenting arbitrary Java nor enforcing a threading policy on owner code.

### Family selection

~~~mermaid
flowchart TD
    Start["Resolve target"] --> ID{"Concrete ID?"}
    ID -->|Yes| Specific["Find registration; check contract and availability"]
    ID -->|No| Override{"Explicit override?"}
    Override -->|Yes| Specific
    Override -->|No| Pref{"Saved family preference?"}
    Pref -->|Yes| Specific
    Pref -->|No| Members{"Compatible available members"}
    Members -->|One| Resolved["Return actual typed callable"]
    Members -->|Zero| Unavailable["Report unavailable"]
    Members -->|Several| Need["Report selection needed"]
    Specific -->|Compatible and available| Resolved
    Specific -->|Missing, incompatible or unavailable| Failure["Report lookup failure; preserve saved preference"]
~~~

The core resolves both dashboard and Java callers. A successful empty choice under ChooseText is distinct from lookup or execution failure. No implicit technique fallback follows a failed computation.

## 3. Routine source and activation

~~~mermaid
sequenceDiagram
    actor O as Owner
    participant E as RoutineEditor
    participant C as Current core
    participant N as New core
    participant S as Saved JSON definition
    participant J as Bundled compiler
    participant L as Class loader / registry
    O->>E: Select family or declare input/result classes
    O->>E: Edit raw Java execute-method body
    E->>C: routine.save(routineId?, displayName, declaration, body)
    C->>C: Allocate stable ID if new
    C->>S: Persist definition
    C-->>E: routineId
    E->>C: routine.get(routineId)
    C-->>E: Saved body, loaded status, startup diagnostics
    Note over C,L: Saving does not replace the running callable
    O->>E: Apply saved source (restart core)
    Note over E,C: Use current execution and pending-question state
    opt Active work or pending questions
        E-->>O: Warn that work ends without resumption
        O->>E: Deliberately proceed with restart
    end
    E->>C: core.stop
    C-->>E: Acknowledge deliberate stop
    C->>C: Close resources, remove descriptor, release lock and terminate
    E-)N: Launch installed sibling core
    Note over E,N: Successful new startup as in section 1
    N->>N: Acquire exclusive instance lock; initialize built-ins
    N->>S: Read saved definitions
    loop Each saved definition
        N->>N: Generate complete Java compilation unit
        N->>J: Compile against installed classpath
        alt Compilation succeeds
            J-->>N: Compiled artifact
            N->>L: Load with child URLClassLoader
            alt Class loaded and constructed with RuntimeBindings
                N->>L: Register stable ID and contract
            else Loading or construction failure
                N->>N: Preserve source; record unavailable definition
            end
        else Compilation fails
            J-->>N: Compiler diagnostics
            N->>N: Preserve source; record unavailable definition
        end
    end
    N->>N: Bind loopback endpoint and publish core.json
    E->>N: Attach using published port
    E->>N: routine.list / routine.get / operation.list
    N-->>E: Actual loaded state and diagnostics
    E-->>O: Render saved source and available callable status
~~~

Sources: [Routine authoring](CALLABLES-TECHNICAL.md#routine-authoring-and-saved-source), [compilation and loading](CALLABLES-TECHNICAL.md#compilation-loading-and-edits), [dashboard configuration](DASHBOARD.md#4-configuration-retained-information-preferences-settings-and-routines). The wrapper supplies imports, class declaration, constructor, annotation and execute signature. The child loader is parented to the application's class loader, preserving the shared API identity. The successful restart uses the startup sequence in section 1: the new core acquires the lock and loads callable definitions before binding and publishing its endpoint. The dashboard can attach only after the endpoint is available. Core startup, not the dashboard, compiles and loads code. Compiler diagnostics map to the editable body where available. Owner Java runs with existing owner permissions. Invalid source remains editable and other valid definitions still load. The core restart is the accepted Stage 1 activation mechanism.

| Event | Saved definition | Current registry |
|---|---|---|
| First save | Stable ID and body persisted | No newly installed class until startup |
| Edit saved body | Same ID, updated declaration/body | Loaded class unchanged for current core lifetime |
| Successful startup load | Source unchanged | Callable installed under stable ID |
| Unsuccessful startup load | Invalid source retained | Unavailable, diagnostic |
| Core termination | Source persists | In-memory installed instances end |

## 4. Owner interaction and concurrent execution

~~~mermaid
sequenceDiagram
    actor O as Owner
    participant D as Dashboard
    participant C as Core endpoint
    participant R as Waiting Routine
    participant A as owner.ask
    participant Q as Private owner delivery
    participant X as Independent execution
    R->>A: call(OwnerQuestion(prompt))
    A->>Q: requestOwner(prompt, String.class)
    Q->>Q: Create interactionId and pending future
    Note over Q,A: Pending future belongs to originating call
    Q-->>C: Pending interaction available
    C-)D: event interaction.requested(interactionId)
    D->>C: interaction.pending
    C-->>D: Question and originating call
    Note over A,Q: Only the execution needing an answer waits
    O->>D: Close dashboard
    D--xC: Connection closes
    X->>X: Execute unrelated callable
    X->>X: Complete and record outcome
    O->>D: Reopen dashboard
    D->>C: Attach and interaction.pending
    C-->>D: Same outstanding interaction
    O->>D: Enter answer
    D->>C: interaction.reply(interactionId, answer)
    C->>Q: Validate pending ID and string
    alt First valid reply
        Q->>Q: Complete future and remove pending entry
        par Originating execution resumes
            Q-->>A: String answer
            A-->>R: Actual Java result
            R->>R: Continue ordinary Java
        and Reply acknowledgement
            C-->>D: Acknowledge acceptance
        end
    else Invalid type, unknown or resolved ID
        Q-->>C: Informative rejection
        C-->>D: Failed response
    end
~~~

Sources: [owner replies](APPLICATION-TECHNICAL.md#owner-replies), [owner answer and choice](operations/computer-interaction.md#owner-answer-and-choice), [dashboard owner questions](DASHBOARD.md#32-answering-owner-questions-interactionpending--interactionreply). Empty strings are valid owner.ask answers. Invalid replies do not complete the future. owner.choose is a Routine using owner.ask and interpreting its result under its own contract. Core termination ends waiting calls and pending questions; frontend detachment does not.

## 5. Detached work and later computation

~~~mermaid
sequenceDiagram
    actor O as Owner
    participant D as Dashboard
    participant C as Resident core
    participant P as Preparation Routine
    participant U as estimate.mean.update
    participant F as Retained file
    participant R as Later Routine
    participant M as estimate.mean.prepared
    O->>D: Start preparation
    D->>C: operation.invoke
    C-->>D: executionId E1
    C->>P: call(input)
    O->>D: Close dashboard
    D--xC: Detach
    P->>U: call(UpdateMeanRequest(previous, added))
    U-->>P: MeanState(count=4, sum=50)
    P->>F: Explicitly save that value
    P-->>C: Return result via observed call boundary
    O->>D: Reopen and attach
    D->>C: execution.inspect(E1)
    C-->>D: Recorded outcome
    O->>D: Start later Routine
    D->>C: operation.invoke
    C-->>D: executionId E2
    C->>R: call(input)
    R->>F: Read retained value
    F-->>R: MeanState(4, 50)
    R->>M: call(MeanState)
    M-->>R: Estimate(12.5, 4)
    R-->>C: Return result via observed call boundary
~~~

The first call uses the readiness fixture's previous count 3, sum 30 and added observation 20. This is a representative [readiness case](READINESS.md#integrated-use-and-extension-verification), not a newly specified shipped Routine. Separate execution IDs have no implicit relationship. Explicit retained values, not logs or conversation state, supply later input; the same file can be read after restart.

## 6. Cross-domain composition

~~~mermaid
sequenceDiagram
    participant R as Routine
    participant P as documents.render-pdf-page
    participant O as RecognizeImageText
    participant E as ExtractEvidence
    R->>P: call(RenderPdfPageInput)
    P-->>R: PageImage(source, dpi, image)
    R->>R: Construct OcrInput from actual raster and settings
    R->>O: call(OcrInput)
    O-->>R: OcrResult(text, image dimensions, words)
    R->>R: Construct TextPart with request-local source ID
    R->>E: call(EvidenceRequest)
    E-->>R: EvidenceResult(spans)
    R->>R: Associate spans with supplied OCR text and original source
~~~

The raster stays a Java BufferedImage between calls. Direct dashboard OCR instead acquires a raster from the supplied image path. Word boxes describe raster pixels; extracted spans index the supplied Java String. Offsets are not PDF bytes or pixel coordinates. The caller retains association information when needed. See [files/documents](operations/files-documents.md), [recognition](operations/recognition.md), [text transformation](operations/text-transformation.md).

~~~mermaid
sequenceDiagram
    participant R as Routine
    participant D as computer.apps.discover
    participant C as ChooseText
    participant L as computer.apps.launch
    R->>D: call(NoInput)
    D-->>R: ApplicationCatalog(entries, incompleteSources)
    R->>R: Construct candidates; retain ID to ApplicationRef association
    R->>C: call(SelectionRequest)
    C-->>R: ChoiceResult
    alt Resolved candidate
        R->>R: Map selected ID to original ApplicationRef
        R->>L: call(ApplicationRef)
        L-->>R: LaunchReceipt
    else Unresolved
        R->>R: Caller handles absence without fabricating a launch identity
    end
~~~

Duplicate display names do not merge identities. A receipt records observed dispatch, not successful target application behavior. This is a composition example, not a requirement for a particular automatic launch Routine.

## 7. Settings, preferences and owner-controlled information

~~~mermaid
sequenceDiagram
    actor O as Owner
    participant D as Dashboard configuration
    participant C as Owning core settings code
    participant F as Editable settings file
    participant L as Callable lookup / implementation
    O->>D: Open configuration page
    D->>C: settings.get(group)
    C-->>D: Saved/effective values and applicable problems
    O->>D: Edit values and save
    D->>C: settings.save(group, value)
    C->>C: Validate under owning functionality's contract
    alt Valid save
        C->>F: Write settings
        C-->>D: Saved/effective values and restart indication
        alt Effective on subsequent use
            Note over C,L: Next applicable use reflects saved setting
        else Startup-loaded setting
            Note over C,L: Current effective setting remains until restart
            O->>D: Apply through deliberate restart
            Note over D,C: Restart flow as in section 3
        end
    else Validation problem
        C-->>D: Applicable validation problem
        D-->>O: Display actual validation problem
    end
~~~

Sources: [saved source, settings and retained information](APPLICATION-TECHNICAL.md#saved-source-settings-and-retained-information), [dashboard configuration](DASHBOARD.md#4-configuration-retained-information-preferences-settings-and-routines). Fields, defaults, validation and activation belong to the relevant domain. Configured applications and family preferences apply on subsequent use; applicable engine and policy settings are startup-loaded. An unavailable saved family preference remains visible and causes lookup failure when selected. The owning functionality determines its settings fields, defaults, validation and effective values. Dashboard pins are local presentation preferences; a pinned family follows core-owned resolution.

The owner also accesses ordinary retained files through the dashboard Information page. The file previews and opener use existing observed file/OS Operations as specified by [Information](DASHBOARD.md#41-information-retained-files); an edit in the external editor affects a later computation only when its code reads the relevant information. There is no implicit update of an already retained fitted model or prepared representation when its source changes.

## 8. State views

~~~mermaid
stateDiagram-v2
    [*] --> Stopped
    Stopped --> Starting: Launch
    Starting --> Running: Lock, initialization and bind succeed
    Starting --> Stopped: This launch attempt fails or cannot obtain lock
    Running --> Running: Frontend attaches or detaches
    Running --> Stopping: core.stop
    Stopping --> Stopped: Close resources and release lock
    Running --> Stopped: Process termination
~~~

This is a view of one core launch attempt and its process lifetime. A competing attempt ending does not stop another resident core. The diagram does not prescribe a Java enum or implementation state machine. Frontend connection lifetimes are independent.

~~~mermaid
stateDiagram-v2
    [*] --> Running: Valid invocation accepted
    Running --> WaitingForAnswer: Originating call requests answer
    WaitingForAnswer --> Running: Valid reply reaches call
    Running --> Returned: Top-level call returns
    Running --> Failed: Unhandled exception
    Running --> [*]: Core terminates before return / failure
    WaitingForAnswer --> [*]: Core terminates during wait
    Returned --> [*]
    Failed --> [*]
~~~

Waiting describes the affected execution, not the resident process or all tasks. Nested failure handled by the Routine need not fail the whole execution. The diagram represents a simple execution that waits for an answer, not a prohibition on concurrent calls within owner code. After the process ends, an unfinished recorded call is shown as No recorded end, an inspection distinction rather than a live execution state or a resumable task. [Application inspection](APPLICATION-TECHNICAL.md#actual-call-inspection) distinguishes current in-memory execution state from earlier recorded observations. The [information model](INFORMATION-MODEL.md) shows those relationships.
