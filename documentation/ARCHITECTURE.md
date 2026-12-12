# escorIA — Architecture decisions

These decisions establish the application boundaries and extension model after the December 2026 recovery. Detailed foundation design, the toolkit API, the initial repertoire and the corresponding verification design are still pending.

## Operations, families and Routines

An abstract `Operation<I, O>` defines `O execute(I input)`. Both types are ordinary Java reference types, including collections, classes and records with the information the computation needs. A standalone Operation is valid. A family is a Java interface for a functional contribution that interchangeable implementations can provide under the same contract. A family can have any number of implementations. For example, a choice family may have lexical, embedding-based and language-model implementations where they solve the same selection task.

A Routine is an Operation authored by editing the raw Java body of its execution method. It can use other Operations or Routines through Java references and method calls, and can operate entirely through ordinary Java and libraries. The Dashboard saves source edits as Java. Restarting the Core builds the saved source and instantiates the updated Routine.

A developer adds an implementation by writing a Java class, implementing the family interface where applicable, and rebuilding. Construction uses ordinary Java constructors, factory methods or builders as appropriate. Extensions need no changes in unrelated Core, frontend or communication code. The available implementations coexist as ordinary Java objects and callers may select one directly. Preference-based or automatic selection can later be expressed through ordinary Java, such as a family method or a helper. Exact assembly and persistence choices remain open.

The foundation can start, support authoring and run owner-authored Routines without any developer-authored computational implementation. Particular Dashboard or Companion features can use selected Operations. The repertoire can grow independently of the foundation.

## Developer Toolkit

The official escorIA Developer Toolkit is an optional documented Java library of methods and tools with independent practical value. It can help with files, documents, applications, processes, clipboard, images or audio where shared code is useful. Techniques and helpers can use the JDK, other libraries and OS facilities directly. Shared Toolkit methods are ordinary Java methods and need no Operation registration, invocation DTOs or dedicated presentation. The Routine editor provides access to the Toolkit’s public API documentation and to available Operations and family contracts. Its exact API and Maven packaging remain open.

## Application and communication

Java 25 and JavaFX are the selected foundation. The Core is a resident process and can start and run without a Dashboard, Companion or other frontend. Dashboard and Companion are independent frontend processes and can connect to it over local TCP/JSON when they need live functionality or state. Other surfaces can also connect. Inside the Core, calls use Java references and values. DTOs carry data across the process boundary.

| Maven module | Responsibility |
|---|---|
| `core` | Resident application, Operations and Routines. Startup constructs the available objects and loads saved Routines. The Core manages resident work and owns `CoreServer`. |
| `local-protocol` | Shared TCP/JSON communication code, including `CoreClient` and `LocalProtocol`. |
| `dashboard` | JavaFX direct use, authoring, configuration, activity and experimentation. |
| `companion` | Everyday assistance through a JavaFX window with configurable transparency and always-on-top behaviour. |

The Dashboard offers home, activity, configuration and computational experimentation. It can edit saved Routine source, configuration and retained information and read logs through ordinary file access even when the Core is stopped. It can compare approaches and retain or analyse experimental results locally. The Core performs computational work requested through its Operations. All parts can use the owner's computing environment directly.

## Execution and inspection

The Core continues work across frontend disconnection. Ordinary Java concurrency lets unrelated execution continue while work waits for the owner's answer. Code can ask the owner through an ordinary helper using the appropriate I/O surface. Ordinary Java logging records the Operation, actual input and output, elapsed time and exceptions, including nested Operation calls. The Dashboard can display historical logs and query live activity from the Core.

The [Stage 1 and Stage 2 commitments](../STAGE-1.md) describe delivery. A small useful set of Operations and Routines can exercise the foundation independently; the toolkit and repertoire can develop incrementally. The former SDD and its detailed interfaces, settings, catalogue and implementation obligations are [historical evidence](RESEARCH.md#historical-source-index).
