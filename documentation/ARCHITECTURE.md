# escorIA — Architecture

escorIA is a cross-platform Java application using Java 25 and JavaFX.

## Operations

```java
abstract class Operation<I, O> {
    public abstract O execute(I input);
}
```

An Operation implementation is a Java class extending `Operation`. No separate registration is required. Its execution method implements the functionality; the Core invokes that method when running the Operation.

Inputs and outputs use ordinary Java reference types, including collections, classes and records containing the information the Operation needs.

A Routine is an Operation composed of other Operations, including Routines. Composition uses ordinary Java references, method calls, variables and control structures. To run a constituent Operation, the Routine supplies its instance and input to the Core and obtains its Run, through which it can obtain the output.

Operation families are Java interfaces. Different Operation classes can implement the same family interface and provide the same functionality through different techniques. Implementations share the types and functional meaning of the family contract.

An Operation does not need to implement a family.

```mermaid
classDiagram
    class Operation {
        <<abstract>>
        +execute(I input) O
    }

    class Family {
        <<interface>>
    }

    Operation <|-- ImplementationA
    Operation <|-- ImplementationB
    Family <|.. ImplementationA
    Family <|.. ImplementationB

    Operation <|-- Routine
    Routine ..> Core : runs constituent Operations
    Core ..> Operation : invokes
```

The implementation classes, family and Routine in the diagram illustrate the structural relationships. The Routine class in the diagram is an example of a class extending Operation; no additional Routine superclass is implied.

### Implementation selection

Families can provide static methods for selecting among their available implementations. Three general selection strategies are:

- `best()`: select the most capable available implementation.
- `adaptive()`: select a more or less computationally demanding implementation according to current system resource usage.
- `fastest()`: select the fastest available implementation.

Families establish the criteria appropriate to their functionality. Simple predefined capability and speed orderings can be sufficient; automatic benchmarking and learning are not required for these strategies. Common selection techniques can be reused through ordinary Java and the Developer Toolkit. Selection strategies can themselves be compared through experiments.

The owner can always select a particular implementation directly. Selection methods belong to the families, not to the Core.

### Extension and composition

Operations are instantiated through ordinary Java construction. Code can construct an Operation or use a reference to an existing initialized object. Developers extend escorIA by implementing Java classes and rebuilding the application. Adding functionality may entail ordinary construction, configuration or presentation code where relevant, without modifying unrelated components.

All code can use Java libraries and operating system facilities directly. Only expose functionality as an Operation when doing so is useful.

The application structure is independent of the particular Operations, families, implementations and computational resources available. Platform-specific functionality belongs in the implementations that need it.

## Application structure

```mermaid
flowchart LR
    Dashboard <-->|TCP / JSON| Core
    Companion <-->|TCP / JSON| Core
    OtherFrontends[Other frontends] <-.->|TCP / JSON| Core
```

The Core is the resident backend of escorIA and executes its functionality independently of any frontend.

The Dashboard and Companion are independent JavaFX applications providing different interfaces to the Core. Neither depends on the other.

Communication with the running Core uses local TCP and JSON. Inside each process, code uses ordinary Java objects and methods.

All processes can access the owner's computing environment directly.

## Maven modules

```mermaid
flowchart TD
    core --> protocol[local-protocol]
    dashboard --> protocol
    companion --> protocol
```

| Module | Responsibility |
|---|---|
| `core` | Resident backend and application functionality. |
| `local-protocol` | Communication code shared by the Core and frontends. |
| `dashboard` | Advanced user interface for direct use, configuration, Routine editing, activity and experimentation. |
| `companion` | Everyday user interface. |

## Core

```mermaid
classDiagram
    CoreServer --> Core
    Core "1" --> "0..*" Run : manages
    Run ..> Operation : execution of
    Run "0..*" --> "0..1" Run : parent
    Core ..> Operation : executes
    CoreServer --> LocalProtocol
    class Core {
        +run(operation, input) Run~O~
        +getRun(id) Run
        +getResult(id) Object
    }
    class Run {
        id
        operationClass
        input
        state
        result
        failure
        parentId
        +awaitResult() O
    }
```

The Core discovers the available Operation classes at startup, including compiled Routines. Operations are instantiated as needed through ordinary Java construction. Discovery does not depend on a particular constructor convention.

The Core executes work independently of frontend connections and exposes its available functionality and execution information to consumers.

CoreServer provides communication with frontends.

### Runs and execution

A `Run` represents a particular execution of an Operation, rather than the reusable Operation itself. The Core maintains its unique identity, the concrete Operation implementation and input, its execution state, its result or failure, and the identifier of its enclosing Run when there is one. A Routine has a Run like any other Operation; its constituent Runs can themselves contain further Runs. A live invocation uses the supplied Operation instance; retained Run information identifies the implementation without necessarily retaining or serializing that instance.

