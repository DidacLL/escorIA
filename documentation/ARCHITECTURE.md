# escorIA — Architecture

### System boundary

```mermaid
flowchart LR
    Owner[Owner]
    subgraph PC["Owner's computer"]
        subgraph App["escorIA"]
            subgraph Surfaces["Owner-facing presentation"]
                Companion["Companion: selected everyday functionality (Stage 2)"]
                Dashboard["Dashboard: author, run and inspect (Stage 1)"]
            end
            Core[Resident core process]
            Operations["Operations, including Routines"]
            Companion <-->|"Local IPC"| Core
            Dashboard <-->|"Local IPC"| Core
            Core -->|"Executes"| Operations
        end
        Env["OS facilities, files, applications and scripts"]
        Information["Retained information"]
        Compute["Ordinary software and optional computational techniques"]
        Operations <-->|"Access and effects"| Env
        Operations <-->|"Read and write"| Information
        Operations <-->|"Inputs and results"| Compute
    end
    Owner <-->|"Everyday interactions"| Companion
    Owner <-->|"Construction and inspection"| Dashboard
```

The **resident core** runs the Java Operation instances, including Routines, while work may continue without an attached frontend. Their code reads and writes retained information as needed. A **frontend** presents functionality and state, forwards requests to run functionality, edits and replies, and renders results and interactions from the core. Closing a frontend leaves the running core and its work in place. A frontend can attach again or offer to launch the core if it has stopped.

The companion presents selected everyday functionality and outcomes. The dashboard provides direct access to run and inspect Operations and to author Routines. They are different views of the same application, not two identical catalogues of functionality. The diagram describes their roles without requiring separate frontend processes or a particular companion UI design.

The boxes outside escorIA are resources. An Operation can use an ordinary file, a system API, an executable, a script, or a particular computational implementation. Common functionality has the same semantics across supported operating systems. Individual Operations can expose platform-specific facilities. An OS facility can itself be exposed as an Operation or used by one. escorIA is cross-platform by design; Windows is the first implementation and verification platform for OS-specific functionality, not a dependency of the common application. Keep platform facilities and computational techniques in the code that uses them. Replacing a technique or library is an ordinary implementation change; a compatible implementation preserves the callable contract.

### Callable functionality

```mermaid
flowchart LR
    Routine[Routine]
    Operation["Operation, including Routine"]
    Routine -->|Is an| Operation
    Routine -->|"Code calls as needed"| Operation
    Family["Operation family contract"]
    ImplA["Implementation A"]
    ImplB["Implementation B"]
    Family -.->|"Refines callable contract"| Operation
    ImplA -->|"Conforms to"| Family
    ImplB -->|"Conforms to"| Family
```

| Concept | Definition |
|---|---|
| **Operation** | Callable functionality exposed by escorIA. Each Operation defines the inputs and outcomes its caller needs, at the granularity appropriate to its purpose. Built-in Operations and public family contracts are developed and shipped with the application. They can use ordinary software, existing programs or computational techniques. |
| **Operation family** | A common callable contract for Operations providing the same kind of contribution, defining applicable inputs and the form and meaning of outcomes. Different implementations can coexist and satisfy the same family contract using different techniques. A family does not prescribe its implementations. |
| **Routine** | A Routine is a specialization of Operation composed of Operations, including other Routines. The owner edits only the raw Java body of its overridden execute method. The dashboard supplies the surrounding class and all boilerplate; the body executes like a shipped Routine in the same Java environment. The Routine's code can be saved, reopened and edited. The generated class is compiled and loaded into escorIA; once installed, the Routine is available like a shipped Operation. |
| **Composition** | A Routine uses ordinary host-language code, including calls, variables, branching and repetition, to invoke other Operations as needed and use their results. |
| **Call** | Invoking an Operation is a call, whether initiated by the owner or from Routine code. Routine calls pass ordinary Java values and return ordinary Java results through the shared callable API. |

**Selected implementation.** [CALLABLES-TECHNICAL.md](design/CALLABLES-TECHNICAL.md) defines the Java classes, typed lookup and compilation/loading. [APPLICATION-TECHNICAL.md](design/APPLICATION-TECHNICAL.md) defines the resident core and frontend exchanges. Stage 1 activates edited Routines by core restart.

### Execution, information and interaction

Results retained from one execution can be used by later Operations. Earlier computation can therefore improve a later outcome without placing all of its cost in the interaction that needs it.

The core can continue executing Operations while the frontend is closed. Use ordinary programming, runtime and OS facilities to establish the required execution behaviour. The Stage 1 dashboard starts calls directly; a Routine can use ordinary code and OS facilities to establish the work it needs. Stage 2 selects the companion's behaviours.

When a Routine needs owner input, its editable code calls an Operation to request it and uses the returned answer. The frontend presents the request and relays the answer to that call. Unrelated work can continue while an answer is pending.

Retained information is ordinary application or owner-managed data. Files can remain ordinary files. A producer and consumer use representations appropriate to their functionality. A later Operation can use relevant data without reconstructing an earlier conversation or computation. Stage 1 uses ordinary files. Reattaching to a running core preserves its work; restarting a stopped core loads saved information and source, not interrupted Java calls.

**All actual Operation inputs and outputs are inspectable**, including calls inside a Routine. Ordinary logs shown in the dashboard may provide this, together with execution measurements and effects reported by Operations. escorIA does not inspect arbitrary owner-authored code or infer its side effects. Routine authors may log additional values.

### Computation and resource availability

Operations can use ordinary software and specific computational techniques for comparing, selecting, extracting, judging against a criterion or reformulating. A technique can be implemented with rules, algorithms, statistics or models. A Routine can compose these contributions through Operations.

Different implementations of a family can serve the same callable contract: for example, a chooser may use regex, embeddings, a small model or an LLM, provided each satisfies the chooser contract. The owner can select an available implementation or express a preference. Different Routines can also reach the same purpose through different compositions. Narrowing a set of options and selecting from the resulting set are distinct contributions. Replacing the technique used to select and changing how a Routine obtains the options are distinct experiments.

A supported GPU can be used by implementations that benefit from it and fit the available resources. CPU-only machines can run ordinary Operations and computational implementations feasible on the CPU. A simpler technique may supply the contribution where it fits. The dependent functionality handles unavailable implementations or failed attempts under its own contract. Keep the core and unrelated functionality available when computation fails. Compatible Operations can reuse a computational resource where the implementation supports it. The [selected implementations](design/operations/README.md) own their concrete resource use and failure behaviour.

### Authority, security and correctness

- **Authority.** Each Operation defines the meaning of its outcomes. The calling functionality determines how it uses a result. The owner governs the available functionality and the behaviour it runs.
- **Security.** Execution uses the owner's existing OS permissions. Owner-authored code and programs, scripts or Routines the owner chooses to run are trusted on that choice. 
- **Correctness.** escorIA itself does not certify the semantic correctness, authority or integrity of information. Particular Operations or compositions may check or interpret information as part of their functionality. Successful execution can produce an incorrect answer. The actual result is inspectable. Each Operation decides how to handle unusable results and failed attempts.
