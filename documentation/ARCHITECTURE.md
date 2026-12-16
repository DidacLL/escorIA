# escorIA — Architecture

escorIA is a cross-platform Java application using Java 25 and JavaFX.

## Operations

```java
abstract class Operation<I, O> {
    public abstract O execute(I input);
}
```

An Operation is implemented by extending `Operation` and defining `execute`. Inputs and outputs are ordinary Java values, including collections, classes and records. Within the Core, calls use the supplied Java objects, without conversion or copying for execution. Existing local information can be accessed directly and represented by a reference where appropriate; this does not restrict the complexity of inputs or outputs.

An Operation can produce intermediate outputs while it executes; its final output is the value returned by `execute`. Its code can also perform actions and create or modify files and other information independently of its outputs.

A Routine is an Operation composed of other Operations, including Routines. Its execution method uses ordinary Java control flow and runs its constituent Operations through the Core.

An Operation family is a Java interface defining a common functional contract. Each alternative implementation is a distinct Operation class implementing that interface. These classes share the input and output types and functional meaning of the contract, while using different techniques or computational resources. An Operation may implement a family.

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

The diagram shows example implementations of `Operation`. The Routine is an example of a class extending `Operation`, not a separate Routine superclass.

### Implementation selection

Families can provide static methods for selecting among their available implementations. Examples of general selection strategies are:

- `best()`: select the most capable available implementation.
- `adaptive()`: select a more or less computationally demanding implementation according to current system resource usage.
- `fastest()`: select the fastest available implementation.

Selection methods belong to the families. They use criteria appropriate to their functionality and can share code through the Developer Toolkit. Simple predefined capability and speed orderings can suffice; automatic benchmarking and learning are not required for these strategies. Selection provides an instance of the chosen Operation for execution through the Core. Its behaviour can be compared through ordinary Routines and experiments. The owner can always select a particular implementation directly.

### Extension and composition

Code can construct an instance of the selected Operation class through ordinary Java or reuse an initialized instance. For example, an instance can retain a loaded computational resource. Developers extend escorIA by implementing Java classes and rebuilding the application, adding construction, configuration or presentation code where needed without modifying unrelated components.

Java libraries and operating system facilities can be used directly. Expose functionality as an Operation where it has independent callable value.

The application structure is independent of the available Operations, families, implementations and computational resources. Platform-specific functionality belongs in the implementations that need it.

## Application structure

```mermaid
flowchart LR
    Dashboard <-->|TCP / JSON| Core
    Companion <-->|TCP / JSON| Core
    OtherFrontends[Other frontends] <-.->|TCP / JSON| Core
```

The Core is the resident backend. The Dashboard and Companion are independent JavaFX frontends that communicate with it over local TCP using JSON. Each process uses ordinary Java objects and methods internally and can access the owner's computing environment directly.

The owner can start or stop the Core independently of the frontends. Closing or disconnecting a frontend does not interrupt work in the Core.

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
    Core ..> Operation : executes
    Run --> Operation : instance
    Run --> Thread
    CoreServer --> LocalProtocol
    class Core {
        +run(operation, input) UUID
    }
    class Run {
        id
        operation
        thread
        input
        outputs
        executionInformation
    }
