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

The **resident core** executes functionality, including work continuing without an attached frontend, and accesses retained information. A **frontend** presents functionality and state, forwards requests to run functionality, edits and replies, and renders results and interactions from the core. Closing a frontend leaves the running core and its work in place. A frontend can attach again or offer to launch the core if it has stopped.

The companion presents selected everyday functionality and outcomes. The dashboard provides direct access to author, run and inspect Operations and Routines. They are different views of the same application, not two identical catalogues of functionality. The diagram describes their roles without requiring separate frontend processes or a particular companion UI design.

The boxes outside escorIA are resources. An Operation can use an ordinary file, a system API, an executable, a script, or a particular computational implementation. Common functionality has the same semantics across supported operating systems. Individual Operations can expose platform-specific facilities. An OS facility can itself be exposed as an Operation or used by one.

### Callable functionality

```mermaid
flowchart LR
    Routine[Routine]
    Operation["Operation, including Routine"]
    Routine -->|Is an| Operation
    Routine -->|"Code calls as needed"| Operation
```

| Concept | Definition |
|---|---|
| **Operation** | Callable functionality exposed by escorIA. Each Operation defines the inputs and outcomes its caller needs. Built-in Operations come with the application. They can use ordinary software, existing programs or computational techniques. |
| **Routine** | A Routine is a specialization of Operation composed of Operations, including other Routines. The dashboard provides the surrounding class structure so the owner can write and edit the body of its execution method in the ordinary host language, without writing the complete class. The Routine's code can be saved, reopened and edited. Its class is imported into escorIA; once installed, the Routine is available like a shipped Operation. |
| **Composition** | A Routine uses ordinary host-language code, including calls, variables, branching and repetition, to invoke other Operations as needed and use their results. |
| **Call** | Invoking an Operation is a call, whether initiated by the owner or from Routine code. The mechanism for accessing Operations and passing inputs and results remains open. |

**Stack-specific choices.** The Routine host language, concrete class and method signatures, how Operation references are made available to Routine code, and how Routine classes are loaded. Calls, arguments, returned values and control flow follow the selected language's ordinary programming semantics. Applying edits may require reloading classes or restarting the application.

### Execution, information and interaction

Results retained from one execution can be used by later Operations. Earlier computation can therefore improve a later outcome without placing all of its cost in the interaction that needs it.

The core can continue executing Operations while the frontend is closed. How execution starts beyond direct calls remains open.

When a Routine needs owner input, its editable code calls an Operation to request it and uses the returned answer. The frontend presents the request and relays the answer to that call. Unrelated work can continue while an answer is pending.

Retained information is ordinary application or owner-managed data. Files can remain ordinary files. A producer and consumer use representations appropriate to their functionality. A later Operation can use relevant data without reconstructing an earlier conversation or computation. Reattaching to a running core and restarting a stopped core are different cases. Recovery of interrupted execution is a distinct design question.

**All Operation inputs and outputs are inspectable**, including values exchanged inside a Routine. The owner can inspect actual effects and execution measurements. Routine authors can expose additional values through ordinary logging.

### Computation and resource availability

Operations can use ordinary software and specific computational techniques for comparing, selecting, extracting, judging against a criterion or reformulating. A technique can be implemented with rules, algorithms, statistics or models. A Routine can compose these contributions through Operations.

Different implementations can serve the same role where their contracts fit. Different Routines can also reach the same purpose through different compositions. Narrowing a set of options and selecting from the resulting set are distinct contributions. Replacing the technique used to select and changing how a Routine obtains the options are distinct experiments.

A supported GPU can be used by implementations that benefit from it and fit the available resources. CPU-only machines can run ordinary Operations and computational implementations feasible on the CPU. A simpler technique may supply the contribution where it fits. The dependent functionality handles unavailable implementations or failed attempts under its own contract. Keep the core and unrelated functionality available when computation fails. Compatible Operations can reuse a computational resource where the implementation supports it. Device selection, model residency, resource limits and retry policy depend on the actual implementations.

### Authority, security and correctness

- **Authority.** Each Operation defines the meaning of its outcomes. The calling functionality determines how it uses a result. The owner governs the available functionality and the behaviour it runs.
- **Security.** Execution uses the owner's existing OS permissions. Owner-authored code and programs, scripts or Routines the owner chooses to run are trusted on that choice. 
- **Correctness.** escorIA itself does not certify the semantic correctness, authority or integrity of information. Particular Operations or compositions may check or interpret information as part of their functionality. Successful execution can produce an incorrect answer. The actual result is inspectable. Each Operation decides how to handle unusable results and failed attempts.
