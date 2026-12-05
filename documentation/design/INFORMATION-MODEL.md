# Stage 1 information model

The application combines ordinary Java values, wire representations, retained information and observations of actual calls. They have different semantics and lifetimes. Sources: [application technical design](APPLICATION-TECHNICAL.md), [callable technical design](CALLABLES-TECHNICAL.md), [domain contracts](operations/README.md). This view does not prescribe a database or new persistent classes.

## Logical identity model

~~~mermaid
classDiagram
direction TB
class Registration {
    <<logical>>
    operationId
    name
    description
    inputType
    outputType
    family
    availability
}
class SavedRoutine {
    <<persisted JSON>>
    routineId
    displayName
    declaration
    body
}
class FamilyPreference {
    <<saved setting>>
    family
    chosenCallableId
}
class Execution {
    <<inspection view>>
    executionId
    operationId
    startedAt
    state
    endedAt
}
class CallObservation {
    <<inspection view>>
    executionId
    callId
    parentCallId
    operationId
    actualInput
    actualResultOrFailure
    elapsedNanos
}
class Effect {
    <<log record>>
    description
}
class Interaction {
    <<live pending>>
    interactionId
    executionId
    callId
    operationId
    prompt
}
class RasterFile {
    <<actual PNG>>
    originalDimensions
}
SavedRoutine ..> Registration : loaded at startup
FamilyPreference ..> Registration : chosen ID
Execution "1" --> "0..*" CallObservation : executionId
CallObservation "0..1" <-- "0..*" CallObservation : parentCallId
CallObservation "1" --> "0..*" Effect : associated
Interaction ..> CallObservation : originating live call
CallObservation ..> RasterFile : actual raster reference
Execution ..> Registration : invoked ID
~~~

These are logical records/projections, not a prescribed set of Java classes. Parent identity is the actual immediately enclosing installed call where known; a missing parent does not establish a causal link. An effect is an explicitly reported description, not complete observation of arbitrary external changes. Historical registration references do not require a live registration. Saved Routine ID is independent of the generated class name. An execution may exist before logging starts or where logging fails. Explicit retained data has no mandatory association to inspection history.

| Identity | Scope and semantics |
|---|---|
| Request id | Connection-local response correlation; responses may complete out of order. |
| Operation ID | Unique callable registration, used for discovery and lookup. |
| Routine ID | Stable saved definition identity, allocated on first save, retained on edit. |
| Execution ID | UUID for top-level work, independent of frontend connection. |
| Call ID | UUID of actual installed call; executionId and parentCallId relate recorded calls. |
| Interaction ID | UUID for outstanding question; first valid reply reaches its originating live call. |
| Candidate/source ID | Caller-supplied request-local identity; map to original values. |
| Path | Actual local OS location, not permanent content identity. |
| ApplicationRef | Actual launchable identity and kind, not display name. |

## Storage and lifetime

| Information | Representation | Writer and lifetime |
|---|---|---|
| Endpoint descriptor | core.json | Core publishes after bind, removes on clean stop; may become stale. |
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

The writable data directory is separate from the installed application image. Ordinary atomic replacement is used where appropriate. No universal retained-result schema, implicit history retrieval or obligatory SQLite database follows from these relationships.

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
| Optional result | Absent/null according to contract | Actual optional value; ordinary absence where allowed, not exception |

Nested calls pass Java values directly. Direct acquisition is not inspection. An invalid direct argument is rejected before the callable; inspection is not a reversible invocation codec. Observation failure does not alter the actual argument or outcome.

## Cross-domain semantic associations

| Composition | Required association |
|---|---|
| Application discovery → choice → launch | Candidate ID or choice index maps to original ApplicationRef; duplicate names distinct. |
| Document acquisition → extraction | SourceRef and request-local TextPart IDs map extracted spans to supplied strings; half-open UTF-16 indices, not file-byte offsets. |
| PDF raster → OCR | Actual raster and dimensions; retain source/page association where needed. |
| Recorded speech → evidence | Speech word times refer to recording; later spans refer to supplied text. |
| Encode → prepared retrieval | Matching representation methods, compatible encoder/preprocessing and roles; scores interpreted under their measure. |
| Fit classifier → later classification | Supplied NbModel counts satisfy classifier semantics; no implicit training repository. |
| Update mean → estimate | MeanState count and exact sum are supplied sufficient statistics. |
| Match or allocate | Returned pair and placement IDs refer to supplied items and constraints. |

See the [public domain type models](operations/TYPE-MODELS.md) and owning domain specifications for exact types, cardinalities, validations, offsets, units and result meanings.