```

The Core discovers available Operation classes at startup, including compiled Routines, without registration or constructing their instances. It provides their names, input and output types and structures, family interfaces and available documentation to consumers. This information comes from the Java classes and their documentation. Instances are obtained through ordinary Java as needed.

### Runs and execution

A Run is a class grouping a particular execution's Operation instance, thread, input, execution information and available outputs. The Core executes Operations, manages their threads, records Runs and provides access to their information. Runs form a flat collection, each with its own identity.

The Core starts an Operation with its supplied instance and input and returns the Run ID (UUID) immediately. Runs can proceed concurrently. Callers use the ID to obtain execution information and the outputs currently available without waiting for completion. They can also wait for completion when they need the final output. Execution state and output availability are distinct. A successful `null` output, unavailable output, execution failure and interruption are distinguishable.

The Core manages the threads that execute Operations. Directly started platform threads are a straightforward way to support long-running, CPU-intensive and native computations under ordinary OS scheduling. Computational implementations can make effective use of their resources through ordinary Java and library facilities. Evaluate concurrent work and resource use against the actual application.

A Routine decides which Operations it runs and how it uses their outputs through its ordinary Java code. For example, a Routine using the running Core and an initialized `analyzer` Operation can launch an extraction, obtain its final output and use it in another execution:

```java
Core core = Core.current();
UUID extraction = core.run(new ExtractText(), document);
String text = (String) core.getResult(extraction);
UUID analysis = core.run(analyzer, text);
return (Analysis) core.getResult(analysis);
```

This example illustrates waiting for final outputs. Java callers use the Operation's output type. They may start several Runs before obtaining their outputs, inspect their states, obtain available intermediate outputs and perform other work. Each constituent Run is accessible independently by ID. Code can save a Run ID to obtain its information later without recreating the original Operation.

```mermaid
sequenceDiagram
    participant A as Calling code
    participant C as Core
    participant R as Run
    participant O as Operation
    A->>C: run(operation, input)
    C->>R: Associate instance and thread
    C-->>A: Run ID
    C->>O: execute(input) on Run's thread
    Note over R,O: Intermediate outputs available during execution
    A->>C: Obtain available outputs by ID
    C-->>A: Available outputs
    O-->>C: Final output
    C->>R: Execution information and output
    Note over C,R: Record Run information independently
```

### Application data and Run recording

SQLite stores application data. The Core records every Run, including its available input, intermediate and final outputs and execution information, independently of whether it supports continuation. Ordinary database values and appropriate representations of structured Java data retain useful information, including complex values where useful. A value that cannot be retained or reconstructed remains usable during live execution; the unavailable historical value is reported. Files used or produced by an Operation remain in their normal local locations; paths can provide access to them.

Starting an Operation, unrelated execution and live output access proceed independently of recording. A Run is available immediately, including while its record is being written. Use the database's ordinary facilities for efficient access and recording. The Core queries the historical information it needs rather than loading the entire execution history at startup. A recorded Run can be consulted by its ID across sessions without restoring its original Operation instance or thread. Record execution times with the Run; other useful computational measurements can be supplied through ordinary logs. Run information is distinct from logs and information retained by functionality.

Interrupted Runs can be identified across sessions.

### Continuation across sessions

An Operation, including a Routine, can use explicit checkpoints in its execution code. A checkpoint call identifies a continuation point and explicitly supplies the local values to retain. The Routine's checkpoint method automatically retains the position and supplied values. Retained checkpoint position and values are information of the Run.

escorIA generates the entry dispatch so new execution starts at the beginning and continuation enters at the saved point with the retained values, without executing the preceding part of the body again. Earlier local variables not supplied at the checkpoint are not restored. The existing generation and compilation of Routine classes provide the means to supply this dispatch while the owner writes the execution body in ordinary Java.

At startup the Core checks the database for interrupted Runs and wakes those supporting continuation under their original IDs. The executing Operation handles its continuation; the Core does not interpret checkpoints. Checkpoint values can include an earlier Run ID when the executing code needs to obtain its outputs.

### Owner interaction

Executing code can ask the owner a question through an ordinary asynchronous action and obtain the answer for use in its computation. Unrelated Runs continue while answers are awaited.

### Logging

Operations use ordinary Java logging. Developers and Routine authors can record inputs, outputs, elapsed time, exceptions, Run IDs and other useful details. The Developer Toolkit can provide reusable logging methods.

The Core records Run information independently of developer logging. The Dashboard can display ordinary logs together with execution information obtained from the Core.

## Communication

```mermaid
classDiagram
    Dashboard --> CoreClient
    Companion --> CoreClient
    CoreClient --> LocalProtocol
    CoreServer --> LocalProtocol
