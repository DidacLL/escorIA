# Application model

## Components and responsibilities

The resident core owns execution. Frontends can attach independently to the same running core through local interprocess communication. The core can have zero, one, or several attached frontend clients.

```mermaid
flowchart LR
    owner(("Owner"))

    subgraph frontends["Frontend clients — zero or more"]
        subgraph client["Capabilities an attached client may expose"]
            edit["Routine authoring"]
            run["Discover and run available functionality"]
            inspect["Execution inspection"]
            prompt["Owner interaction"]
        end
    end

    subgraph core["Resident core"]
        available["Available built-ins and installed Routines"]
        execution["Execute Operation calls"]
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
    owner <-->|"Request and reply"| native
    edit -->|"Submit Routine edits"| available
    run <-->|"Discovery, invocation and outcome"| execution
    observed -->|"Execution details"| inspect
    execution <-->|"Request and reply for the originating call"| prompt
    execution <-->|"Request and reply for the originating call"| native
    execution <-->|"Operations save and reuse data"| retained
    execution <-->|"Implementations use facilities as needed"| resources
```

The diagram shows the paths available over a frontend connection. Each client uses the paths relevant to its surface. The dashboard exposes Routine authoring and execution inspection as well as direct invocation. A companion can expose selected everyday functionality and its outcomes. A frontend can relay replies to interactions presented through it. The core executes built-in Operations and installed Routines, including nested calls, and supplies the resulting information for inspection. Direct frontend invocation uses the applicable input representation; ordinary JSON conversion and focused conversions where needed suffice. A dedicated editor or codec is not required for every Java type or Routine.

Shared behavior keeps its meaning across operating systems. Platform-specific implementation code belongs at the point where an OS facility is used. An Operation may use a system API, file, installed program or script directly.

## Detached execution and retained results

Closing an attached frontend ends its connection. The core and its running work continue. One run can retain a result as ordinary application or owner-managed data, and a separate run can use it later. The producer and consumer use a representation appropriate to their work.

```mermaid
sequenceDiagram
    participant F as Frontend
    participant C as Resident core
    participant S as Retained data
    F->>C: Start a Routine
    Note over F,C: Frontend closes while the Routine runs
    C->>S: Running Routine saves its result
    Note over C: First run completes
    F->>C: Reconnect and start a separate run
    C->>S: Later run reads the retained result
    S-->>C: Return the saved data
    C-->>F: Return the later run's outcome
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

The dashboard makes actual Operation inputs and outputs inspectable, including calls within a Routine. It also shows execution measurements and effects reported by Operations. Ordinary logs can supply this information. Use representations appropriate to the actual observed values, identifying partial or textual views as such. Inspection and direct invocation need not use the same representation. Distinguish call duration from input acquisition or conversion and owner-visible waiting where meaningful. A Routine author can log additional values from the body. Limits on inputs, source, interactions or observations need justification in actual resource or implementation needs; isolated proof constants do not establish product limits.

An implementation uses the CPU, a supported GPU, or other resources it needs and can access. Ordinary and CPU-capable implementations provide useful functionality on CPU-only machines. Resource access and failure handling follow the needs of the implementation and its caller. A computation failure leaves the core and unrelated work available.
