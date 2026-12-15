# escorIA — Architecture

escorIA is a cross-platform Java application using Java 25 and JavaFX.

## Operations

```java
abstract class Operation<I, O> {
    public boolean resumable;
    public abstract O execute(I input);
}
```

An Operation implementation is a Java class extending `Operation`. No separate registration is required. Its execution method implements the functionality; the Core invokes that method when running the Operation. The ordinary boolean attribute `resumable` enables continuation after restart. Its value can be set through ordinary Java or editable configuration; the Core reads it when starting work.

Inputs and outputs use ordinary Java reference types, including collections, classes and records containing the information the Operation needs.

A Routine is an Operation composed of other Operations, including Routines. Composition uses ordinary Java references, method calls, variables and control structures. To run a constituent Operation, the Routine supplies its instance and input to the Core. The Core returns the Run ID, which the Routine can use to obtain the output.

Operation families are Java interfaces. Different Operation classes can implement the same family interface and provide the same functionality through different techniques. Implementations share the types and functional meaning of the family contract.

An Operation does not need to implement a family.

```mermaid
classDiagram
    class Operation {
        <<abstract>>
        +boolean resumable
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
        +run(operation, input) UUID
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
        resumable
    }
```

The Core discovers the available Operation classes at startup, including compiled Routines. Operations are instantiated as needed through ordinary Java construction. Discovery does not depend on a particular constructor convention.

The Core executes work independently of frontend connections and exposes its available functionality and execution information to consumers.

CoreServer provides communication with frontends.

### Runs and execution

A `Run` represents a particular execution of an Operation. It identifies the implementation, input, execution state, result or failure, enclosing Run if any, and whether the work is to continue after restart. Constituent Runs are retained in invocation order. A Routine has a Run like any other Operation. A live invocation uses the supplied Operation instance; a retained Run need not retain that instance.

The Core provides the same managed execution mechanism for independent and constituent work, regardless of where execution is requested. It calls the Operation's single `execute(I input)` implementation method. The Operation does not call the Core to execute itself, register its own result, or implement a second execution method.

The Core's `run(operation, input)` accepts an existing or newly constructed Operation instance and returns its Run ID (`UUID`) without waiting for completion. The Core owns the Run. `getRun(id)` provides its execution information without waiting for completion. `getResult(id)` obtains its output, waiting for completion if necessary and reporting failure or an unavailable result rather than returning an unrelated value. Java callers use the Operation's output type when consuming the result. Obtaining an already completed result requires neither the original Operation instance nor its execution. The same Run ID identifies the work across sessions for as long as its information is retained.

Java code can access the resident Core through an ordinary application reference, for example:

```java
Core core = Core.current();
UUID extraction = core.run(new ExtractText(), document);
String text = (String) core.getResult(extraction);
UUID analysis = core.run(analyzer, text);
return (Analysis) core.getResult(analysis);
```

The example uses a reference to the running Core; `UUID` is `java.util.UUID`.

Here, `analyzer` is an already initialized Operation. Routine code determines which Operations to run, with which values and when their outputs are needed. It can inspect Runs by ID, obtain their results, start independent constituent work concurrently, or reuse retained results from earlier Runs. Code may retain a Run ID for later use, but is not required to persist constituent IDs for continuation.

All Runs use the same execution facility. The Core associates constituent invocations with their enclosing Run before scheduling them. Ordinary Java executors and futures support concurrent work and waiting. The Core can initiate work without a connected frontend.

```mermaid
sequenceDiagram
    participant A as Calling code
    participant C as Core
    participant R as Routine
    participant O as Operation
    A->>C: run(routine, input)
    Note over C: Create and schedule Routine Run
    C-->>A: Routine Run ID
    C->>R: execute(input)
    R->>C: run(operation, value)
    Note over C: Create and schedule constituent Run
    C-->>R: Constituent Run ID
    C->>O: execute(value)
    R->>C: getResult(constituent ID)
    O-->>C: result
    Note over C: Record constituent outcome
    C-->>R: Available result
    R-->>C: result
    Note over C: Record Routine outcome
```

Closing or disconnecting a frontend does not interrupt work in the Core. The owner can start and stop the Core independently of the frontends.

### Continuation across sessions

The Core reads an independent Operation's `resumable` attribute when creating its Run and retains that value. Constituent Runs belong to the enclosing work and are retained when it is resumable, even if the constituent Operation does not independently request continuation.

On startup, the Core continues unfinished resumable work under its existing Run identity. A completed Run is not executed again. An interrupted Routine enters its ordinary execution method again. As it calls `run`, the Core uses its existing ordered constituent Runs and returns their original IDs. A completed constituent provides its retained result through `getResult`; an interrupted constituent can be executed again with the supplied instance and input. The Core retains the IDs and relationships; the Routine uses the same calls without having to save its local variables or persist its constituent IDs. Once the previous invocations have been recovered, further calls create new Runs. New independent work always receives a new identity.

Continuation requires reconstructible independent invocations and repeatable Routine control flow. A previous constituent must correspond to the current invocation; where the implementation or input differs, or the required result is unavailable, the Core must not silently return an unrelated result. Ordinary Java code outside completed constituent calls may execute again. Operations with non-repeatable effects must not claim continuation where repeating their interrupted computation is inappropriate. This is reuse of existing Run information, not JVM checkpointing or a general replay engine.

### Run storage

The Core stores Run information and available results locally. Retain the information needed by unfinished resumable work across shutdowns, recording its completed constituent results before returning them to continuing code. Ordinary Java values that cannot be reconstructed may still be used in live executions. An unavailable invocation or result must not be reported as successfully recovered.

Completed Runs can be consulted and reused according to editable retention settings. Storage location and retention behaviour are configuration, not fixed architectural constants. Keep unfinished resumable work's required records available. Retained information belonging to functionality and saved experimental results are independent of Run retention. Use ordinary local storage and existing libraries; no separate workflow persistence model or universal object serialization is required.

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

This conversion takes place at the process boundary. Requests to run Operations return Run IDs. Inspection and result requests use those same IDs, whether the work was initiated by Java code or through a frontend. Calls inside the Core use ordinary Java input and output types; the protocol does not define a second execution model.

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

The editor allows the owner to provide the declaration information, including the continuation setting, and write or modify the raw Java body of the execution method.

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
