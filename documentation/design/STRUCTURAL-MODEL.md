# Stage 1 structural model

Design views of the accepted [Stage 1 SDD](https://github.com/DidacLL/escorIA/tree/5561d74537659bb94d6bbfbd4cd5253a244a7c93), not an inventory of implemented classes. The [callable technical specification](CALLABLES-TECHNICAL.md) defines the Java signatures; the [application technical specification](APPLICATION-TECHNICAL.md) defines process boundaries and protocol. The class view describes public Java declarations. Process and deployment boxes group responsibilities and resources, not prescribed Java classes.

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
    Core --> API
    Core --> P
    Core --> Libs
    Dash --> P
    Dash -. "callable reference information" .-> API
    Dash --> FX
    P --> Jackson
    API --> Java
    Routine --> API
    Core -. "compiles and loads at startup" .-> Routine
~~~

Arrows denote dependencies, not runtime calls. The dashboard does not depend on core implementations. Its callable reference information does not require an additional Maven dependency. Public value types use JDK facilities, not engine-specific types. Generated source is compiled against the actual installed classpath; this does not require the Routine to import concrete core classes. A generated Routine is a class loaded into the core JVM, not a fifth module. Its API classes are shared with the host. The selected delivery uses ordinary classpath JARs; this diagram does not require Java module descriptors. The [Operation dependency specification](operations/README.md#dependencies-and-packaging) owns the library graph.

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
class AliasChooser {
    <<example built-in>>
    #execute(SelectionRequest input) ChoiceResult
}
class ChooserRoutine {
    <<example generated class>>
    #execute(SelectionRequest input) ChoiceResult
}
class FileProperties {
    <<example standalone>>
    #execute(Path input) FileInfo
}
class SelectionRequest {
    <<record>>
}
class ChoiceResult {
    <<record>>
}
class FileInfo {
    <<record>>
}
OperationCall <|.. Operation
Operation <|-- Routine
OperationCall <|-- ChooseText : SelectionRequest, ChoiceResult
Operation <|-- AliasChooser
ChooseText <|.. AliasChooser
Routine <|-- ChooserRoutine
ChooseText <|.. ChooserRoutine
Operation <|-- FileProperties
ChooseText ..> SelectionRequest : input
ChooseText ..> ChoiceResult : result
FileProperties ..> FileInfo : result
~~~

ChooseText inherits call from OperationCall with the specified type arguments. AliasChooser and ChooserRoutine illustrate the existing choose.alias registration and an owner-authored chooser Routine; these example class names are not contracts. Both specialize the base with SelectionRequest and ChoiceResult and realize the same family. The final call implementation is inherited from Operation. FileProperties represents the standalone ID files.properties; no family is required. The core supplies the bindings and registers actual instances with their declared types. Lookup checks ID, availability and contract before returning a typed reference. A family means compatible semantics, not just identical Java signatures. The [domain type models](operations/TYPE-MODELS.md) cover the six public packages.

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
        subgraph Callable["Callable execution and registration"]
            Resolve["Registration / typed lookup / preferences"]
            Acquire["Direct argument acquisition"]
            Task["Core-owned execution and call scope"]
            Ops["Registered Operation instances<br/>Built-ins (including built-in Routines)<br/>and installed owner-authored Routines"]
            Bind["RuntimeBindings"]
            Task -->|"call(actual input)"| Ops
            Ops -->|"constituent calls when composed"| Ops
            Ops --> Bind
            Bind --> Resolve
            Resolve -->|"actual typed reference"| Ops
            Acquire -->|"direct Java argument"| Task
            Acquire --> Resolve
        end
        Startup["Startup compilation and loading"]
        Settings["Owning settings and saved source handling"]
        Reply["Private owner-question delivery"]
        Obs["Actual call observation"]
        IPC -->|"discovery and invoke"| Resolve
        IPC -->|"direct invocation"| Acquire
        IPC <-->|"pending / reply"| Reply
        IPC <-->|"settings and Routine definitions"| Settings
        IPC <-->|"execution list / inspection"| Obs
        Bind --> Obs
        Ops -. "only owner.ask uses delivery bridge" .-> Reply
        Startup -->|"register successfully loaded classes"| Ops
        Resolve --> Settings
    end
    Data["Application data and owner-managed files"]
    OS["OS APIs, local assets, selected computation libraries"]
    Owner --- Home
    Owner --- Config
    Owner --- Inspect
    Client <-->|"Local protocol"| IPC
    Life -. "descriptor / launch / stop" .-> K
    Pins -->|"dashboard preferences"| Data
    Settings <-->|"owned settings / saved source"| Data
    Startup <-->|"source / compiler artifacts"| Data
    Obs -->|"logs / raster references"| Data
    Inspect -. "local inspection raster access" .-> Data
    Ops <-->|"ordinary data access"| Data
    Ops <-->|"ordinary Java, OS and library access"| OS
~~~

The frontend component names are specified in [dashboard section 7](DASHBOARD.md#7-frontend-components-and-integration); links inside the dashboard show participating responsibilities, not prescribed Java references. Core relationships come from [processes and lifetime](APPLICATION-TECHNICAL.md#processes-and-lifetime), [local messages](APPLICATION-TECHNICAL.md#local-messages), [saved source](APPLICATION-TECHNICAL.md#saved-source-settings-and-retained-information), [owner replies](APPLICATION-TECHNICAL.md#owner-replies) and the [callable model](CALLABLES-TECHNICAL.md#java-callable-model). Direct IPC converts or acquires its actual argument; nested Java calls do not traverse the endpoint. Built-ins and Routines can use ordinary Java methods, libraries, files and OS facilities; not every helper is an Operation. A Routine composes Operations through the public callable model. owner.ask alone uses the private core delivery dependency in Stage 1. Saving source does not invoke the compiler. See [runtime interactions](BEHAVIOURAL-MODEL.md) for lifetimes and ordering.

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

The installation image and mutable owner data are separate. JARs and runtime are shared installation resources, not shared JVM state. The dashboard reads core settings through IPC, while it owns its presentation preferences. The descriptor and lock are separate files with different access responsibilities. The sibling core launcher, exclusive file lock, port descriptor, bundled compiler and staged native library arrangement follow [application packaging](APPLICATION-TECHNICAL.md#installation-and-verification). The [installed witness](READINESS.md#installed-windows-feasibility) exercised these mechanisms with fixture callables. Final package contents and resource consumption must be reconciled with production code.
