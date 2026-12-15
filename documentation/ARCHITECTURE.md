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

A Routine is an Operation composed of other Operations, including Routines. Composition uses ordinary Java references, method calls, variables and control structures. To run a constituent Operation, the Routine supplies its instance and input to the Core and receives its output.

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
        +run(operation, input) O
        +getResult(id) O
    }
    class Run {
        id
        operationClass
        input
        state
        result
        failure
        parentId
    }
```

The Core discovers the available Operation classes at startup, including compiled Routines. Operations are instantiated as needed through ordinary Java construction. Discovery does not depend on a particular constructor convention.

The Core executes work independently of frontend connections and exposes its available functionality and execution information to consumers.

CoreServer provides communication with frontends.

### Runs and execution

A `Run` represents a particular execution of an Operation, rather than the reusable Operation itself. The Core maintains its unique identity, the concrete Operation implementation and input, its execution state, its result or failure, and the identifier of its enclosing Run when there is one. A Routine has a Run like any other Operation; its constituent Runs can themselves contain further Runs. A live invocation uses the supplied Operation instance; retained Run information identifies the implementation without necessarily retaining or serializing that instance.

The Core provides the same managed execution mechanism for independent and constituent work, regardless of where execution is requested. It calls the Operation's single `execute(I input)` implementation method. The Operation does not call the Core to execute itself, register its own result, or implement a second execution method.

For ordinary composition, the Core's `run(operation, input)` accepts an existing or newly constructed Operation instance and returns its typed output. The Core records the Run and its result. The Core also makes Run identities available to the code that starts or inspects Runs. Code can retrieve an available result by its Run identifier through `getResult`. The implementation must preserve actual Java result types; an identifier alone does not establish a Java type. The diagram expresses these capabilities, not exact Java lookup signatures or a required result wrapper.

For example, the following Java statements use a reference to the resident Core:

```java
String text = core.run(new ExtractText(), document);
Analysis analysis = core.run(analyzer, text);
return analysis;
```

Here, `analyzer` is an already initialized Operation. The example illustrates ordinary composition, not required functionality or construction patterns. Routine code determines which Operations to run, with which values and what to do with the results. It can use the results of earlier Runs as well as initiate new ones.

Independent Runs can proceed concurrently. A constituent call can run synchronously on the caller's thread and return its actual output; a nested Run does not require another thread, remote request or workflow interpreter. The Core can initiate independent work without a connected frontend.

```mermaid
sequenceDiagram
    participant A as Calling code
    participant C as Core
    participant R as Routine
    participant O as Operation
    A->>C: run(routine, input)
    Note over C: Create Routine Run
    C->>R: execute(input)
    R->>C: run(operation, value)
    Note over C: Create constituent Run
    C->>O: execute(value)
    O-->>C: result
    Note over C: Record constituent outcome
    C-->>R: result
    R-->>C: result
    Note over C: Record Routine outcome
    C-->>A: result
```

Closing or disconnecting a frontend does not interrupt work in the Core. The owner can start and stop the Core independently of the frontends.

### Continuation across sessions

A Run's identity and retained information can outlive its executing thread and the Core process. Long-running Routines can therefore carry useful work across sessions. The Core retains the information needed for work intended to continue after shutdown and continues that work when it starts again. Completed constituent Runs remain completed and their retained results are available to the continuing Routine; an interrupted individual computation may need to execute again. The same model applies to nested Routines. There is no separate Routine execution type.

An ordinary new Run represents new work, not an implicit cache lookup. Accessing a previous result and continuing an existing Run are distinct from starting another Run. Retaining results does not by itself restore Java control flow, mutable object state or external effects. Continuing work must be reconstructible and able to identify the relevant previous Runs. The persistence representation, continuation API and policy for which work and results remain available must realize this behaviour without requiring arbitrary Java object or JVM stack recovery, indefinite storage of all results, or a separate workflow engine.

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
