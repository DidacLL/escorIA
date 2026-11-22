# Application model

## Components and responsibilities

Stage 1 runs a resident core and an advanced dashboard on Windows. The core owns execution and the dashboard attaches to it through local interprocess communication. The companion is a frontend of the same application whose behavior is developed in Stage 2.

```mermaid
flowchart LR
    Owner["Owner"]
    Dashboard["Dashboard"]
    subgraph Core["Resident core process"]
        Execution["Execute Operations and Routines"]
        Calls["Operation inputs, outcomes and measurements"]
        Execution --> Calls
    end
    Data["Ordinary retained information"]
    Resources["OS facilities and computational resources"]
    Owner <-->|"Author, run, inspect and answer"| Dashboard
    Dashboard <-->|"Local IPC"| Core
    Execution <-->|"Read and retain"| Data
    Execution <-->|"Use as required by the Operation"| Resources
```

The dashboard lets the owner discover and call Operations, author and edit Routine bodies, inspect execution, and respond to interactions presented there. It forwards requests and edits and displays the data returned by the core. The core executes built-in Operations and installed Routines, including calls made inside a Routine, and provides the resulting information for inspection.

Shared behavior keeps its meaning across operating systems. Platform-specific implementation code belongs at the point where an OS facility is used. An Operation may use a system API, file, installed program or script directly. The Windows implementation can use Windows facilities while the shared application and callable behavior remain portable.

## Detached execution and retained results

Closing the dashboard ends its connection. The core and its running work continue. One run can retain a result as ordinary application or owner-managed data, and a separate run can use it later. The producer and consumer use a representation appropriate to their work.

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

An Operation that needs owner input presents its request through the channel used by its implementation. The dashboard can present a request and relay the reply to the core. A native notification can serve as a channel when it supports the needed interaction. The answer returns to the call that requested it. Other work can continue while that call is waiting.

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
