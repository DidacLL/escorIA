# Application model

## Components and responsibilities

escorIA has a resident core and two frontend roles, the advanced dashboard and the companion. The core owns execution. Both frontend roles use the same core through local interprocess communication.

Stage 1 implements the core and dashboard and verifies them on Windows. Stage 2 implements the companion experience and refines the product UI on the same application architecture.

```mermaid
flowchart LR
    owner(("Owner"))

    subgraph dashboard["Advanced dashboard"]
        edit["Routine authoring"]
        run["Discover and run"]
        inspect["Execution inspection"]
        prompt["Owner interaction"]
    end

    subgraph companion["Companion"]
        everyday["Selected everyday functionality"]
        companionPrompt["Owner interaction"]
    end

    subgraph core["Resident core"]
        available["Available built-ins and installed Routines"]
        execution["Execute calls through their families"]
        observed["Actual call values, measurements and reported effects"]
        execution -->|"Invoke selected implementation"| available
        execution -->|"Observe direct and nested calls"| observed
    end

    retained["Retained information"]
    resources["OS and computational facilities"]
    native["Native interaction channel, where supported"]

    owner --> edit
    owner --> run
    inspect --> owner
    owner <-->|"Request and reply"| prompt
    owner <-->|"Use actions and receive outcomes"| everyday
    owner <-->|"Request and reply"| companionPrompt
    owner <-->|"Request and reply"| native
    edit -->|"Submit Routine edits"| available
    run <-->|"Discovery, invocation and outcome"| execution
    observed -->|"Execution details"| inspect
    everyday <-->|"Invocation and outcome"| execution
    execution <-->|"Request and reply for the originating call"| prompt
    execution <-->|"Request and reply for the originating call"| companionPrompt
    execution <-->|"Request and reply for the originating call"| native
    execution <-->|"Operations save and reuse data"| retained
    execution <-->|"Implementations use facilities as needed"| resources
```

The arrows between the frontends and core cross the local IPC boundary. The boxes show logical responsibilities. The dashboard and companion are frontend roles of the same application. A Routine edit concerns the callable definition. A run uses an available implementation and produces observations under the core's execution boundary. Interaction replies return to the requesting call. The sequences below show how these responsibilities behave when the dashboard disconnects or a call waits for an answer.

The dashboard lets the owner discover and call Operations, author and edit Routine bodies, inspect execution, and respond to interactions presented there. It forwards requests and edits and displays the data returned by the core. The companion presents selected everyday functionality and its outcomes, and relays owner replies to interactions presented there. The core executes built-in Operations and installed Routines, including calls made inside a Routine, and provides the resulting information for inspection.

Shared behavior keeps its meaning across operating systems. Platform-specific implementation code belongs at the point where an OS facility is used. An Operation may use a system API, file, installed program or script directly. The Windows implementation can use Windows facilities while the shared application and callable behavior remain portable.

## Detached execution and retained results

Closing an attached frontend ends its connection. The core and its running work continue. One run can retain a result as ordinary application or owner-managed data, and a separate run can use it later. The producer and consumer use a representation appropriate to their work.

```mermaid
sequenceDiagram
    participant D as Dashboard
    participant C as Resident core
    participant S as Retained data
    D->>C: Start a Routine
    Note over D,C: Dashboard closes while the Routine runs
    C->>S: Running Routine saves its result
    Note over C: First run completes
    D->>C: Reconnect and start a separate run
    C->>S: Later run reads the retained result
    S-->>C: Return the saved data
    C-->>D: Return the later run's outcome
```

## Owner interaction

An Operation that needs owner input presents its request through the channel used by its implementation. A frontend can present a request and relay the reply to the core. A native notification can serve as a channel when it supports the needed interaction. The answer returns to the call that requested it. Other work can continue while that call is waiting.

```mermaid
sequenceDiagram
    participant A as Requesting call
    participant P as Interaction channel
    participant O as Owner
    A->>P: Present the request
    P->>O: Ask for input
    Note over A: This call waits while unrelated work continues
    O-->>P: Answer
    P-->>A: Deliver the answer to the requesting call
```

## Observation and computational resources

The dashboard makes actual Operation inputs and outputs inspectable, including calls within a Routine. It also shows execution measurements and effects reported by Operations. Ordinary logs can supply this information. A Routine author can log additional values from the body.

An implementation uses the CPU, a supported GPU, or other resources it needs and can access. Ordinary and CPU-capable implementations provide useful functionality on CPU-only machines. Resource access and failure handling follow the needs of the implementation and its caller. A computation failure leaves the core and unrelated work available.
