# Stage 1 behavioural model

Sequence and state views of the accepted [application](APPLICATION-TECHNICAL.md), [callable](CALLABLES-TECHNICAL.md), [dashboard](DASHBOARD.md) and [domain](operations/README.md) designs. Named participants represent their specified responsibilities, not additional interfaces or implementation classes. Verify these paths against [READINESS](READINESS.md).

## 1. Launch, attach and reattach

~~~mermaid
sequenceDiagram
    actor O as Owner
    participant D as Dashboard lifecycle
    participant F as core.json / core.lock
    participant C as Resident core
    participant R as Registry / compiler
    O->>D: Launch dashboard
    D->>F: Read endpoint descriptor
    D->>C: Attempt loopback connection
    alt Live core responds
        C-->>D: Connected
    else No responding core
        D->>C: Launch installed sibling core
        C->>F: Acquire exclusive file lock
        alt Lock obtained
            C->>R: Register built-ins
            C->>R: Compile and load valid saved Routines
            C->>C: Bind OS-assigned loopback port
            C->>F: Replace core.json with endpoint
        else Competing core owns lock
            C->>C: Exit competing launcher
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

Descriptor and lock have separate roles. A stale descriptor does not prevent startup; the lock prevents competing resident instances. Closing a frontend ends its connection, not its executions. On core.stop the core acknowledges, closes resources, removes the descriptor on clean shutdown and releases the lock. Abnormal termination can leave a stale descriptor but does not restore interrupted execution.

## 2. Direct invocation and nested Java calls

~~~mermaid
sequenceDiagram
    actor O as Owner
    participant D as Dashboard
    participant P as Core endpoint
    participant L as Registration / lookup
    participant X as Execution task
    participant R as Installed Routine
    participant B as RuntimeBindings / observer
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
        alt Invalid argument or acquisition failure
            P-->>D: response(requestId, ok=false)
        else Valid argument
            P->>X: Submit execution with executionId and context
            P-->>D: response(requestId, ok=true, executionId)
            X->>R: call(I input)
            R->>B: observe(R, input, execute body)
            B->>J: Entry(executionId, callId, actual input)
            B->>R: execute(input)
            R->>L: require(id, contract) or preferred(contract)
            L-->>R: Typed actual callable
            R->>A: call(J constituentInput)
            A->>B: observe(A, constituentInput, execute body)
            B->>J: Entry(executionId, childCallId, parentCallId)
            B->>A: execute(constituentInput)
            opt Explicit effect
                A->>B: reportEffect(description)
                B->>J: Effect for current call
            end
            alt Constituent returns
                A-->>B: Actual result K
                B->>J: Exit(childCallId, K, elapsedNanos)
                B-->>A: K
                A-->>R: K
            else Constituent throws
                A-->>B: Exception
                B->>J: Failure(childCallId, exception, elapsedNanos)
                B-->>R: Propagate through call
            end
            R->>R: Use result or handle exception in ordinary Java
            alt Routine returns
                R-->>B: Actual result O
                B->>J: Exit(callId, O, elapsedNanos)
                B-->>R: O
                R-->>X: O
            else Routine fails
                R-->>B: Exception
                B->>J: Failure(callId, exception, elapsedNanos)
                B-->>X: Propagate exception
            end
            X-->>P: Execution state changes
            P-->>D: event execution.changed(executionId)
            D->>P: execution.inspect(executionId)
            P->>J: Read observations
            P-->>D: Execution and nested call records
            D-->>O: Actual values, measurements and reported effects
        end
    end
~~~

