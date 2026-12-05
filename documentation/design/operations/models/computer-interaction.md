# computer-interaction: public type model

Package: escoria.callable.computer. Owning specification: [computer-interaction](../computer-interaction.md). [Notation and model index](../TYPE-MODELS.md). The diagrams show the public records, enums and concrete family interfaces. Contract notes express selected semantic constraints; complete declarations and contracts remain in the owning specification.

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
note for ApplicationRef "kind and identity identify the actual launch target, not its display name."
~~~

Discovery returns a snapshot of known candidates. Distinct references may share a display name; duplicate references are deduplicated. A caller selecting an alternative uses its original reference for launch. LaunchReceipt and DispatchReceipt record dispatch, not successful target behaviour. See [application discovery and launch](../computer-interaction.md#application-discovery-and-launch) and [open file and URI](../computer-interaction.md#open-file-and-uri).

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
note for ProgramResult "Completion, optional exit code, process liveness and capture flags have distinct meanings."
~~~

Interpret stdout and stderr only with the completion, exit and capture conditions appropriate to the caller's purpose. A nonzero process exit is an actual result rather than an IPC error. See [run specified program](../computer-interaction.md#run-specified-program).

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
note for ClipboardText "Absent text is distinct from a present empty string."
~~~

Screen acquisition produces an actual BufferedImage; image identity, dimensions and pixels are not represented by the screen-region coordinates alone. See [clipboard and explicit image acquisition](../computer-interaction.md#clipboard-and-explicit-image-acquisition).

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
note for SystemObservation "Values describe the observation, not guaranteed subsequent system state."
~~~

Process identity, timestamps and optional observations retain their actual availability. Volume problems and screen problems distinguish unavailable observations from real values. See [process and system observations](../computer-interaction.md#process-and-system-observations).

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
note for OwnerChoice "selectedIndex is absent or a zero-based index into the supplied alternatives."
~~~

Duplicate labels remain distinct alternatives. owner.choose interprets the String returned by the observed owner.ask call; an unresolved choice is an ordinary result. The caller maps the index back to the original object. See [owner answer and choice](../computer-interaction.md#owner-answer-and-choice).

The [callable catalog](../CATALOG.md) associates the actual registered IDs with these types and families. The owning specification defines behavioral contracts, settings, direct representations, initial implementation choices and verification fixtures. See the [cross-domain information model](../../INFORMATION-MODEL.md#cross-domain-semantic-associations) for the meaning of identities, source associations and retained representations.
