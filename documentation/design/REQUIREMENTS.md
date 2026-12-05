# Stage 1 requirements and use cases

This is a consolidated engineering view of [PRODUCT](../PRODUCT.md), [NORTHSTAR](../../NORTHSTAR.md) and [STAGE-1](../../STAGE-1.md). It does not replace those accepted sources or expand the release boundary. Detailed input semantics, algorithms and presentation belong to the owning specifications; [READINESS](READINESS.md) defines observable verification. Stage 1 establishes a useful, extensible foundation for Stage 2 rather than implementing the final companion.

## System boundary and actors

The owner runs escorIA on a personal computer under their own OS permissions. A Routine author is an owner who writes Java, not a separate administrator role. A contributor changes the distributed software through ordinary software development; this is outside the runtime system. The operating system, installed applications, files and configured computational assets supply resources to Operations. They do not direct the application or act as an obligatory inference service.

~~~mermaid
flowchart LR
    Owner["Owner"]
    Author["Owner acting as Routine author"]
    subgraph System["Stage 1 application"]
        Discover(["Discover and configure callable functionality"])
        Invoke(["Invoke built-in Operation or installed Routine"])
        Inspect(["Inspect actual calls, outcomes, timings and effects"])
        Authoring(["Create, save, reopen and edit Java Routine"])
        Apply(["Activate saved code at core restart"])
        Reply(["Answer a pending interaction"])
        Detached(["Continue execution independently of dashboard"])
        Retained(["Use explicitly retained information in later work"])
    end
    Owner --- Discover
    Owner --- Invoke
    Owner --- Inspect
    Owner --- Reply
    Owner --- Detached
    Owner --- Retained
    Author --- Authoring
    Author --- Apply
    Author --- Invoke
    Invoke -. "may need answer" .-> Reply
    Invoke -. "may save/use data" .-> Retained
~~~

This use-case view is about capabilities, not a menu layout. The author is the same owner with Java skills. A question and data retention are optional behavior of the particular callable, not mandatory steps of all invocations.

## Functional requirements and realization

