# escorIA — Architecture

escorIA is a cross-platform Java application using Java 25 and JavaFX.

## Operations

```java
abstract class Operation<I, O> {
    public boolean resumable;
    public abstract O execute(I input);
}
```

An Operation is implemented by extending `Operation` and defining `execute`. Inputs and outputs are ordinary Java reference types, including collections, classes and records. Within the Core these values are passed by reference, not converted or copied for execution. Existing local information can be accessed directly and represented by a reference where appropriate; this does not restrict the complexity of inputs or results.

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
    Run ..> Operation : executes
    Run "0..*" --> "0..1" Run : parent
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
        startedAt
        finishedAt
    }
```

The Core discovers available Operation classes at startup, including compiled Routines, without registration. It provides their names, input and output types and structures, family interfaces and available documentation to consumers. This information comes from the Java classes and their documentation. Instances are obtained through ordinary Java as needed.

### Runs and execution

A Run is one execution of an Operation. It contains its ID, Operation class, input, state, result or failure, parent Run if any, invocation order and execution times. While executing, it holds the supplied Operation instance and its Java thread. The Operation's configuration, including its continuation attribute, belongs to the Operation.

The Core creates and starts Runs, tracks them and retrieves their information. A Run invokes the single `execute(I input)` method on its Operation and makes the outcome available. Each active Run uses an ordinary platform thread started directly by the Core. All executions use the same mechanism, regardless of their origin. Operations do not register their own results or execute themselves through the Core.

- `run(operation, input)`: create and start a Run with the supplied instance and input, returning its UUID without waiting for computation or storage.
- `getRunIds()`: enumerate available Run IDs, including those started independently of the frontend.
- `getRun(id)`: obtain execution information without waiting for computation.
- `getResult(id)`: obtain the result, waiting only for that Run to finish if necessary. Report execution failure, interruption or an unavailable result, distinct from a successful `null`.

The Core associates each executing thread with its Run so constituent calls have their parent and invocation order. No separate execution or scheduling model is needed. Platform threads allow CPU-intensive and native computations to proceed under ordinary OS scheduling without depending on virtual-thread carrier availability. Computational parallelism and resource selection belong to the implementations and family strategies rather than a global Run scheduler.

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
    participant R as Run
    participant O as Operation
    A->>C: run(operation, input)
    C->>R: Start on platform thread
    C-->>A: Run ID
    R->>O: execute(input)
    A->>C: getResult(id)
    O-->>R: result
    R-->>C: Available result
    C-->>A: result
    Note over R,C: Record Run information independently
```

### Run storage

All Runs are recorded in a local SQLite database. Use JDBC, ordinary indexed access by ID and parent, WAL mode and short or batched transactions. Database access and conversion do not delay starting an Operation or delivering its live result. There is no application-wide storage lock.

The Core records the input, outcome and other execution information for every Run independently of the Operation's continuation setting. Complete complex values can be retained; existing local resources remain references rather than duplicate file contents. Use ordinary SQLite values and the existing Jackson conversion for structured data, using the Operation's declared Java input and output types, including generic type arguments. Do not reconstruct values to check them during recording. A value that cannot be retained or reconstructed remains usable during live execution; the unavailable historical value is reported.

A Run is available in memory immediately, including while its record is being written. The Core keeps active and not-yet-recorded Runs accessible and uses ordinary bounded caching for recently completed Runs. Historical records and their values are retrieved as needed, not loaded into memory at startup. Stored Runs require neither an Operation instance nor a thread. Record execution times with the Run; other useful computational measurements can be supplied through ordinary logs.

Recording uses the ordinary Java values, not a guaranteed snapshot of all mutable object state at invocation time. Normal Core shutdown records unfinished work and finishes pending storage writes without waiting for all computations to finish. Abrupt termination can lose writes that have not completed; transactional recovery of an entire computation is not required.

The database location and retention of completed Runs are editable settings. Retained IDs remain usable while their Runs are available. Records needed for continuation remain available until that work no longer needs them; continuation does not determine whether a Run is recorded. Run history is independent of logs, information retained by functionality and saved experimental results.

### Continuation across sessions

The Operation's `resumable` attribute enables continuation after restart. For continuation across sessions its value must be available from ordinary class initialization or editable Operation configuration when the instance is recreated. It is not duplicated as a Run attribute.

