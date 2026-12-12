# escorIA — Architecture

escorIA is a cross-platform Java application using Java 25 and JavaFX.

## Operations

```java
abstract class Operation<I, O> {
    public abstract O execute(I input);
}
```

Inputs and outputs are ordinary Java types.

A Routine is an Operation composed of other Operations, including Routines. Composition uses ordinary Java references, method calls, variables and control structures.

Operation families are Java interfaces. Different Operation classes can implement the same family interface and provide the same functionality through different techniques.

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

The implementation classes and family in the diagram represent the structural relationship, not particular classes that escorIA must contain.

Operations are instantiated through ordinary Java construction. Developers extend escorIA by implementing Java classes and rebuilding the application.

All code can use Java libraries and operating system facilities directly. Only expose functionality as an Operation when doing so is useful.

The application structure is independent of the particular Operations, families, implementations and computational resources available. Platform-specific functionality belongs in the implementations that need it.

## Application structure

```mermaid
flowchart LR
    Dashboard <-->|TCP / JSON| Core
    Companion <-->|TCP / JSON| Core
    OtherFrontends[Other frontends] <-.->|TCP / JSON| Core
```

The Core is resident. It runs independently of the Dashboard, Companion and other frontends.

The Dashboard and Companion are independent JavaFX applications. Neither depends on the other.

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
| `core` | Resident application, Operations and their execution. |
| `local-protocol` | Communication code shared by the Core and frontends. |
| `dashboard` | Direct use, configuration, Routine editing, activity and experimentation. |
| `companion` | Everyday assistance and interaction. |

## Core

```mermaid
classDiagram
    Core o-- Operation
    Core --> CoreServer
    CoreServer --> LocalProtocol
```

The Core instantiates the available Operations at startup. Saved Routine source is built and its resulting Operations instantiated.

The Core maintains the available Operation objects and executes work independently of frontend connections.

CoreServer provides communication with frontends.

### Execution

Operations execute through their Java execution methods.

Independent executions run concurrently. Nested Operations are ordinary Java method calls, with their results returned to the calling code.

```mermaid
sequenceDiagram
    participant D as Dashboard
    participant C as Core
    participant R as Routine
    participant O as Operation

    D->>C: Execute Routine
    C->>R: execute(input)
    R->>O: execute(value)
    O-->>R: result
    R-->>C: result
    C-->>D: result
```

Closing or disconnecting a frontend does not interrupt execution in the Core.

### Owner interaction

Executing code can ask the owner a question using an ordinary Java helper.

The question is presented through an appropriate frontend. The answer returns to the execution that requested it, which can continue with the received value.

Waiting for an answer does not prevent other executions from continuing.

### Logging

Operation executions produce ordinary Java logs containing the Operation, actual input and output, elapsed time and exceptions.

Nested Operations produce their own log entries.

The Dashboard reads historical logs directly and communicates with the Core to obtain live activity.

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
| Home | Direct execution of available Operations. |
| Activity | Live executions, questions and execution history. |
| Configuration | Settings, retained information and Routine editing. |
| Playground | Computational experimentation, comparison and analysis. |

The Dashboard communicates with the Core when executing Operations, consulting live activity or interacting with running executions.

It works directly with local files when editing Routine source, configuration or retained information, reading historical logs or analysing saved experimental results. These activities do not require a running Core.

### Routine editor

The editor allows the owner to write and modify the raw Java body of a Routine's execution method.

It provides access to available Operations, family contracts and Developer Toolkit documentation.

The Dashboard saves the Java source. The Core builds the saved source and instantiates the corresponding Operations at startup.

Routines use the same execution method and ordinary Java calls as other Operations.

### Experimentation

The Dashboard can invoke Operations in the Core and analyse their returned results and recorded execution information.

Comparison, presentation, analysis and retention of experimental results can be performed directly by the Dashboard.

## Companion

The Companion uses a JavaFX window with configurable transparency and always-on-top behaviour.

It uses CoreClient to access the running Core and can use local information and computer resources directly.

Its functionality can invoke the same Operations available to the Dashboard.

## Developer Toolkit

The escorIA Developer Toolkit is a collection of reusable Java classes and methods available to Operations and Routine authors.

Its use is optional. Ordinary Java, existing libraries and OS facilities remain directly available.

The Routine editor provides access to its documentation.

## Information and configuration

Information retained by Operations consists of ordinary data and files. The code that produces and consumes the information determines its meaning and representation.

Different executions can use information retained by previous executions.

Configuration, parameters, defaults and prompts can be stored in editable files where appropriate.

The Dashboard and other application components can access this information directly.
