# escorIA — Architecture

### System boundary

```mermaid
flowchart LR
    Owner[Owner]
    subgraph PC["Owner's computer"]
        subgraph App["escorIA"]
            UI[Frontend process]
            Core[Resident core process]
            Saved[Saved Routine code and retained information]
            UI <-->|"Bidirectional local IPC"| Core
            Core <-->|"Read and write"| Saved
        end
        Env[OS facilities, owner files, applications and scripts]
        Compute[Computational implementations]
        Core <-->|"Access, actions and events"| Env
        Core <-->|"Inputs and results"| Compute
    end
    Owner <-->|"Controls and interactions"| UI
```

The **resident core** executes functionality, maintains activity, and accesses retained information. A **frontend** presents functionality and state, forwards requests to run functionality, edits and replies, and renders results and interactions from the core. Closing a frontend leaves the running core and its work in place. A frontend can attach again or offer to launch the core if it has stopped.

The dashboard exposes available Operations for execution and inspection and lets the owner author Routines. The companion uses the core functionality required by the behaviours selected for it. The core executes an Operation under the same contract regardless of how it was reached.

The boxes outside escorIA are resources. An Operation can use an ordinary file, a system API, an executable, a script, or a particular computational implementation. Common functionality has the same semantics across supported operating systems. Individual Operations can expose platform-specific facilities.

### Operations and Routines

```mermaid
flowchart LR
    Definition[Saved Routine definition]
    Routine[Routine]
    Operation["Operation, including Routine"]
    Definition -->|Defines| Routine
    Definition -->|Body calls| Operation
    Routine -->|Is an| Operation
```

| Concept | Definition |
|---|---|
| **Operation** | Callable functionality exposed by escorIA. Each Operation defines the inputs and outcomes its caller needs. Built-in Operations come with the application. They can use ordinary software, existing programs or computational techniques. |
| **Routine** | An Operation composed of Operations, including other Routines. The owner can author, save, reopen and edit its definition through the dashboard. A saved Routine can be called directly or used in another Routine without rebuilding escorIA. |
| **Composition** | The Routine body uses ordinary code in the selected language. It uses the language's calls, variables, branching and repetition to decide what runs and how results are used. escorIA makes Operations available to the code and exposes the saved Routine as an Operation. |
| **Direct call** | Run the selected Operation with the inputs it needs. This applies to a built-in Operation or a saved Routine. An ordinary function or method call can implement it. |

An Operation can report a single outcome when its caller needs only one distinction. For a chooser, an explicit unknown, an out-of-range choice and a malformed response can all yield `unknown`. The Routine decides what to do with that result. An Operation can supply fixed configuration or resolve inputs before delegating to shared functionality where compatible contracts make that useful.

**Stack-specific choices.** The Routine language, how its code accesses Operations, how saved code is loaded, and when edits take effect. A reload or restart is acceptable for applying edits.

### Execution, information and interaction

**Within a Routine**, its code can pass a result from one Operation to another. **Between separate executions**, an Operation can retain a result and a later Operation can use it after the producing execution has ended. The producer and consumer can run at different times. This lets computation contribute to a later interaction without putting the full cost on that interaction.

The core can continue executing Operations while the frontend is closed. How execution starts outside a direct request or a call from Routine code remains a design choice.

When functionality needs to communicate with the owner, it determines what to present and how to use any answer. Obtaining an answer can itself be an Operation. The frontend presents the interaction and returns the reply to the originating functionality. Unrelated execution can continue while an answer is pending.

Retained information is ordinary application or owner-managed data. Files can remain ordinary files. A producer and consumer use representations appropriate to their functionality. A later Operation can use relevant data without reconstructing an earlier conversation or computation. Reattaching to a running core and restarting a stopped core are different cases. Recovery of interrupted execution is a distinct design question.

**All Operation inputs and outputs are inspectable**, including values exchanged inside a Routine. The owner can inspect actual effects and execution measurements. Routine authors can expose additional values through ordinary logging.

### Computation and resource availability

A **computational capability** is a contribution with a particular meaning. A chooser selects from supplied options. An extractor supplies items from a source. A reformulation supplies alternative wording. An **implementation** is how the contribution is obtained. An **Operation** is the callable functionality that exposes or uses it.

Different implementations can serve the same role where their contracts fit. Different Routines can also reach the same purpose through different compositions. Narrowing a set of options and selecting from the resulting set are distinct contributions. Replacing the technique used to select and changing how a Routine obtains the options are distinct experiments.

A supported GPU can be used by implementations that benefit from it and fit the available resources. CPU-only machines can run ordinary Operations and computational implementations feasible on the CPU. A simpler technique may supply the contribution where it fits. The dependent functionality handles unavailable implementations or failed attempts under its own contract. Keep the core and unrelated functionality available when computation fails. Compatible Operations can reuse a computational resource where the implementation supports it. Device selection, model residency, resource limits and retry policy depend on the actual implementations.

### Authority, security and correctness

- **Authority.** Each Operation defines the meaning of its outcomes. The calling functionality determines how it uses a result. The owner governs the available functionality and the behaviour it runs.
- **Security.** Execution uses the owner's existing OS permissions. Owner-authored code and programs, scripts or Routines the owner chooses to run are trusted on that choice. Optional external computation can supply results while execution, persistent state and governance remain under the owner’s control.
- **Correctness.** escorIA itself does not certify the semantic correctness, authority or integrity of information. Particular Operations or compositions may check or interpret information as part of their functionality. Successful execution can produce an incorrect answer. The actual result is inspectable. Each Operation decides how to handle unusable results and failed attempts.
