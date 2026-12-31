# escorIA — Architecture

escorIA is a cross-platform Java application using Java 25 and JavaFX.

## Operations

An Operation is implemented by extending `Operation<I, O>` and defining `execute` according to the [execution contract](TECHNICAL-DECISIONS.md#operation-execution). Top-level inputs and outputs use concrete Java classes — simple values, enums, arrays, `Void`, or plain `record`s (collections such as `List<T>` live as fields inside a `record`). Within the Core, code uses ordinary Java values.

An Operation can produce intermediate outputs during execution; its final output is the value returned by `execute`. The Operation can also perform actions and read or modify information independently of its outputs. Files such as images, audio and documents can remain in their normal locations and be accessed through paths.

A Routine extends `Routine<I, O>` (itself a subclass of `Operation<I, O>`) and is simply an Operation composed of other Operations, including other Routines. A Routine can be shipped directly in Java or generated and compiled from owner-authored source. Composition uses ordinary Java references, method calls, variables and control structures, invoking constituent Operations through `Core`.

Operation families are Java interfaces. Different Operation classes implementing the same family interface are alternative implementations of the functionality through different techniques. Implementations share the types and functional meaning of the family contract.

An Operation does not need to implement a family.

```mermaid
classDiagram
    class Operation {
        <<abstract>>
        +execute(...) O
    }

    class Family {
        <<interface>>
    }

    class Routine {
        <<abstract>>
    }

    class ResumableRoutine {
        <<abstract>>
    }

    Operation <|-- ImplementationA
    Operation <|-- ImplementationB
    Family <|.. ImplementationA
    Family <|.. ImplementationB

    Operation <|-- Routine
    Routine <|-- ResumableRoutine
    Routine ..> Core : runs constituent Operations
    Core ..> Operation : executes
```

`Operation<I, O>` holds `Core` so any Operation can access Core facilities (such as application data). `Routine<I, O>` extends `Operation<I, O>` for composed Operations (shipped or user-authored). `ResumableRoutine<I, O>` extends `Routine<I, O>` for Routines that opt into checkpoint continuation. Any Operation or Routine may optionally implement a `Family` interface.

### Implementation selection

Families can provide static methods for selecting among their available implementations. Examples of selection strategies are:

- `best(Core core)`: select the most capable available implementation.
- `adaptive(Core core)`: select a more or less computationally demanding implementation according to current system resource usage.
- `fastest()`: select the fastest available implementation.

Families establish the criteria appropriate to their functionality. Simple predefined capability and speed orderings can be sufficient; automatic benchmarking and learning are not required for these strategies. Common selection techniques can be reused through ordinary Java and the Developer Toolkit. Selection strategies can themselves be compared through experiments.

Selection methods belong to the families and return either an `Operation<I, O>` instance (constructed with `Core`, supporting stateful or cached implementations) or a `Class<? extends Operation<I, O>>` directly usable with `core.run(...)`. The owner can always select a particular implementation directly.

### Extension and composition

Operations are instantiated through ordinary Java construction. Code can construct an Operation or use a reference to an existing initialized object, for example one that retains a loaded computational resource. Developers extend escorIA by implementing Java classes and rebuilding the application. Adding functionality may entail ordinary construction, configuration or presentation code where relevant, without modifying unrelated components.

All code can use Java libraries and operating system facilities directly. Only expose functionality as an Operation when doing so is useful.

The application structure is independent of the particular Operations, families, implementations and computational resources available. Platform-specific functionality belongs in the implementations that need it.

## Application structure

```mermaid
flowchart LR
    Dashboard <-->|AF_UNIX / JSON| Core
    Companion <-->|AF_UNIX / JSON| Core
    OtherFrontends[Other frontends] <-.->|AF_UNIX / JSON| Core
```

The Core is resident. It runs independently of the Dashboard, Companion and other frontends.

The Dashboard and Companion are independent JavaFX applications. Neither depends on the other. The installed application launcher starts Core as needed and opens Dashboard. On supported desktops the resident application exposes a system tray icon, allowing the Dashboard to hide and reopen without restarting Core. The tray can open the Companion and explicitly exit the application. Frontend activation belongs to the application entry points, not to Core execution.

Communication with the running Core uses local Unix-domain sockets (AF_UNIX) and JSON. Inside each process, code uses ordinary Java objects and methods.

All processes can access the owner's computing environment directly.

## Maven modules

```mermaid
flowchart TD
    core --> protocol[local-protocol]
    dashboard --> protocol
    companion --> protocol
    mcp --> protocol
```

| Module | Responsibility |
|---|---|
| `core` | Resident application, Operations and their execution. |
| `local-protocol` | Communication code shared by the Core and frontends. |
| `dashboard` | Control panel: direct use, configuration, Routine editing, activity and experimentation. |
| `companion` | Animated desktop creature: interaction, computational behaviour and expression. |
| `mcp` | Optional stdio MCP entry point for LLM-assisted setup, configuration, Routine authoring and experiment preparation. Also contains the development CLI. |

## Core

```mermaid
classDiagram
    CoreServer --> Core
    CoreServer --> LocalProtocol
    Core "1" --> "0..*" Run : manages
    Run ..> Operation : executes
    Run --> Operation : instance
    Run --> Thread
    class Run {
        id
        input
        intermediateOutputs
        output
        executionInformation
    }
    class Operation {
        +execute(...) O
    }
```

The Core discovers available Operation classes at startup, including compiled Routines, without registration or constructing their instances. It provides their names, concrete input and output classes and family interfaces. Instances are obtained through ordinary Java as needed.

### Runs and execution

A Run represents a single execution: it holds its UUID, Operation instance, thread, input, intermediate outputs, final output and execution information. An Operation holds only its computation and any computational resources it retains, never Run values. The Run executes its Operation; the Core manages Runs and their threads. Runs form a flat collection, each identified by a UUID.

The Core starts an Operation with its supplied instance or class and input, returning the `Run` immediately. Independent Runs execute concurrently on ordinary platform threads, under OS scheduling. Computational implementations can make use of parallelism and resources through ordinary Java and libraries.

Inside the Core, callers may wait for a Run to finish (`run.await()`) and obtain its output directly in memory as an ordinary Java value, without touching SQLite or JSON. External consumers receive the Run UUID and inspect recorded Run information through the Core. A Routine decides which Operations to run and how to use their outputs through its ordinary Java code; when it needs to refer to a Run across sessions, it retains `run.getId()` (a plain UUID) and checks recorded results when needed.

```mermaid
sequenceDiagram
    participant A as Caller
    participant C as Core
    participant R as Run
    participant O as Operation
    A->>C: Execute Operation
    C->>R: Create Run and start thread
    C-->>A: Run (or Run ID over local IPC)
    R->>O: execute
    Note over R,O: Outputs become available during execution
    A->>R: await / read outputs in memory
    O-->>R: Final output
    Note over C,R: Run information and outputs recorded asynchronously
```

Closing or disconnecting a frontend does not interrupt execution in the Core. The owner can start and stop the Core independently of the frontends.

### Application data

SQLite stores application data. The Core records every Run: its input, intermediate and final outputs, and execution information such as execution times. Recording is independent of continuation. Run information remains accessible by ID across sessions, independently of the original Operation instance and thread. No information needs to be discarded; no retention policy is needed.

Starting Operations and unrelated execution proceed independently of recording. Use ordinary database facilities and query historical information as needed rather than loading the entire execution history at startup. Existing files remain in their normal local locations.

### Continuation across sessions

Routines can opt into continuation across Core restarts by extending `ResumableRoutine<I, O>` and placing explicit checkpoints in their execution code. Atomic `Operation`s and ordinary `Routine`s do not use checkpoints. A checkpoint call identifies a point and passes the variables to retain. The Run retains the checkpoint position and values supplied by the executing `ResumableRoutine`.

The generated execution code starts at the beginning for a new execution or enters at the saved checkpoint with the explicitly retained values. Earlier statements are not executed again and earlier local variables not supplied at the checkpoint are not restored. The owner writes the execution body in ordinary Java; escorIA supplies the generated entry dispatch when generating a resumable Routine class.

At startup the Core checks the database for interrupted Runs with a recorded checkpoint and wakes those whose Routine supports continuation (`ResumableRoutine`) under their original IDs. Interrupted Runs without a checkpoint are not restarted. The executing Routine handles its continuation. A checkpoint can retain an earlier Run ID when the code needs its outputs.

### Owner interaction

Operations and Routines can send one-way notifications (`core.notifyOwner(message)`) or ask a question (`core.askOwner(message)`) that blocks only the calling Run thread until any connected UI (Dashboard, Companion) replies. Pending notifications live in memory in Core and are polled via `getNotifications` / answered via `respondNotification`, so questions survive frontend disconnect/reconnect while unrelated executions continue concurrently. Executing code can also use ordinary OS or UI facilities directly when appropriate.

### Logging

Operations use ordinary Java logging. Developers and Routine authors can log inputs, outputs, elapsed time, exceptions and any other information useful for understanding their code.

The Developer Toolkit can provide reusable logging methods.

Run information is recorded independently of developer logging. The Dashboard can display ordinary logs and Run information. Information retained by functionality serves its own purposes, independently of logs and Runs.

## Communication

```mermaid
classDiagram
    Dashboard --> CoreClient
    Companion --> CoreClient
    CoreClient --> LocalProtocol
    CoreServer --> LocalProtocol
```

`CoreClient` and `LocalProtocol` belong to `local-protocol`. `CoreServer` belongs to `core`.

Java DTOs carry the information exchanged through AF_UNIX/JSON using ordinary Java types. Conversion takes place at the process boundary. Calls between Operations inside the Core use their ordinary Java input and output types.

CoreServer provides the common execution endpoint: a local consumer identifies the Operation and provides its input, and the Core returns the Run ID. The same execution capability is available regardless of the caller. The connection provides discovery, access to Run information and available outputs, interaction, application data, and saving and compiling Routine code. Communication proceeds independently of ongoing computations.

## Dashboard

The Dashboard provides four destinations:

| Destination | Responsibility |
|---|---|
| Home | Welcome and overview: Core status, recent session activity and shortcuts. |
| Activity | Ordinary logs and Run information. |
| Configuration | Settings, retained information and Routine editing. |
| Playground | Operation discovery, documentation, direct execution, outputs and Run comparison. |

The Dashboard is an interface to the Core. It obtains application data and Run information through the Core, and can access ordinary local files directly.

### Activity

Activity is a log console extended with Run information. The owner can observe running work and inspect recorded execution information, including inputs, available outputs, execution times and exceptions.

### Routine editor

The Dashboard has a simple form for the class name, a family interface or explicit input and output types, and the optional continuation setting. A text editor accepts the raw Java body of `execute`. The code is unrestricted and runs with the owner's OS permissions.

The Core saves the original declaration and body independently of the generated class, which it generates and compiles on request. Successfully compiled classes become available at the next Core start. The source remains editable if compilation fails; the Dashboard displays compiler diagnostics.

The editor provides access to available Operations, family contracts and Developer Toolkit documentation.

### Playground

The Dashboard provides access to available Operations (including Routines and alternative family implementations) and their documentation, renders inputs and outputs from their concrete Java structures (`TypeDTO`), executes Operations through the Core, and lets the owner inspect and compare Runs and ordinary logs. Input and Run detail views are reused across Playground and Activity.

## Companion

The [Companion](PRODUCT-MAP.md#companion) is an independent JavaFX application with configurable transparency and always-on-top behaviour. It renders and animates its creature, handles local interaction and can obtain relevant information directly from the computer.

It uses CoreClient to access the running Core. For owner-configured event triggers, it emits the event and Core resolves the persisted association; Dashboard edits that association through CoreClient. This does not preclude the Companion invoking known functionality through the ordinary CoreClient execution contract or using its computational results. Companion-associated ongoing activities can use ordinary Routines and decide their own lifetime conditions.

The semantic behaviour belongs to the relevant functionality; the Companion handles its own visual expressions. Core contains no Companion-specific semantic object, interaction dispatcher or expression engine. Existing execution, communication and data facilities remain applicable; concrete deficiencies are resolved as needed.

## Developer Toolkit

The escorIA Developer Toolkit is a collection of reusable Java classes and methods available to Operations and Routine authors.

Its use is optional. Ordinary Java, existing libraries and OS facilities remain directly available.

The Routine editor provides access to its documentation.

## Information and configuration

Information retained by Operations consists of ordinary data and files. The code that produces and consumes the information determines its meaning and representation.

Different executions can use information retained by previous executions.

Configuration belongs to the functionality that uses it. Configuration, parameters, defaults and prompts can be stored in editable files where appropriate. Values supplied for an individual execution are its input.

Application data is obtained through the Core. The Dashboard and other application components can access ordinary local files directly. The Dashboard can provide ordinary editing and functionality-specific presentation where useful.

## Distribution

The installed application includes the Java runtime, JavaFX, SQLite support, dependencies and compiler facilities needed to run the Core and Dashboard independently and compile Routine code against the available Operations and libraries. Editable source, configuration, retained information, logs and application data belong in owner-accessible writable locations. Windows is the initial distribution and verification platform.
