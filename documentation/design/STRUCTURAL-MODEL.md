# Stage 1 structural model

Structural views of the accepted Stage 1 design. The [callable technical specification](CALLABLES-TECHNICAL.md) defines the Java signatures; the [application technical specification](APPLICATION-TECHNICAL.md) defines process boundaries and protocol. The class view describes public Java declarations. Process and deployment boxes group responsibilities and resources, not prescribed Java classes.

## Module and package structure

~~~mermaid
flowchart TB
    subgraph API["callable-api JAR"]
        S["escoria.callable"]
        F["escoria.callable.files"]
        C["escoria.callable.computer"]
        M["escoria.callable.semantic"]
        T["escoria.callable.text"]
        L["escoria.callable.learning"]
        R["escoria.callable.recognition"]
        F --> S
        C --> S
        M --> S
        T --> S
        L --> S
        R --> S
    end
    subgraph P["local-protocol JAR"]
        Wire["Message shapes"]
        Frame["UTF-8 newline framing"]
        Wire --- Frame
    end
    Core["core JAR"]
    Dash["dashboard JAR"]
    Java["Java 25 standard APIs"]
    Jackson["Jackson"]
    FX["JavaFX"]
    Libs["Focused OS / document / computational libraries"]
    Routine["Generated Routine class"]
    Reference["Callable reference information"]
    Core --> API
    Core --> P
    Core --> Libs
    Dash --> P
    Dash --> Reference
    Dash --> FX
    P --> Jackson
    API --> Java
    Routine --> API
~~~

