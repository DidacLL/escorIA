# escorIA — Architecture

escorIA is a cross-platform Java application using Java 25 and JavaFX.

## Operations

An Operation is implemented by extending `Operation<I, O>` and defining `execute` according to the [execution contract](TECHNICAL-DECISIONS.md#operation-execution). Inputs and outputs use ordinary Java types, including collections, classes and records. Within the Core, code uses ordinary Java values.

An Operation can produce intermediate outputs during execution; its final output is the value returned by `execute`. The Operation can also perform actions and read or modify information independently of its outputs. Files such as images, audio and documents can remain in their normal locations and be accessed through paths.

A Routine is an Operation composed of other Operations, including Routines. Composition uses ordinary Java references, method calls, variables and control structures. A Routine runs its constituent Operations through the Core.

Operation families are Java interfaces directly extending `Family<I, O>` with their concrete input and output types. The Core discovers these interfaces during its startup classpath scan. Different Operation classes implementing the same family interface are alternative implementations of the functionality through different techniques. Implementations share the types and functional meaning of the family contract.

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

    Operation <|-- ImplementationA
    Operation <|-- ImplementationB
    Family <|.. ImplementationA
    Family <|.. ImplementationB

    Operation <|-- Routine
    Routine ..> Core : runs constituent Operations
    Core ..> Operation : executes
```

The implementation classes, family and Routine in the diagram illustrate the structural relationships. The Routine class in the diagram is an example of a class extending Operation; no additional Routine superclass is implied.

### Implementation selection

Families can provide static methods for selecting among their available implementations. Examples of selection strategies are:

- `best()`: select the most capable available implementation.
- `adaptive()`: select a more or less computationally demanding implementation according to current system resource usage.
- `fastest()`: select the fastest available implementation.

Families establish the criteria appropriate to their functionality. Simple predefined capability and speed orderings can be sufficient; automatic benchmarking and learning are not required for these strategies. Common selection techniques can be reused through ordinary Java and the Developer Toolkit. Selection strategies can themselves be compared through experiments.

Selection methods belong to the families and provide instances of their implementations. The owner can always select a particular implementation directly.

### Extension and composition

Code can instantiate Operations through ordinary Java construction or use a reference to an existing initialized object, for example one that retains a loaded computational resource. For class-based invocation and recovery, RunExecutor invokes the known Core constructor of the selected class. Continuation values are supplied separately by the Run. Developers extend escorIA by implementing Java classes and rebuilding the application. Adding functionality may entail ordinary construction, configuration or presentation code where relevant, without modifying unrelated components.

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
    Core *-- CoreServer
    CoreServer *-- CoreEndpoints
    CoreEndpoints --> Core
    CoreServer --> LocalProtocol
    Core *-- RunExecutor
    Core *-- Database
    Core *-- RoutineCompiler
    Run --> Checkpoint : retained values
    Run ..> Database : submits recording
    RunExecutor "1" --> "0..*" Run : manages
    RunExecutor ..> Operation : constructs
    Run ..> Operation : executes
    Run --> Operation : instance
    Run --> Thread
    Run --> Consumer
    Operation --> Core
    class Run {
        id
        executionInformation
    }
    class Operation {
        input
        intermediateOutputs
        output
    }
```

The Core discovers available Operation classes at startup, including compiled Routines, without registration or constructing their instances. It provides their names, input and output types and family interfaces. Documentation for shipped Java classes is installed separately as static Javadoc. Instances are obtained as needed, without a separate registration or construction framework.

### Runs and execution

A Run associates a particular execution's Operation instance, consumer and thread with its ID and execution information. The instance holds its input and outputs, accessible through the Run. Run creates its consumer, invokes the Operation and submits execution information for recording through the resident Core's Database. Core delegates thread and active Run collection management to RunExecutor. Database handles recording independently of execution; it does not manage Run or Operation lifetimes. Runs form a flat collection, each identified by a UUID.

The Core starts an Operation with its supplied instance and input, or constructs a fresh instance when the caller uses `core.run(OperationName.class, input)`. Both forms return the Run UUID without waiting for computation. An Operation can be reused for successive computations; concurrent Runs use distinct instances. Reuse does not depend on database recording. Independent Runs execute concurrently on ordinary platform threads, under OS scheduling. Computational implementations can make use of parallelism and resources through ordinary Java and libraries.

RunExecutor manages active Run lookup and enumeration internally. External callers obtain live execution information through CoreEndpoints, or recorded information from Database once writes complete. The same UUID identifies the execution across sessions and to external callers. Core does not expose active Run management to Operation or Routine authors.

```mermaid
sequenceDiagram
    participant A as Caller
    participant C as Core
    participant E as RunExecutor
    participant R as Run
    participant O as Operation
    participant D as Database
    A->>C: run(operation, input)
    C->>E: run(operation, input)
    E->>R: Construct Run with instance and input
    E->>E: Associate thread and register Run
    E-)R: Start thread
    E-->>C: UUID
    C-->>A: UUID
    R-)D: Record Run
    R->>O: execute(input, consumer)
    Note over R,O: Consumer publishes intermediate outputs
    R-)D: Record intermediate outputs
    O-->>R: Final output
    R-)D: Finish recording
    Note over R,D: Computation does not wait for writes
    R-->>E: Execution returns
    E->>E: Remove active Run
```

Closing or disconnecting a frontend does not interrupt execution in the Core. The owner can start and stop the Core independently of the frontends.

### Application data

SQLite stores application data. The Core records every Run: its input, intermediate and final outputs, and execution information such as execution times. Recording is independent of continuation. Run information remains accessible by ID across sessions, independently of the original Operation instance and thread. No information needs to be discarded; no retention policy is needed.

Starting Operations, unrelated execution and live output access proceed independently of recording. Both JSON encoding and SQL writes run on the Database writer. Use ordinary database facilities and query historical information as needed rather than loading the entire execution history at startup. Existing files remain in their normal local locations.

### Continuation across sessions

Operations, including Routines, can support continuation through explicit checkpoints in their execution code. A checkpoint call identifies a point and passes the variables to retain. The execution supplies the checkpoint position and values to its Run through the recording callback.

The generated execution code starts at the beginning for a new execution or enters at the saved checkpoint with the explicitly retained values. Earlier statements are not executed again and earlier local variables not supplied at the checkpoint are not restored. The owner writes the execution body in ordinary Java; escorIA supplies the generated entry dispatch when generating the Routine class.

At startup the Core checks the database for interrupted Runs with a recorded checkpoint and wakes those supporting continuation under their original IDs. Runs without a recorded checkpoint remain interrupted; their execution is not restarted. The executing functionality handles its continuation. A checkpoint can retain an earlier Run ID when the code needs its outputs.

The generated Routine uses a fall-through Java switch, with one scoped case for each segment of the original execution body. Case zero begins a fresh execution. Each checkpoint records the position of the following case and the explicitly retained values. Ordinary execution falls through to that case using the Java values already in memory. A resumed execution enters that case directly after restoring its retained values. No preceding segment is replayed.

```mermaid
flowchart TD
    A["execute(input, output)"] --> B{Entry position}
    B -->|0| C[Execute initial statements]
    C --> D[Record checkpoint 1]
    D --> E[Introduce retained variables into next scope]
    B -->|1| E
    E --> F[Execute next statements]
    F --> G[Record checkpoint 2]
    G --> H[Introduce retained variables into next scope]
    B -->|2| H
    H --> I[Continue execution]
    I --> J[Return final output]
```

Checkpoints for this transformation are top-level statements. During Routine generation, the compiler resolves retained variable types through javac and generates scoped switch cases, restoration declarations and calls to the checkpoint recording callback. The author need not declare types explicitly for inferred local variables. Only resumable Operations extend `ResumableOperation<I, O>`, itself an Operation. Ordinary Operations retain the existing `execute(input, output)` contract. The Run supplies the entry position, ordered retained values and recording callback directly. On ordinary fall-through, the next case uses the Java values already in memory. The Database writer encodes the checkpoint values and records them under the Run ID. At startup, RunExecutor constructs the Operation using its ordinary Core constructor and reconstructs the Run with the saved checkpoint. Neither Core nor the RunExecutor forwards individual checkpoint recording calls.

```mermaid
flowchart TD
    A[Execution segment] --> B[Checkpoint position and Java values]
    B --> C[Next switch case]
    B --> D[Run and Database writer]
    D --> E[(SQLite runs)]
    E -->|Interrupted Run with checkpoint| F[Reconstruct retained values]
    F --> G[Original Run ID and fresh Operation]
    G --> C
```

### Owner interaction

Executing code can ask the owner a question through an ordinary asynchronous action and use the returned answer. Several executions can independently ask questions and receive their respective answers. Waiting for an answer does not prevent other executions from continuing.

### Logging

Operations use ordinary Java logging. Developers and Routine authors can log inputs, outputs, elapsed time, exceptions and any other information useful for understanding their code.

The Core installs a standard Java FileHandler at startup, appending ordinary text logs in the writable application logs directory. The Dashboard can read these files directly, independently of the local protocol.

The Developer Toolkit can provide reusable logging methods.

Run information is recorded independently of developer logging. The Dashboard can display ordinary logs and Run information. Information retained by functionality serves its own purposes, independently of logs and Runs.

## Communication

```mermaid
classDiagram
    Core *-- CoreServer
    CoreServer *-- CoreEndpoints
    CoreEndpoints --> Core
    CoreServer ..> LocalProtocol
    CoreClient ..> LocalProtocol
    CoreClient ..> Request
    CoreClient ..> Response
    CoreClient ..> RunRequest
    CoreEndpoints ..> Request
    CoreEndpoints ..> Response
    CoreEndpoints ..> RunRequest
    Core *-- Database
    Core *-- RunExecutor
    RunExecutor --> Database
    RunExecutor --> Run
    Run ..> Database
    Run --> Operation
    Operation --> Core
    Dashboard --> CoreClient
    Companion --> CoreClient
```

`CoreClient`, `LocalProtocol`, `Request`, `Response` and `RunRequest` belong to `local-protocol`. `CoreServer` and `CoreEndpoints` belong to `core`.

| Class | Responsibility |
|---|---|
| `CoreServer` | Accept local TCP connections and exchange requests and responses independently for each connection. |
| `CoreEndpoints` | Dispatch external requests and adapt their arguments and results to ordinary application methods. |
| `CoreClient` | Expose application actions as Java methods to clients and exchange messages with the server. |
| `LocalProtocol` | Frame messages and serialize or deserialize JSON. |
| `Core` | Manage resident application lifecycle, available Operation classes and execution; remain independent of endpoint-specific arguments. |

Java DTOs carry the information exchanged through TCP/JSON using ordinary Java types. Use an existing JSON library to serialize and deserialize these DTOs directly at the process boundary. No application-specific conversion framework or additional restrictions on DTO structure are required. Calls between Operations inside the Core use their ordinary Java input and output types.

A connection exchanges length-prefixed JSON messages (a four-byte length followed by that many JSON bytes). Requests carry a method name and arguments; responses carry a result or an error. Requests and responses are sequential on an individual connection. Different connections are handled independently. Closing a connection does not terminate any Run.

### Discovery and external execution

At startup, ClassGraph discovers concrete Operation subclasses without instantiating them. The Core retains a map from those Java classes to their resolved `Operation<I, O>` generic types using Jackson's `JavaType`. Internal invocation uses the caller's Operation instance or class and ordinary Java input; it does not repeat discovery or JSON conversion.

The common execution endpoint accepts an Operation class name and input. For direct invocation by name, `CoreEndpoints` finds the discovered class, converts the input using the discovered declared type, and calls `Core.run(operationClass, input)`. RunExecutor invokes the selected class's Core constructor and uses the same execution path as an existing instance. Discovery does not instantiate Operations; ordinary Java construction remains available elsewhere.

```mermaid
sequenceDiagram
    participant D as Dashboard
    participant C as CoreClient
    participant S as CoreServer
    participant E as CoreEndpoints
    participant B as Core
    participant O as Operation

    D->>C: run(className, input)
    C->>S: TCP / JSON Request
    S->>E: handle(request)
    E->>B: getOperations()
    B-->>E: Discovered classes and types
    Note over E: Convert input to declared Java type
    E->>B: run(operationClass, input)
    B->>O: Construct with Core via RunExecutor
    B-)O: execute(input, consumer)
    Note over B,O: Independent execution thread
    B-->>E: UUID
    E-->>S: Response
    S-->>C: TCP / JSON Response
    C-->>D: UUID
```

The same execution capability is available regardless of the caller. The connection provides discovery, access to Run information and available outputs, interaction, application data, and saving and compiling Routine code. Communication proceeds independently of ongoing computations. Endpoints can use the appropriate application components directly rather than adding transport-specific methods to Core.

## Dashboard

The Dashboard provides four destinations:

| Destination | Responsibility |
|---|---|
| Home | Direct execution of available Operations. |
| Activity | Ordinary logs and Run information. |
| Configuration | Settings, retained information and Routine editing. |
| Playground | Execute functionality and examine outputs and Run information for experimentation. |

The Dashboard is an interface to the Core. It obtains application data and Run information through the Core, and can access ordinary local files directly.

### Direct execution

The Dashboard starts an Operation through the Core and uses the returned Run ID to obtain execution information and available outputs. It represents the inputs and outputs using their actual types and structures. Ordinary controls and parsing can represent the values without the Dashboard knowing their functional meaning. Specific input controls and result presentations can be developed where useful. Input, result and log views can be reused between direct use, Activity and Playground.

### Activity

Activity is a log console extended with Run information. The owner can observe running work and inspect recorded execution information, including inputs, available outputs, execution times and exceptions.

### Routine editor

The Dashboard has a simple form for the class name, a family interface or explicit input and output types, and a text editor for the raw Java body of `execute`. The code is unrestricted and runs with the owner's OS permissions.

The Core retains the original form contents (class name, family or explicit input and output types, resumable option) and the raw Java body in SQLite columns independently of generated Java and compiled classes. The Database reads these columns into a `RoutineSource` record shared through `local-protocol` without JSON conversion. Opening an existing Routine restores these contents directly into the form and editor. No reverse transformation of generated Java is needed.

Saving does not require successful compilation. A compile request also saves the supplied source before attempting generation or compilation. The Core generates the class in memory and supplies it to the JDK compiler directly. Successfully compiled classes become available at the next Core start. The source remains editable if compilation fails; the Dashboard displays compiler diagnostics.

```mermaid
flowchart TD
    A[Routine form and Java body] -->|Save| B[(SQLite routines)]
    B -->|Open| A
    B -->|Generate| C[RoutineCompiler]
    C --> D[Generated Java class]
    D --> E[JDK compiler]
    E -->|Success| F[Compiled Operation class]
    E -->|Diagnostics| A
    F --> G[Next Core startup]
```

```mermaid
classDiagram
    Core *-- RoutineCompiler
    Core *-- Database
    RoutineCompiler --> Core : available Operations
    RoutineEditor ..> RoutineSource : edits
    RoutineCompiler ..> RoutineSource : generates from
    Database ..> RoutineSource : persists
    RoutineCompiler --> JavaCompiler
    RoutineCompiler ..> Operation : generates subclasses
    Operation <|-- ExampleRoutine
    ExampleRoutine --> Core
```

The generated class supplies its imports, superclass, constructor accepting the Core, optional family interface and execution method signature. The original form and body, generated source and compiled class are distinct representations of the same Routine.

The editor provides access to available Operations, family contracts and Developer Toolkit documentation. The Dashboard opens the installed Javadoc for shipped classes directly from local files, using their Java class names. No documentation endpoint or HTTP server is needed. Owner-authored Routines remain accessible through their editable source.

### Playground

The owner runs Operations and Routines and examines their available outputs and Run information. Different inputs, implementations and compositions can be compared using the information from their Runs and ordinary logs.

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

Configuration belongs to the functionality that uses it. Configuration, parameters, defaults and prompts can be stored in editable files where appropriate. Values supplied for an individual execution are its input.

Application data is obtained through the Core. The Dashboard and other application components can access ordinary local files directly. The Dashboard can provide ordinary editing and functionality-specific presentation where useful.

## Distribution

The installed application includes the Java runtime, JavaFX, SQLite support, dependencies and compiler facilities needed to run the Core and Dashboard independently and compile Routine code against the available Operations and libraries. Editable source, configuration, retained information, logs and application data belong in owner-accessible writable locations, independent of the installed application files. Windows is the initial distribution and verification platform.

During distribution assembly, generate the Core module's Javadoc using `mvn -pl core javadoc:javadoc` after its dependencies have been built and installed in the local Maven repository. Include the generated HTML tree in `documentation/` beside `runtime/` and `lib/`, preserving its index, class pages and assets. This is a build-time action, not part of Core startup or Routine compilation.