The Core provides the same managed execution mechanism for independent and constituent work, regardless of where execution is requested. It calls the Operation's single `execute(I input)` implementation method. The Operation does not call the Core to execute itself, register its own result, or implement a second execution method.

The Core's `run(operation, input)` accepts an existing or newly constructed Operation instance, creates a uniquely identified Run and returns that Run without waiting for completion. In Java it returns a typed `Run<O>`, so the caller obtains both the identity and access to the actual output without a second result wrapper. Other callers can locate a Run using its identifier (`getRun`) and retrieve its completed result (`getResult`). A Run exposes its state without waiting; `awaitResult()` waits for completion and returns the typed output or propagates the execution failure. An identifier by itself does not establish a Java result type. A running, failed or unavailable result is not a successful null result. This model leaves room for future functionality to expose partial results without requiring streaming support in Stage 1, Part 1.

For example, the following Java statements use a reference to the resident Core:

```java
Run<String> extraction = core.run(new ExtractText(), document);
String text = extraction.awaitResult();
Run<Analysis> analysis = core.run(analyzer, text);
return analysis.awaitResult();
```

Here, `analyzer` is an already initialized Operation. Routine code determines which Operations to run, with which values and when their outputs are needed. It can inspect their Runs, wait for their results, start independent constituent work concurrently, or use retained results from earlier Runs.

All Runs use the same execution facility. The Core records the enclosing Run at invocation time, before scheduling the work, and makes that context available to the executing code. The existing Java executor and futures can schedule execution and support waiting without blocking unrelated work. No separate execution model is required for constituent Operations, Routines or requests from frontends. The Core can initiate work without a connected frontend.

```mermaid
sequenceDiagram
    participant A as Calling code
    participant C as Core
    participant R as Routine
    participant O as Operation
    A->>C: run(routine, input)
    Note over C: Create and schedule Routine Run
    C-->>A: Routine Run
    C->>R: execute(input)
    R->>C: run(operation, value)
    Note over C: Create and schedule constituent Run
    C-->>R: Constituent Run
    C->>O: execute(value)
    R->>R: Await constituent result
    O-->>C: result
    Note over C: Record constituent outcome
    C-->>R: Available result
    R-->>C: result
    Note over C: Record Routine outcome
```

Closing or disconnecting a frontend does not interrupt work in the Core. The owner can start and stop the Core independently of the frontends.

### Continuation across sessions

A Run's identity and retained information can outlive its executing thread and the Core process. Long-running Routines can therefore carry useful work across sessions. The Core retains the information needed for work intended to continue after shutdown and continues that work when it starts again. Completed constituent Runs remain completed and their retained results are available to the continuing Routine; an interrupted individual computation may need to execute again. The same model applies to nested Routines. There is no separate Routine execution type.

A new independent Run always represents new work. Continuation uses the existing Run identity. The Core re-enters the unfinished Routine's execution method and, within that continuing Run, makes its earlier constituent Runs available in invocation order. When the Routine reaches a corresponding constituent invocation, the Core returns the existing Run: completed results remain available and an interrupted computation can be scheduled again. The Core matches the enclosing Run, constituent position, Operation implementation and compatible input; repeated calls with the same input are distinct. If a previously recorded invocation no longer corresponds to the code being executed, continuation reports the discrepancy instead of silently substituting an unrelated result. Once the earlier work has been recovered, new constituent invocations create new Runs. Code can also inspect constituent Runs and retrieve their results explicitly by identity.

This approach requires repeatable Routine control flow and reconstructible invocations for automatic continuation. It does not restore arbitrary Java instructions, mutable instance state or external effects; code outside completed constituent calls may run again. A new independent Run never implicitly reuses a previous computation. Repeated execution of non-repeatable actions is not a general recovery mechanism. The choice to continue an independent Run across restarts is an execution parameter, inherited by its constituent Runs, not a kind of Operation. Normal immediate work defaults to not automatically repeating after restart; long-running work can request continuation when it is initiated. The default is editable Core configuration, not a decision the owner must make at every invocation.

### Run storage and lifetime

Keep the Run's durable information separate from its live future and Operation instance. Use ordinary local Run records, identified by Run ID, with typed invocation and result data where they can be retained; the existing Jackson support and atomic file replacement are sufficient for the first implementation. Record the invocation before scheduling work intended to survive restart, and record a constituent's completed result before making it available to its continuing caller. A completed Run is not restarted. A Run whose invocation or required result cannot be reconstructed must remain identifiable as such; unsupported persistence must not prevent ordinary live Java use or be represented as successful recovery.