Top-level built-ins use the same call/observe/execute boundary. Rejected wire inputs do not enter the callable. Execution IDs outlive individual requests and frontend connections; acknowledgements do not contain the eventual result. Notifications are invalidations of current state, not a complete replay history. Observation errors must not change actual Java results. Timing covers execute, not its own log formatting or direct argument acquisition; nested durations can overlap.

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
    participant C as Core
    participant S as Saved JSON definition
    participant J as Bundled compiler
    participant L as Class loader / registry
    O->>E: Select family or declare input/result classes
    O->>E: Edit raw Java execute-method body
    E->>C: routine.save(routineId?, displayName, declaration, body)
    C->>S: Allocate ID if new; persist definition
    C-->>E: routineId
    E->>C: routine.get(routineId)
    C-->>E: Saved body, loaded status, startup diagnostics
    Note over C,L: Saving does not replace the running callable
    O->>E: Request deliberate core restart
    E->>C: core.stop
    C-->>E: Acknowledge and stop
    E->>C: Launch and attach
    C->>S: Read saved definitions
    loop Each saved definition
        C->>J: Generate wrapper and compile on installed classpath
        alt Valid source and loadable class
            J-->>C: Compiled class
            C->>L: Load class and construct with RuntimeBindings
            C->>L: Register stable ID and compatible contract
        else Compiler or loading failure
            J-->>C: Diagnostics where applicable
            C->>C: Preserve editable definition; unavailable callable
        end
    end
    E->>C: routine.list / routine.get / operation.list
    C-->>E: Actual loaded state and diagnostics
    E-->>O: Render saved source and available callable status
~~~

The wrapper supplies imports, class declaration, constructor and execute signature. Compiler diagnostics map to the editable body where available. Owner Java runs with existing owner permissions. Invalid source remains editable and other valid definitions still load. The core restart is the accepted Stage 1 activation mechanism.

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
    Q-->>C: interaction.requested(interactionId)
    C-->>D: Event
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
        Q-->>A: String answer
        A-->>R: Actual Java result
        C-->>D: Acknowledge
        R->>R: Continue ordinary Java
    else Invalid type, unknown or resolved ID
        Q-->>C: Informative rejection
        C-->>D: Failed response
    end
~~~

Empty strings are valid owner.ask answers. Invalid replies do not complete the future. owner.choose is a Routine using owner.ask and interpreting its result under its own contract. Core termination ends waiting calls and pending questions; frontend detachment does not.

## 5. Detached work and later computation

~~~mermaid
sequenceDiagram
    actor O as Owner
    participant D as Dashboard
    participant C as Resident core
    participant P as Preparation Routine
    participant F as Retained file
    participant R as Later Routine
    participant M as estimate.mean.prepared
    O->>D: Start preparation
    D->>C: operation.invoke
    C-->>D: executionId E1
    C->>P: call(input)
    O->>D: Close dashboard
    D--xC: Detach
    P->>P: estimate.mean.update(previous, added)
    P->>F: Explicitly save MeanState(count=4, sum=50)
    P-->>C: Return result; record E1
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
    R-->>C: Return result; record E2
~~~

This is a representative [readiness case](READINESS.md#integrated-use-and-extension-verification), not a newly specified shipped Routine. Separate execution IDs have no implicit relationship. Explicit retained values, not logs or conversation state, supply later input; the same file can be read after restart.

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

## 7. State views

~~~mermaid
stateDiagram-v2
    [*] --> Stopped
    Stopped --> Starting: Launch
    Starting --> Running: Lock, initialization and bind succeed
    Starting --> Stopped: Initialization fails or another core owns lock
    Running --> Running: Attach or detach frontend
    Running --> Stopping: core.stop
    Stopping --> Stopped: Close resources and release lock
    Running --> Stopped: Process termination
~~~

This models the resident lifetime, not a mandatory Java enum. Frontend connections have separate lifetimes.

~~~mermaid
stateDiagram-v2
    [*] --> Running: Valid invocation accepted
    Running --> WaitingForAnswer: Originating call requests answer
    WaitingForAnswer --> Running: Valid reply reaches call
    Running --> Returned: Top-level call returns
    Running --> Failed: Unhandled exception
    Running --> NoRecordedEnd: Process ends without exit record
    WaitingForAnswer --> NoRecordedEnd: Process ends without exit record
    Returned --> [*]
    Failed --> [*]
    NoRecordedEnd --> [*]
~~~

Waiting describes the affected execution, not the resident process or all tasks. Nested failure handled by the Routine need not fail the whole execution. NoRecordedEnd is an historical inspection distinction, not a resumable execution. The core owns live state; logs provide recorded state. The [information model](INFORMATION-MODEL.md) identifies durable records and their ownership.