| Capability required by Stage 1 | Realization | Verification reference |
|---|---|---|
| Resident core and functional dashboard on Windows | Two independent JVM processes, local endpoint, exclusive instance lock and actual JavaFX application | [Application design](APPLICATION-TECHNICAL.md#processes-and-lifetime), [installed acceptance](READINESS.md#installed-windows-acceptance) |
| Discover and invoke useful ordinary and computational Operations | Explicit stable registrations, applicable direct input editors/acquisition, available family implementations | [Callable design](CALLABLES-TECHNICAL.md#registration-references-and-selection), [catalog](operations/CATALOG.md), [dashboard](DASHBOARD.md) |
| Author editable native Java Routine bodies | Saved definition, generated class structure, compiler, class loading and registration; ordinary Java calls | [Routine authoring](CALLABLES-TECHNICAL.md#routine-authoring-and-saved-source) |
| Execute installed Routines directly and from other Routines | Same actual installed callable and final call boundary; typed lookup | [Callable model](STRUCTURAL-MODEL.md#shared-callable-api), [behaviour](BEHAVIOURAL-MODEL.md#2-direct-invocation-and-nested-java-calls) |
| Apply edits after restart | Persist body separately from current class, startup load with diagnostics | [Routine activation](BEHAVIOURAL-MODEL.md#3-routine-source-and-activation) |
| Inspect actual inputs, results, nested calls, measurements and reported effects | Observation at common call boundary; core log, execution list and inspection viewers | [Information model](INFORMATION-MODEL.md), [application inspection](APPLICATION-TECHNICAL.md#actual-call-inspection) |
| Continue independently of dashboard | Core owns execution; frontend reconnects to same process | [Process model](BEHAVIOURAL-MODEL.md#1-launch-attach-and-reattach) |
| Reuse retained information | Explicit data access by functionality, representations selected by producers and consumers | [Retained information](INFORMATION-MODEL.md#storage-and-lifetime) |
| Ask the owner while unrelated work continues | owner.ask private delivery bridge, correlated pending interaction and reply, ordinary nested call | [Interaction](BEHAVIOURAL-MODEL.md#4-owner-interaction-and-concurrent-execution) |
| Configure installed functionality | Owning settings code, available implementations, saved preferences and actual effective values | [Application settings](APPLICATION-TECHNICAL.md#saved-source-settings-and-retained-information), [dashboard configuration](DASHBOARD.md#4-configuration-retained-information-preferences-settings-and-routines) |
| Extend baseline through ordinary development | New implementation and registration; public types and direct acquisition/presentation only where needed | [Extension verification](READINESS.md#integrated-use-and-extension-verification) |

## Detailed owner scenarios

The following cases consolidate the selected behavior; they are not additional shipped Routines. Success means the actual contract is met, including valid absence and observed dispatch where appropriate.

### Discover, select and invoke

**Precondition:** dashboard connected to core. Discovery exposes callable identity, declared types, family where applicable and availability. Owner selects a concrete Operation, installed Routine or family implementation and supplies an input using the applicable editor or structured form.

**Main path:** core resolves target and acquires the declared Java argument; the accepted invocation produces an execution ID; core executes the actual callable; dashboard presents the result and corresponding call details. Direct invocation and nested calls share callable resolution.

**Alternatives:** unavailable implementation, incompatible contract or invalid input yields an informative rejection before execution. A valid computation can return empty selection, false criterion, an ordinary nonzero process exit or a thrown exception, each interpreted under its contract rather than mapped indiscriminately to a failure. For unavailable saved family preference, the owner can change it; there is no silent substitution.

**Postcondition:** actual execution is inspectable where it started; no claimed computer effect beyond what the Operation actually reports. Independently check OS effects where necessary.

### Author and activate a Routine

**Precondition:** owner has access to callable information and knows Java. Select compatible family or declare input/result classes; edit execution-method body, save, close and reopen. The saved code retains its identity and verbatim body. At deliberate restart, core compiles and loads valid saved definitions against the installed classpath. Owner sees loaded state and diagnostics; invokes the installed definition directly or from another Routine.

**Alternatives:** invalid source remains editable and is unavailable after unsuccessful startup load; other valid definitions still load. A save is not automatic live activation. Compiler positions refer to the editable body where available.

**Postcondition:** successfully loaded Routine is an ordinary callable, not an interpreted workflow graph. A previously saved invalid edit is not silently described as installed.

### Inspect execution and compare techniques

**Precondition:** one or more invocations have started. Select an execution, expand its observed nested calls and examine actual inputs, result/failure, timings and explicit effects. Use relevant viewers, including actual raster where a call received one. Compare compatible implementations under the same functional contract and interpret scores under their own measures.

**Alternatives:** an unfinished recorded call from a stopped core has no recorded end; it is not running. A log failure is visible without changing the Java result. An incorrect semantic answer can be a successfully executed computational contribution.

**Postcondition:** inspection supports understanding and controlled experiments. It is not a replayable general execution trace, semantic verifier or record of unreported effects.

### Continue work and answer an interaction

**Precondition:** an execution is running, or a particular Operation requests an owner answer. Close the dashboard; the resident process continues. Start or allow independent work. Reattach to the same core and retrieve current state and pending interactions. Reply using the interaction ID. The first valid answer returns to the originating Java call.

**Alternatives:** invalid answer type or duplicate/unknown ID is rejected; unrelated work continues. On explicit stop or OS termination, interrupted calls and pending questions end; saved source, settings, retained values and recorded inspection survive.

**Postcondition:** frontend lifetime is independent of work lifetime. No automatic replay/resumption is claimed.

### Retain and use information

**Precondition:** a callable produces information useful for subsequent work, such as a fitted classifier, compatible text representations, a numerical mean state or an owner-supplied association. The caller deliberately writes the value and whatever source association its later use needs. A separately started invocation reads and supplies it to the consuming contract.

**Alternatives:** invalid, incompatible or missing retained information is handled by the relevant functionality. A caller may instead recompute. Observation logs are not an implicit information source.

**Postcondition:** later computation uses the retained representation under its actual semantics, independently of prior execution lifetime.

### Configure and extend

Owner settings select available implementations and applicable model/assets or configured applications. Validate settings and distinguish saved/effective values where restart is needed. A contributor adds a built-in using the public callable model and ordinary registration, with focused settings, argument handling and views where necessary. Compatible new members use existing family semantics. Verify direct and nested use, selection, observation and actual effects before documenting availability.

## Quality constraints and evidence

| Constraint | Engineering consequence | How it is assessed |
|---|---|---|
| Local owner control | Use owner permissions and editable data; trusted owner-chosen Java, scripts and programs; no mandatory external inference service | Actual installed operation and settings/retention checks |
| CPU-only suitability | Ordinary and appropriate local computational implementations; optional models and resource-aware native work | CPU-only run, actual resource measurements; no unmeasured minimum hardware promise |
| Functional portability | Keep common Java contracts independent of platform-specific implementations | Compile common API; verify actual first Windows delivery; future OS support requires its own checks |
| Useful autonomy | Work continues without frontend or routine approvals; ask when functionality needs input | Detached execution and concurrent pending-question checks |
| Observability and semantic fidelity | Record actual arguments/outcomes and explicitly reported effects; preserve source and identity semantics | Compare records with actual calls, fixtures, known effects and source offsets |
| Extensibility and maintainability | Ordinary Java composition, focused dependencies and explicit registration | Add a compatible implementation and a new concrete contract, verify direct/nested use |
| Reliable installation | Bundle compiler and required libraries, separate installation and data | Fresh installed launch, runtime compilation and native dependency checks |
| Responsiveness | Do not block FX thread or IPC readers on callable computation; independent work during waits | JavaFX/IPC tests and installed interactions |
| Correctness within contract | Distinguish invalid inputs, execution failure, valid absence, result quality and actual external effects | Domain fixtures and integrated checks; model semantic quality evaluated separately |

Security follows the accepted owner trust model; these requirements do not imply sandboxing arbitrary owner code, automatic confirmation of every action or a universal validation subsystem. Resource suitability and computational quality are empirical questions, not fixed targets inferred from preliminary measurements.

The [verification matrix](READINESS.md) and per-domain fixtures give concrete acceptance evidence. The [Stage 2 boundary](../../STAGE-1.md#stage-2) reserves companion behavior and visual refinement. Do not claim final application functionality from preliminary feasibility witnesses or academic illustrations.