At startup the Core identifies unfinished Runs as interrupted. It queries unfinished independent Runs and recreates their Operations where possible. If the recreated Operation is resumable and its input is available, the Core starts its execution under the original Run ID. Work not continued remains interrupted. Completed history is not reconstructed as a prerequisite to startup.

As a resumed Routine calls `run`, the Core finds the corresponding constituent by parent ID and invocation order. Its recorded Operation class must match the supplied Operation class. A completed or failed constituent supplies its retained outcome through `getResult`; an interrupted constituent executes again with the supplied instance and input under its original ID, regardless of its own continuation setting. Once the recorded calls have been recovered, further calls create new Runs. New independent work always receives a new ID.

Continuation relies on the Routine repeating its constituent calls consistently with the same inputs. A class mismatch or unavailable outcome is reported rather than supplying an unrelated result. Consistent inputs are a precondition for replay, not an obligation to compare arbitrary Java object graphs. Do not introduce implementation hashes, general object-equivalence checks or Operation-instance persistence. The Core manages the original IDs and relationships; Routine authors use the same calls without having to persist constituent IDs or local variables. Ordinary Java statements and interrupted computations can run again. Enable continuation where repeating interrupted work is appropriate.

### Owner interaction

Executing code can ask the owner a question using an ordinary Java helper. The Core retains each pending question with its requesting Run, presents it through an appropriate frontend and returns the answer to the requesting code. Pending questions remain available to connecting frontends while the Core is running, including when a question was asked without a connected frontend. This distinguishes questions from concurrent and nested executions. Multiple questions can coexist, and other executions can continue while answers are pending.

### Logging

Operations use ordinary Java logging. Developers and Routine authors can record inputs, outputs, elapsed time, exceptions, Run IDs and other useful details. The Developer Toolkit can provide reusable logging methods.

The Core records Run information independently of developer logging. Logs and retained Run information are local data; the Dashboard can read them directly and obtains live activity from the Core.

## Communication

```mermaid
classDiagram
    Dashboard --> CoreClient
    Companion --> CoreClient
    CoreClient --> LocalProtocol
    CoreServer --> LocalProtocol
```

`CoreClient` and `LocalProtocol` belong to `local-protocol`. `CoreServer` belongs to `core`.

Java DTOs carry the information needed across the local TCP/JSON boundary. Calls within the Core use ordinary Java values. Frontends supply owner input and references to selected local resources; Core-side functionality can access files, desktop context and other local resources directly. The Core converts frontend inputs using the Operation's declared Java types and represents results when requested. A list of Runs requires only its displayed execution information, not their complete inputs and results. Retrieve complete values when needed, directly from local storage where available. CoreServer exposes a common execution endpoint: a request identifies the Operation and provides its input; the Core obtains the instance, invokes the same Core.run method used by Java callers and returns the Run ID. The endpoint is independent of the requesting application or means of invocation. The connection also provides Operation discovery, Run enumeration and inspection, result access, pending questions and answers, and Routine compilation. Socket handling and frontend requests remain independent of ongoing computation.

## Dashboard

The Dashboard provides four destinations:

| Destination | Responsibility |
|---|---|
| Home | Direct access to available Operations. |
| Activity | Live executions, questions and execution history. |
| Configuration | Settings, retained information and Routine editing. |
| Playground | Computational experimentation, comparison and analysis. |

The Dashboard uses the Core for execution, live activity, interaction and Routine compilation. It can work directly with local Routine source, configuration, retained information, Run history, historical logs and saved experimental results without a running Core.

### Direct execution

The Dashboard starts an Operation through the Core and uses the returned Run ID to obtain its state and result. Generic input controls and result views represent the actual Java types and structures without needing to know the Operation's functional meaning. Specialized controls and presentations can be developed where useful. Input, result and log views can be reused between Home, Activity and Playground.

### Activity

Activity presents live Runs from the Core and retained Run information from local storage. It obtains inputs and results when inspected rather than loading them for the entire history. It also presents pending questions and routes answers to the Core. Historical Run information and logs remain accessible when the Core is stopped, without requiring the original Operation instances.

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

The installed application includes the Java runtime, JavaFX, SQLite JDBC support, dependencies and compiler facilities needed to run the Core and Dashboard independently and compile owner-authored Routines against the available Operations and libraries. Editable source, configuration, retained information, logs and Run storage belong in owner-accessible writable locations, independent of the installed application files. Windows is the initial distribution and verification platform.
