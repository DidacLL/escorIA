# escorIA — Architecture

escorIA is a cross-platform Java application using Java 25 and JavaFX.

## Operations

```java
abstract class Operation<I, O> {
    public boolean resumable;
    public abstract O execute(I input);
}
```

An Operation is implemented by extending `Operation` and defining `execute`. Inputs and outputs are ordinary Java reference types, including collections, classes and records.

A Routine is an Operation composed of other Operations, including Routines. Its execution method uses ordinary Java control flow and runs its constituent Operations through the Core.

An Operation family is a Java interface defining a common functional contract. Each alternative implementation is a distinct Operation class implementing that interface. These classes share the input and output types and functional meaning of the contract, while using different techniques or computational resources. An Operation may implement a family.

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

The diagram shows example implementations of `Operation`. The Routine is an example of a class extending `Operation`, not a separate Routine superclass.

### Implementation selection

Families can provide static methods for selecting among their available implementations. Three general selection strategies are:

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
    Run ..> Operation : execution of
    Run "0..*" --> "0..1" Run : parent
    Core ..> Operation : executes
    CoreServer --> LocalProtocol
    class Core {
        +run(operation, input) UUID
        +getRunIds() List~UUID~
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
        invocationOrder
        resumable
    }
```

The Core discovers available Operation classes at startup, including compiled Routines. Discovery requires neither registration nor a particular constructor. The Core provides their names, input and output types and structures, family interfaces and available documentation to consumers. This information comes from the Java classes and their documentation. When a frontend requests execution, the Core constructs the selected class using ordinary Java construction appropriate to that class. CoreServer provides communication with frontends.

### Runs and execution

A Run records one execution of an Operation, including its ID, implementation, input, state, result or failure, parent Run if any, and continuation setting.

The Core runs Operations and Routines in the same way, whether called from Java code or requested by a frontend. It invokes the single `execute(I input)` method and records the result. Operations do not call the Core to execute themselves or register their own results.

The execution methods provided by the Core are:

- `run(operation, input)`: accept an Operation instance, start its `execute` method and return its Run ID (`UUID`) without waiting for completion.
- `getRunIds()`: enumerate available Runs, including those started independently of the frontend.
- `getRun(id)`: obtain execution information without waiting for completion.
- `getResult(id)`: obtain the output when available, waiting for the computation to finish if necessary. Report execution failure or an unavailable result, distinct from a successfully returned `null`.

The Core owns Runs and executes the supplied Operation instances. A stored Run identifies its Operation class and need not retain the original Java instance. The Core assigns each Run its ID before scheduling its execution and records constituent Runs with their parent and invocation order. It can start work without a frontend. Java executors and futures allow independent computations to proceed concurrently.

For example, a Routine using the running Core and an initialized `analyzer` Operation can contain:

```java
Core core = Core.current();
UUID extraction = core.run(new ExtractText(), document);
String text = (String) core.getResult(extraction);
UUID analysis = core.run(analyzer, text);
return (Analysis) core.getResult(analysis);
```

Java callers use the Operation's output type. They may start several Runs before obtaining their results, inspect their states, or obtain a retained result using its ID without recreating the original Operation. Code can save a Run ID for later use.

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

### Continuation across sessions

The Operation's `resumable` attribute enables continuation after restart. Its value can be set in Java or through editable configuration. When starting independent work, the Core records that setting in its Run. If the Run is resumable, the Core retains the information needed to continue its constituent work, regardless of the constituents' own settings.

On startup the Core recreates unfinished resumable independent invocations and calls their execution methods under their original Run IDs. A Run that has returned a result or failed is not executed again during continuation. As a resumed Routine calls `run`, the Core returns the original IDs of corresponding constituent Runs in invocation order. Constituents that have returned results or failed supply their recorded outcomes through `getResult`; interrupted constituents execute again with the supplied instances and inputs. Once those calls have been recovered, further calls create new Runs. New independent work always receives a new ID. Work interrupted by shutdown that is not continued remains identifiable as interrupted, not running.

The Core retains these IDs and relationships. Routine code uses the same calls on initial execution and continuation without having to persist constituent IDs or local variables.

Continuation requires that the Core can recreate the independent Operation and its input, and that the Routine repeats its constituent calls consistently. The Core reuses a constituent result only when the retained implementation and input correspond to the current invocation. It reports a mismatch or an unavailable result rather than returning an unrelated value. Ordinary Java statements in an interrupted execution may run again. Enable continuation only where repeating interrupted work is appropriate. Continuation reuses retained Runs rather than preserving JVM execution state.

### Run storage

The Core stores Run information and available results locally using existing storage libraries and ordinary Java. For resumable work, the Core saves each Run ID, input and relationship before starting the execution and records its outcome on completion, before making it available to continuing code. The required records remain available until the work no longer needs them for continuation.

Storage location and retention of completed Runs are editable settings. Retained IDs remain usable while their Runs are available. Values that cannot be reconstructed can still be used during live execution; the Core reports when a retained value is unavailable.

Run retention is independent of historical logs, information retained by functionality and saved experimental results. Run storage uses the information recorded by the Core; no separate workflow persistence model or universal object serialization is required.

### Owner interaction

Executing code can ask the owner a question using an ordinary Java helper. The Core retains each pending question with its requesting Run, presents it through an appropriate frontend and returns the answer to the requesting code. Pending questions remain available to connecting frontends while the Core is running, including when a question was asked without a connected frontend. This distinguishes questions from concurrent and nested executions. Multiple questions can coexist, and other executions can continue while answers are pending.

### Logging

Operations use ordinary Java logging. Developers and Routine authors can record inputs, outputs, elapsed time, exceptions, Run IDs and other useful details. The Developer Toolkit can provide reusable logging methods.

The Core maintains Run identities, relationships, states and available results independently of developer logging. Logs remain available after the Core stops. The Dashboard reads them directly and obtains Run information and live activity from the Core.

## Communication

```mermaid
classDiagram
    Dashboard --> CoreClient
    Companion --> CoreClient
    CoreClient --> LocalProtocol
    CoreServer --> LocalProtocol
