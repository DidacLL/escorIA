# computer-interaction: public type model

Package: escoria.callable.computer. Owning specification: [computer-interaction](../computer-interaction.md). [Notation and model index](../TYPE-MODELS.md). This view contains all 21 record, enum and concrete family declarations in the accepted Java blocks; registration IDs and standalone signatures are specified in the owning document. The exact Java component types and family bindings are recorded below each diagram. Family interfaces inherit call(I) from OperationCall with the specified type arguments and its throws Exception clause; they do not declare a separate call implementation. Generic fields retain the exact type in the table when simplified in the drawing.

## Application identity and dispatch

~~~mermaid
classDiagram
direction TB
class ApplicationRef {
    <<record>>
    -String kind
    -String identity
}
class ApplicationEntry {
    <<record>>
    -ApplicationRef ref
    -String displayName
}
ApplicationEntry --> ApplicationRef : ref
class ApplicationCatalog {
    <<record>>
    -List~ApplicationEntry~ entries
    -List~String~ incompleteSources
}
ApplicationCatalog --> "0..*" ApplicationEntry : entries
class LaunchReceipt {
    <<record>>
    -ApplicationRef ref
    -OptionalLong startedPid
}
LaunchReceipt --> ApplicationRef : ref
class DispatchReceipt {
    <<record>>
    -String target
}
~~~

| Type | Exact Java component types / binding |
|---|---|
| `ApplicationRef` | `String kind; String identity` |
| `ApplicationEntry` | `ApplicationRef ref; String displayName` |
| `ApplicationCatalog` | `List<ApplicationEntry> entries; List<String> incompleteSources` |
| `LaunchReceipt` | `ApplicationRef ref; OptionalLong startedPid` |
| `DispatchReceipt` | `String target` |

## Program execution

~~~mermaid
classDiagram
direction TB
class ProgramRequest {
    <<record>>
    -Path executable
    -List~String~ arguments
    -Optional~Path~ workingDirectory
    -Optional~String~ stdin
    -String charset
    -long timeoutMillis
}
class CapturedText {
    <<record>>
    -String text
    -boolean complete
    -boolean decodingReplacement
}
class ProgramCompletion {
    <<enumeration>>
    EXITED
    TIMED_OUT
}
class ProgramResult {
    <<record>>
    -long pid
    -ProgramCompletion completion
    -OptionalInt exitCode
    -boolean processAliveAtReturn
    -CapturedText stdout
    -CapturedText stderr
}
ProgramResult ..> ProgramCompletion : completion
ProgramResult --> CapturedText : stdout
ProgramResult --> CapturedText : stderr
~~~

| Type | Exact Java component types / binding |
|---|---|
| `ProgramRequest` | `Path executable; List<String> arguments; Optional<Path> workingDirectory; Optional<String> stdin; String charset; long timeoutMillis` |
| `CapturedText` | `String text; boolean complete; boolean decodingReplacement` |
| `ProgramCompletion` | `EXITED, TIMED_OUT` |
| `ProgramResult` | `long pid; ProgramCompletion completion; OptionalInt exitCode; boolean processAliveAtReturn; CapturedText stdout; CapturedText stderr` |

## Clipboard and screen acquisition

~~~mermaid
classDiagram
direction TB
class ClipboardText {
    <<record>>
    -Optional~String~ text
}
class ClipboardWriteReceipt {
    <<record>>
    -int utf16Length
}
class ScreenRegion {
    <<record>>
    -int screenIndex
    -int x
    -int y
    -int width
    -int height
}
~~~

| Type | Exact Java component types / binding |
|---|---|
| `ClipboardText` | `Optional<String> text` |
| `ClipboardWriteReceipt` | `int utf16Length` |
| `ScreenRegion` | `int screenIndex; int x; int y; int width; int height` |

## Process and system observation

~~~mermaid
classDiagram
direction TB
class ProcessInfo {
    <<record>>
    -long pid
    -Optional~String~ command
    -Optional~Instant~ startTime
    -Optional~Duration~ totalCpuTime
}
class ProcessSnapshot {
    <<record>>
    -Instant observedAt
    -List~ProcessInfo~ processes
}
ProcessSnapshot --> "0..*" ProcessInfo : processes
class SystemRequest {
    <<record>>
    -List~Path~ volumes
    -boolean includeScreens
}
class VolumeObservation {
    <<record>>
    -Path path
    -OptionalLong totalBytes
    -OptionalLong usableBytes
    -Optional~String~ problem
}
class ScreenInfo {
    <<record>>
    -int index
    -int originX
    -int originY
    -int width
    -int height
    -double scaleX
    -double scaleY
}
class SystemObservation {
    <<record>>
    -Instant observedAt
    -String osName
    -String osVersion
    -String architecture
    -int availableProcessors
    -OptionalLong totalMemoryBytes
    -OptionalLong freeMemoryBytes
    -List~VolumeObservation~ volumes
    -List~ScreenInfo~ screens
    -Optional~String~ screenProblem
}
SystemObservation --> "0..*" VolumeObservation : volumes
SystemObservation --> "0..*" ScreenInfo : screens
~~~

| Type | Exact Java component types / binding |
|---|---|
| `ProcessInfo` | `long pid; Optional<String> command; Optional<Instant> startTime; Optional<Duration> totalCpuTime` |
| `ProcessSnapshot` | `Instant observedAt; List<ProcessInfo> processes` |
| `SystemRequest` | `List<Path> volumes; boolean includeScreens` |
| `VolumeObservation` | `Path path; OptionalLong totalBytes; OptionalLong usableBytes; Optional<String> problem` |
| `ScreenInfo` | `int index; int originX; int originY; int width; int height; double scaleX; double scaleY` |
| `SystemObservation` | `Instant observedAt; String osName; String osVersion; String architecture; int availableProcessors; OptionalLong totalMemoryBytes; OptionalLong freeMemoryBytes; List<VolumeObservation> volumes; List<ScreenInfo> screens; Optional<String> screenProblem` |

## Owner interaction

~~~mermaid
classDiagram
direction TB
class OwnerQuestion {
    <<record>>
    -String prompt
}
class OwnerChoiceRequest {
    <<record>>
    -String prompt
    -List~String~ alternatives
}
class OwnerChoice {
    <<record>>
    -OptionalInt selectedIndex
}
~~~

| Type | Exact Java component types / binding |
|---|---|
| `OwnerQuestion` | `String prompt` |
| `OwnerChoiceRequest` | `String prompt; List<String> alternatives` |
| `OwnerChoice` | `OptionalInt selectedIndex` |

The [callable catalog](../CATALOG.md) associates the actual registered IDs with these types and families. The owning specification defines behavioral contracts, settings, direct representations, initial implementation choices and verification fixtures. See the [cross-domain information model](../../INFORMATION-MODEL.md#cross-domain-semantic-associations) for the meaning of identities, source associations and retained representations.