```

`CoreClient` and `LocalProtocol` belong to `local-protocol`. `CoreServer` belongs to `core`.

Java DTOs carry the information needed across the local TCP/JSON boundary. Calls within the Core use ordinary Java values. Frontends supply owner input and references to selected local resources; each process can access those resources directly. The Core converts frontend inputs using the Operation's declared Java types and represents outputs when requested. A list of Runs requires only its displayed execution information, not their complete inputs and outputs. Retrieve complete values through the Core when needed.

CoreServer exposes a common execution endpoint: a request identifies the Operation and provides the information needed for ordinary instance construction or selection and its input. The Core uses the same invocation capability as Java callers and returns the Run ID. The endpoint is independent of the requesting application or means of invocation. The connection also provides Operation discovery, Run enumeration and inspection, output access, owner interaction, application data access and Routine authoring. Socket handling and frontend requests remain independent of ongoing computation.

## Dashboard

The Dashboard provides four destinations:

| Destination | Responsibility |
|---|---|
| Home | Direct access to available Operations. |
| Activity | Ordinary logs and Run information. |
| Configuration | Settings, retained information and Routine editing. |
| Playground | Computational experimentation and comparison using outputs and Run information. |

The Dashboard is an interface to the Core. It obtains application data and Run information through the Core and can access ordinary local files directly.

### Direct execution

The Dashboard starts an Operation through the Core and uses the returned Run ID to obtain its state and available outputs, including during execution. Generic input controls and output views represent the actual Java types and structures without needing to know the Operation's functional meaning. Specialized controls and presentations can be developed where useful. Input, output and log views can be reused between Home, Activity and Playground. The Dashboard also allows the owner to answer questions from executing functionality.

### Activity

Activity is a log console extended with Run information obtained through the Core. The owner can observe running and unfinished work and consult recorded execution information, obtaining inputs and outputs when needed.

### Routine editor

The owner creates a Routine through an ordinary form for the necessary class information, using text fields for information such as its class name and selection controls for available options such as families. The form also supplies the input and output types for the class. The owner writes only the execution method body, using ordinary Java freely within its scope and with the owner's existing OS permissions. The editor provides access to available Operations, family contracts and Developer Toolkit documentation.

The Core saves the editable declaration information and body, generates the surrounding Operation class and compiles it on request. Successfully compiled classes become available at the next Core start. Saved source remains editable after compilation failure, and the Dashboard presents compiler diagnostics.

### Playground

The owner runs Operations and Routines and examines their available outputs and Run information. Different inputs, implementations and compositions can be compared using the outputs, execution times and other available information of their individual Runs, including relevant details supplied by ordinary logging. Distinct Run IDs allow individual executions to be compared even for identical Operation inputs.

## Companion

The Companion uses a JavaFX window with configurable transparency and always-on-top behaviour.

It uses CoreClient to access the same Operations as the Dashboard and can use local information and computer resources directly.

## Developer Toolkit

The escorIA Developer Toolkit is a collection of reusable Java classes and methods available to Operations and Routine authors.

Its use is optional. Ordinary Java, existing libraries and OS facilities remain directly available.

The Routine editor provides access to its documentation.

## Information and configuration

Information retained by Operations consists of ordinary data and files. The code that produces and consumes the information determines its meaning and representation.

Different executions can use information retained by previous executions.

Configuration belongs to the functionality that uses it. Configuration, parameters, defaults and prompts can be stored in editable files where appropriate. Values supplied for an individual execution are its input.

Application data is obtained through the Core, using SQLite and appropriate representations. The Dashboard and other application components can also access ordinary local files directly. Configuration and retained information use ordinary editable files and the existing formats appropriate to the functionality where applicable. The Dashboard can provide generic editing and functionality-specific presentation where useful; it does not impose a common information schema.

## Distribution

The installed application includes the Java runtime, JavaFX, SQLite JDBC support, dependencies and compiler facilities needed to run the Core and Dashboard independently and compile owner-authored Routines against the available Operations and libraries. Editable source, configuration, retained information, logs and application data belong in owner-accessible writable locations, independent of the installed application files. Windows is the initial distribution and verification platform.
