# escorIA — Architecture

escorIA is a cross-platform Java application using Java 25 and JavaFX.

## Operations

```java
abstract class Operation<I, O> {
    public abstract O execute(I input);
}
```

An Operation implementation is a Java class extending `Operation`. No separate registration is required.

Inputs and outputs use ordinary Java reference types, including collections, classes and records containing the information the Operation needs.

A Routine is an Operation composed of other Operations, including Routines. Composition uses ordinary Java references, method calls, variables and control structures.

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
    Routine ..> Operation : uses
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
    Core ..> Operation : executes
    CoreServer --> LocalProtocol
```

The Core discovers the available Operation classes at startup, including compiled Routines. Operations are instantiated as needed through ordinary Java construction.

The Core executes work independently of frontend connections and exposes its available functionality and execution information to consumers.

CoreServer provides communication with frontends.

### Execution

Operations execute through their Java execution methods.

Independent executions run concurrently. Nested Operations are ordinary Java method calls, with their results returned to the calling code. The Core can also initiate work without a connected frontend.

Example of execution requested through the Dashboard.

```mermaid
sequenceDiagram
    participant D as Dashboard
    box Core process
        participant C as Core
        participant R as Routine
        participant O as Operation
    end

    D->>C: Request Routine execution
    C->>R: execute(input)
    R->>O: execute(value)
    O-->>R: result
    R-->>C: result
    C-->>D: result
```

Closing or disconnecting a frontend does not interrupt execution in the Core. The owner can start and stop the Core independently of the frontends.

Long-running work can continue across Core restarts. Code determines whether its work should continue across sessions. The Core retains knowledge of unfinished work that is to be continued; the code performing the work determines its progress and how to continue. A Routine can manage continuation of its constituent Operations through ordinary Java. This does not require a separate Operation model or a general execution recovery framework.

### Owner interaction

Executing code can ask the owner a question using an ordinary Java helper.

The question is presented through an appropriate frontend. The answer returns to the execution that requested it, which can continue with the received value.

Several executions can independently ask questions and receive their respective answers. Waiting for an answer does not prevent other executions from continuing. The choice of ordinary Java concurrency and communication mechanisms belongs to implementation.

### Logging

Operations use ordinary Java logging. Developers and Routine authors can log inputs, outputs, elapsed time, exceptions and any other information useful for understanding their code.

The Developer Toolkit can provide reusable logging methods.

Logs can identify relationships between executions, allowing the Dashboard to reconstruct nested calls by parsing chronological entries.

The Dashboard reads historical logs directly and communicates with the Core to obtain live activity.

Historical logs remain available after the Core stops. Retained information is separate from execution logs and is used by functionality for its own purposes.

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

This conversion takes place at the process boundary. Calls between Operations inside the Core use their ordinary Java input and output types.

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

The Dashboard represents an Operation's inputs and outputs using their actual types and structures. Ordinary controls and parsing can represent the values without the Dashboard knowing their functional meaning. Specific input controls and result presentations can be developed where useful. Input, result and log views can be reused between direct use, Activity and Playground.

### Routine editor

The editor allows the owner to provide the declaration information and write or modify the raw Java body of the execution method.

It provides access to available Operations, family contracts and Developer Toolkit documentation.

The Core retains the editable code, completes the Operation class and compiles it. Successfully compiled classes become available on the next Core start.

Saved source remains editable when compilation fails. Compiler diagnostics are available through the Dashboard.

Routines use the same execution method and ordinary Java calls as other Operations.

### Experimentation

The Dashboard can invoke Operations in the Core and analyse their returned results and recorded execution information.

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