Arrows denote dependencies, not runtime calls. The dashboard dependencies are local protocol, JavaFX and callable reference information, as specified by [implementation modules](APPLICATION-TECHNICAL.md#implementation-modules). The public API uses JDK types. The core compiles generated Routine source against the installed classpath. A generated Routine is a class loaded into the core JVM, not a fifth module. Its API classes are shared with the host. The selected delivery uses ordinary classpath JARs; this diagram does not require Java module descriptors. The [Operation dependency specification](operations/README.md#dependencies-and-packaging) owns the library graph.

## Shared callable API

~~~mermaid
classDiagram
direction TB
class OperationCall {
    <<interface>>
    +call(I input) O
}
class CheckedWork {
    <<interface>>
    +run() O
}
class OperationLookup {
    <<interface>>
    +require(String id, Class contract) F
    +require(String id, Class inputType, Class outputType) OperationCall
    +preferred(Class contract) F
}
class RuntimeBindings {
    <<interface>>
    +operations() OperationLookup
    +observe(Operation operation, I input, CheckedWork body) O
    +reportEffect(String description)
}
class Operation {
    <<abstract>>
    -RuntimeBindings bindings
    #Operation(RuntimeBindings bindings)
    +call(I input) O
    #execute(I input) O
    #operations() OperationLookup
    #reportEffect(String description)
}
class Routine {
    <<abstract>>
    #Routine(RuntimeBindings bindings)
}
class NoInput {
    <<record>>
}
OperationCall <|.. Operation
Operation <|-- Routine
Operation --> "1" RuntimeBindings : bindings
RuntimeBindings ..> OperationLookup : returns
RuntimeBindings ..> Operation : observes
RuntimeBindings ..> CheckedWork : executes body
OperationLookup ..> OperationCall : resolves
Operation ..> CheckedWork : delegates execute
~~~

The following type bindings complete the diagram; Mermaid boxes omit nested generic arguments for readability. Exact declarations are in [Java callable model](CALLABLES-TECHNICAL.md#java-callable-model).

| Element | Java type and contract |
|---|---|
| OperationCall | Type parameters I, O. call(I) returns O and throws Exception. |
| CheckedWork | Type parameter O. Functional interface; run returns O and throws Exception. |
| Operation | I, O; implements OperationCall with the same types. Private final bindings. Public final call delegates to bindings.observe; protected abstract execute throws Exception; protected operations and reportEffect are final. |
| Routine | I, O; extends Operation with the same types. |
| RuntimeBindings.observe | Method parameters I, O; accepts Operation<I,O>, I and CheckedWork<O>; returns O, throws Exception. |
| OperationLookup.require (family) | F extends OperationCall<?, ?>; require(String id, Class<F> contract) returns F. |
| OperationLookup.preferred | F extends OperationCall<?, ?>; preferred(Class<F> contract) returns F. |
| OperationLookup.require (standalone) | I, O; require(String id, Class<I> inputType, Class<O> outputType) returns OperationCall<I,O>. |
| NoInput | Empty record. |

### Family specialization: the authored Routine example

~~~mermaid
classDiagram
direction TB
class OperationCall {
    <<interface>>
    +call(I input) O
}
class Operation {
    <<abstract>>
    +call(I input) O
    #execute(I input) O
}
class Routine {
    <<abstract>>
}
class ChooseText {
    <<interface>>
}
class Routine_42 {
    +Routine_42(RuntimeBindings bindings)
    #execute(SelectionRequest input) ChoiceResult
}
class SelectionRequest {
    <<record>>
}
class ChoiceResult {
    <<record>>
}
OperationCall <|.. Operation
Operation <|-- Routine
OperationCall <|-- ChooseText : SelectionRequest, ChoiceResult
Routine <|-- Routine_42 : SelectionRequest, ChoiceResult
ChooseText <|.. Routine_42
ChooseText ..> SelectionRequest : input
ChooseText ..> ChoiceResult : result
~~~

This specializes the preceding class model using the generated class example in [Routine authoring and saved source](CALLABLES-TECHNICAL.md#routine-authoring-and-saved-source). Routine_42 extends Routine<SelectionRequest, ChoiceResult> and implements ChooseText; its execute body delegates to choose.alias through typed lookup. The built-in choose.alias is another compatible implementation of the family. Standalone callables are resolved by ID and their declared input and result classes. The [domain class models](operations/TYPE-MODELS.md) show the concrete family and value declarations.

## Application component structure

~~~mermaid
flowchart TB
    Owner["Owner"]
    subgraph D["Dashboard JVM"]
        Life["LifecycleController"]
        Client["CoreClient and projections"]
        Home["HomeView / ActivityView / InvocationPane"]
        Editors["Input editors and result viewers"]
        Config["ConfigurationView / RoutineEditor"]
        Inspect["ExecutionInspector / ComparisonView"]
        Pins["PinsStore"]
        Home --- Editors
        Home --- Client
        Config --- Client
        Inspect --- Client
        Life --- Client
        Home --- Pins
    end
    subgraph K["Resident core JVM"]
        IPC["Loopback TCP endpoint"]
        Core["Core responsibilities<br/>Registration, lookup and direct argument acquisition<br/>Execution and call observation<br/>Compilation and loading<br/>Settings, saved source and owner replies"]
        Ops["Installed Operation instances<br/>Built-ins and installed Routines"]
        Bind["RuntimeBindings"]
        IPC <-->|"Local requests, responses and events"| Core
        Core -->|"construct, register and invoke"| Ops
        Core -->|"supplies"| Bind
        Ops --> Bind
        Ops -->|"constituent calls when composed"| Ops
    end
    Data["Application data and owner-managed files"]
    OS["OS facilities, local assets and libraries"]
    Owner --- Home
    Owner --- Config
    Owner --- Inspect
    Client <-->|"Local protocol"| IPC
    Life -. "descriptor / launch / stop" .-> K
    Pins <-->|"dashboard.json"| Data
    Inspect -. "open actual referenced raster" .-> Data
    Core <-->|"source, settings and observation records"| Data
    Ops <-->|"ordinary data access"| Data
    Ops <-->|"ordinary Java and environment access"| OS
~~~

Dashboard component names and responsibilities are specified in [dashboard section 7](DASHBOARD.md#7-frontend-components-and-integration). The core's responsibilities are grouped here at its process boundary; the public callable relationships are shown separately in the class model. A built-in receives its focused constructor dependencies as needed; owner.ask receives the private owner-reply facility. Direct invocation resolves and constructs the Java argument, then uses the same callable boundary as a constituent call. Both built-ins and Routines use ordinary Java control flow, libraries, methods and OS facilities. See [process and callable relationships](APPLICATION-TECHNICAL.md) and [runtime interactions](BEHAVIOURAL-MODEL.md).

## Deployment view: Windows x64

~~~mermaid
flowchart TB
    subgraph Windows["Owner's Windows user session"]
        subgraph Image["Per-user installed image: LocalAppData/escorIA-app"]
            DL["Dashboard launcher"]
            CL["Core launcher"]
            JRE["Linked Java 25 runtime<br/>jdk.compiler and JavaFX"]
            JARS["Four JARs and resolved libraries"]
            Native["Staged native payloads and notices"]
        end
        subgraph Procs["Independent JVM processes"]
            DJ["Dashboard"]
            CJ["Resident core"]
            O["Built-ins and generated Routine classes"]
            CJ --> O
        end
        subgraph Data["Writable LocalAppData/escorIA"]
            Lock["core.lock / core.json"]
            Src["Routine JSON / compiler artifacts"]
            Conf["Core-owned settings"]
            PinsFile["dashboard.json presentation preferences"]
            Logs["Inspection records / actual PNG files"]
        end
        Assets["Configured local models and recognition assets"]
        User["Owner files and retained results"]
        OS["Windows applications and facilities"]
        DL --> DJ
        CL --> CJ
        DJ --> JRE
        CJ --> JRE
        DJ --> JARS
        CJ --> JARS
        CJ --> Native
        DJ <-->|"Loopback TCP / JSON lines"| CJ
        DJ -->|"read descriptor"| Lock
        CJ -->|"hold lock / publish descriptor"| Lock
        CJ --> Src
        CJ --> Conf
        DJ --> PinsFile
        DJ -. "read referenced PNG" .-> Logs
        CJ --> Logs
        CJ --> Assets
        O <--> User
        O <--> OS
    end
    MSI["Per-user MSI"] --> Image
~~~

The installation image and writable owner data are separate. The dashboard reads core settings through IPC and owns its presentation preferences. The core holds the instance lock and publishes the endpoint descriptor; the dashboard reads the descriptor to attach. The sibling core launcher, exclusive file lock, port descriptor, bundled compiler and staged native library arrangement follow [application packaging](APPLICATION-TECHNICAL.md#installation-and-verification). The [installed witness](READINESS.md#installed-windows-feasibility) exercised these mechanisms with fixture callables. Final package contents and resource consumption must be reconciled with production code.
