# Stage 1 information model

The application combines ordinary Java values, wire representations, retained information and observations of actual calls. They have different semantics and lifetimes. Sources: [application technical design](APPLICATION-TECHNICAL.md), [callable technical design](CALLABLES-TECHNICAL.md), [domain contracts](operations/README.md). This view does not prescribe a database or new persistent classes.

## Logical identity model

~~~mermaid
flowchart TB
    subgraph Saved["Ordinary saved source and settings"]
        Source["Routine definition<br/>routineId, displayName, declaration, body"]
        Pref["Family preference<br/>family and chosen callable ID"]
    end
    subgraph Core["Running core (in memory)"]
        Registration["Registration<br/>operationId, actual instance, input/output classes, optional family, discovery metadata"]
        Live["Current execution state<br/>executionId, operationId, name, startedAt, state, endedAt where applicable"]
        Pending["Pending question<br/>interactionId, executionId, callId, operationId, prompt, future"]
    end
    subgraph Logs["Ordinary log files and raster observations"]
        Entry["Call entry<br/>executionId, callId, parentCallId, operationId, start time, actual input"]
        Exit["Call exit when recorded<br/>executionId, callId, parentCallId, operationId, result or exception, elapsedNanos"]
        Effect["Explicit effect and deliberate log records<br/>associated with current call where applicable"]
        PNG["PNG of actual raster at original dimensions"]
    end
    subgraph Inspection["execution.list / execution.inspect"]
        Current["Current state from live core"]
        Recorded["Recorded work and call details assembled from logs"]
    end
    Source -->|"startup compilation / successful load"| Registration
    Pref -->|"resolve chosen ID"| Registration
    Registration -. "invoked operation ID" .-> Live
    Call["Actual installed Operation call"]
    Live -. "execution ID" .-> Call
    Call -->|"owner.ask when needed"| Pending
    Call -->|"entry"| Entry
    Call -->|"exit"| Exit
    Call -->|"reported effects / deliberate logs"| Effect
    Entry -. "same executionId / callId" .-> Exit
    Entry -. "parentCallId if known" .-> Entry
    Effect -. "associated IDs where applicable" .-> Entry
    Entry -. "raster reference where applicable" .-> PNG
    Exit -. "raster reference where applicable" .-> PNG
    Live --> Current
    Entry --> Recorded
    Exit --> Recorded
    Effect --> Recorded
    PNG --> Recorded
    Pending -. "originating call and execution IDs" .-> Live
~~~