```

`CoreClient` and `LocalProtocol` belong to `local-protocol`. `CoreServer` belongs to `core`.

Java DTOs carry information across the TCP/JSON boundary. Calls within the Core use ordinary Java input and output types. The Core converts frontend inputs to the selected Operation's Java input type and represents its actual results for the frontend. The connection provides Operation discovery, execution, Run enumeration and inspection, result access, pending questions and answers, and Routine authoring and compilation. Requests to start work return Run IDs; the same IDs provide access to Runs started by Java code. The frontend remains responsive while work or another request is pending.

## Dashboard

The Dashboard provides four destinations:

| Destination | Responsibility |
|---|---|
| Home | Direct access to available Operations. |
| Activity | Live executions, questions and execution history. |
| Configuration | Settings, retained information and Routine editing. |
| Playground | Computational experimentation, comparison and analysis. |

The Dashboard uses the Core for execution, live activity, interaction and Routine compilation. It can work directly with local Routine source, configuration, retained information, historical logs and saved experimental results without a running Core.

### Direct execution

The Dashboard starts an Operation through the Core and uses the returned Run ID to obtain its state and result. Generic input controls and result views represent the actual Java types and structures without needing to know the Operation's functional meaning. Specialized controls and presentations can be developed where useful. Input, result and log views can be reused between Home, Activity and Playground.

### Activity

Activity enumerates Runs in the Core, presents their states and relationships and obtains their available results. It also presents pending questions and routes answers to the Core. Historical logs remain accessible directly, including when the Core is stopped. Run information and logs serve execution inspection; viewing them does not require the original Operation instances.

### Routine editor

The editor allows the owner to supply and modify a Routine's declaration information, including its continuation setting, and the raw Java body of its execution method. It provides access to available Operations, family contracts and Developer Toolkit documentation.

The Dashboard can save the declaration information and body as editable local source without the Core. The Core uses that same saved source to complete the Operation class and compile it on request. Successfully compiled classes become available at the next Core start. Saved source remains editable after compilation failure, and the Dashboard presents compiler diagnostics.

### Experimentation

The Dashboard starts experimental Runs through the Core. Their distinct IDs allow it to inspect and compare results and execution information, including constituent Runs, even for identical Operation inputs. The Dashboard performs comparison, presentation, analysis and storage of experimental results. It uses the returned results and recorded execution information, including relevant details supplied by ordinary logging, rather than requiring special instrumentation in every Operation.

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

The Dashboard and other application components can access this information directly. Configuration and retained information use ordinary editable files and the existing formats appropriate to the functionality. The Dashboard can provide generic editing and functionality-specific presentation where useful; it does not impose a common information schema.

## Distribution

The installed application includes the Java runtime, JavaFX, dependencies and compiler facilities needed to run the Core and Dashboard independently and compile owner-authored Routines against the available Operations and libraries. Editable source, configuration, retained information, logs and Run storage belong in owner-accessible writable locations, independent of the installed application files. Windows is the initial distribution and verification platform.