Retain the information and results required by unfinished continuing work for as long as that work needs them. Completed independent work and its constituent Runs remain available for inspection and reuse according to an editable retention setting; the initial setting is seven days, measured from completion of the independent work, with expiry disabled when the owner chooses. The Core can remove expired execution records and results without touching ordinary files or information produced and retained by functionality. Experiments and useful information intended for longer-term retention can be saved independently of the Run lifetime. The storage location, retention period and continuation default belong to editable Core configuration. Do not retain completed Java instances or futures indefinitely, impose serialization on every Operation, or introduce a separate workflow engine.

### Owner interaction

Executing code can ask the owner a question using an ordinary Java helper.

The question is presented through an appropriate frontend. The answer returns to the execution that requested it, which can continue with the received value. The Core associates pending interactions with the requesting Run so concurrent and nested executions remain distinguishable.

Several executions can independently ask questions and receive their respective answers. Waiting for an answer does not prevent other executions from continuing. The choice of ordinary Java concurrency and communication mechanisms belongs to implementation.

### Logging

Operations use ordinary Java logging. Developers and Routine authors can log inputs, outputs, elapsed time, exceptions and any other information useful for understanding their code.

The Developer Toolkit can provide reusable logging methods.

Runs supply their execution identities, relationships, states and available results independently of what developers choose to log. Logs can refer to Run identifiers and contain additional details useful for understanding particular functionality.

The Dashboard reads historical logs directly and communicates with the Core to obtain Run information and live activity. Historical logs remain available after the Core stops. Run information used for execution and continuation is distinct from diagnostic logs and from the ordinary information that functionality retains for its own purposes.

## Communication

```mermaid
classDiagram
    Dashboard --> CoreClient
    Companion --> CoreClient
    CoreClient --> LocalProtocol
    CoreServer --> LocalProtocol
```

`CoreClient` and `LocalProtocol` belong to `local-protocol`. `CoreServer` belongs to `core`.

Java DTOs carry the information exchanged through TCP/JSON.

This conversion takes place at the process boundary. Requests to run Operations, inspect Runs and obtain available results address the same Core-managed execution model that Routine code uses locally. Calls inside the Core use ordinary Java input and output types; the protocol does not define a second execution model.

## Dashboard

The Dashboard provides four destinations:

| Destination | Responsibility |
|---|---|
| Home | Direct access to available Operations. |
| Activity | Live executions, questions and execution history. |
| Configuration | Settings, retained information and Routine editing. |
| Playground | Computational experimentation, comparison and analysis. |

The Dashboard communicates with the Core to use its functionality.

It works directly with local files when editing Routine source, configuration or retained information, reading historical logs or analysing saved experimental results. These activities do not require a running Core.

### Direct execution

The Dashboard requests a Run through the Core and obtains its execution information and available result. The Dashboard represents an Operation's inputs and outputs using their actual types and structures. Ordinary controls and parsing can represent the values without the Dashboard knowing their functional meaning. Specific input controls and result presentations can be developed where useful. Input, result and log views can be reused between direct use, Activity and Playground.

### Routine editor

The editor allows the owner to provide the declaration information and write or modify the raw Java body of the execution method.

It provides access to available Operations, family contracts and Developer Toolkit documentation.

The Core retains the editable code, completes the Operation class and compiles it. Successfully compiled classes become available on the next Core start.

Saved source remains editable when compilation fails. Compiler diagnostics are available through the Dashboard.

Routines implement the same execution method as other Operations. Their Java bodies can run constituent Operations through the Core, obtain their outputs and access retained Run results without implementing execution or continuation machinery.

### Experimentation

The Dashboard can start Runs in the Core and analyse their results and recorded execution information. Separate experimental Runs remain distinguishable even when they use the same Operation and input. Available constituent results can also be inspected and compared.

Comparison, presentation, analysis and retention of experimental results can be performed directly by the Dashboard.

## Companion

The Companion uses a JavaFX window with configurable transparency and always-on-top behaviour.

It uses CoreClient to access the running Core and can use local information and computer resources directly.

It provides access to the same Operations available through the Dashboard.

## Developer Toolkit

The escorIA Developer Toolkit is a collection of reusable Java classes and methods available to Operations and Routine authors.

Its use is optional. Ordinary Java, existing libraries and OS facilities remain directly available.

The Routine editor provides access to its documentation.

## Information and configuration

Information retained by Operations consists of ordinary data and files. The code that produces and consumes the information determines its meaning and representation.

Different executions can use information retained by previous executions.

Configuration, parameters, defaults and prompts can be stored in editable files where appropriate.

The Dashboard and other application components can access this information directly.