The diagram distinguishes actual live data, saved source and settings, and ordinary observations rather than assigning a single persistent execution object to all of them. Field lists follow the [local messages](APPLICATION-TECHNICAL.md#local-messages) and [actual call inspection](APPLICATION-TECHNICAL.md#actual-call-inspection); they describe discovery, live state and record contents, not new implementation classes or a complete serialization schema. The execution ID relates calls to their execution. The call ID and parent call ID relate actual nested observations. A current execution can exist before a call entry is recorded or when observation fails. A call entry may have no recorded exit; prior logs can refer to an Operation no longer available. A call on an owner-created thread without scope is observed as its own root. Parent identity denotes actual immediate enclosing call when known. A pending question exists only in the running process; its IDs identify the originating call even if no frontend is connected. Inspection assembles the data, not a reconstruction of past Java instances. Retained information is separate: its relationships are defined by the particular functionality that saves or reads it.

| Identity | Scope and semantics |
|---|---|
| Request id | Connection-local response correlation; responses may complete out of order. |
| Operation ID | Unique callable registration, used for discovery and lookup; a recorded ID can outlive that registration. |
| Routine ID | Stable saved definition identity, allocated on first save, retained on edit. |
| Execution ID | UUID for top-level work, independent of frontend connection. |
| Call ID | UUID of an actual installed Operation call; executionId identifies its root work, parentCallId identifies immediate enclosing observed call where known. |
| Interaction ID | UUID for outstanding question; first valid reply reaches its originating live call. |
| Candidate/source ID | Caller-supplied request-local identity; map to original values. |
| Path | Actual local OS location, not permanent content identity. |
| ApplicationRef | Actual launchable identity and kind, not display name. |

## Storage and lifetime

| Information | Representation | Writer and lifetime |
|---|---|---|
| Endpoint descriptor | core.json | Core publishes the port after bind, removes the descriptor on clean stop; dashboard reads it for attachment; it may become stale. |
| Instance exclusion | core.lock | Live core holds OS/JDK lock, released at termination. |
| Saved Routine | One UTF-8 JSON definition per ID | Core persists editable declaration/body; startup compiles. |
| Generated Java / class artifacts | Application-managed compiler files | Derived from source and installed API, not second editable definition. |
| Registrations and loaded instances | Core memory | Built-ins and successful startup loads; end at termination. |
| Family preferences and Operation settings | Ordinary editable application-managed files | Owning core code; effective on subsequent use or restart as specified. Preserve unavailable choices. |
| Dashboard pins | dashboard.json | Dashboard-local presentation preferences, not family authority. |
| Pending interactions | Memory and CompletableFuture | First valid reply or core termination; survive frontend detach only. |
| Current execution | Core memory | Live work; not resumable durable execution. |
| Inspection | Ordinary log files and actual raster PNGs | Core records calls; available after restart. |
| Retained data | Ordinary files or concrete suitable storage | Operation or owner manages representation and explicit reuse. |
| Model and recognition assets | Configured local files | Owning implementation; availability depends on usable resources. |

The writable data directory is separate from the installed application image. Ordinary atomic replacement is used where appropriate. Operations and Routines choose suitable ordinary storage for the information they actually retain, as specified in the application design.

## Wire, Java and inspection representations

~~~mermaid
flowchart LR
    O["Dashboard input"] --> W["JSON request"]
    W --> A["Resolve registration and acquire declared argument"]
    A --> I["Actual Java input I"]
    I --> C["Operation.call"]
    C --> V["Actual Java result O or exception"]
    I --> L["Call observation"]
    V --> L
    L --> D["Inspection viewer"]
    V -. "caller explicitly saves" .-> R["Retained representation"]
    R -. "later explicit read" .-> N["Later computation"]
~~~

| Value | Direct input convention | Actual value / observation |
|---|---|---|
| NoInput | Empty object | Empty Java record |
| Path / URI | String | Actual Java Path / URI; path rendered as actual string |
| Record / collection / enum | JSON fields, arrays, string map keys and enum names | Declared Java values; validate wire types to preserve distinctions |
| Bytes | Base64 where specified | byte array; Base64 observation |
| Raster | Focused acquisition from supplied image path | Actual BufferedImage; original-dimension PNG referenced by observation |
| Numerical quantity | Exact decimal strings in relevant contracts | BigDecimal and contract-defined calculation |
| Optional value | Null for absence where specified | Actual Java Optional/OptionalInt/OptionalLong or nullable value according to the particular contract; absence can be a valid outcome |

Nested calls pass Java values directly. Direct acquisition is not inspection. Lookup and direct argument acquisition errors are returned before the call. The applicable domain contract governs actual inputs and results. The observer records the actual executed input/output declaration and result or failure of an entered call. Presentation uses known historical contracts or ordinary observed values, not the current declaration of a changed Routine. Inspection is independent of direct invocation representations. Observation failure does not alter the actual argument or outcome.

## Cross-domain semantic associations

| Composition | Required association |
|---|---|
| Application discovery → choice → launch | Candidate ID or choice index maps to original ApplicationRef; duplicate names distinct. |
| Document acquisition → extraction | SourceRef and request-local TextPart IDs map extracted spans to supplied strings; half-open UTF-16 indices, not file-byte offsets. |
| PDF raster → OCR | Actual raster and dimensions; retain source/page association where needed. |
| Recorded speech → evidence | Speech word times refer to recording; later spans refer to supplied text. |
| Encode → prepared retrieval | Matching representation methods, compatible encoder/preprocessing, equal vector dimensions and roles; scores interpreted under their measure. Dimensions and capacities belong to the configured resource. |
| Fit classifier → later classification | Supplied NbModel counts satisfy classifier semantics; no implicit training repository. |
| Update mean → estimate | MeanState count and exact sum are supplied sufficient statistics. |
| Match or allocate | Returned pair and placement IDs refer to supplied items and constraints. |

See the [public domain type models](operations/TYPE-MODELS.md) and owning domain specifications for exact types, cardinalities, validations, offsets, units and result meanings.
