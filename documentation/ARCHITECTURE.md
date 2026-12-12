# escorIA — Architecture decisions

escorIA is an ordinary Java application with a resident Core and independent interfaces. Its foundation can start, support authoring and run owner-written Routines with any computational repertoire, including an empty developer-authored repertoire. The repertoire grows by adding useful Operations. Individual features use the Operations they need.

## Core and interfaces

The Core runs on its own and keeps working when interfaces close. The JavaFX Dashboard supports direct use, authoring, configuration, activity and experimentation. The Companion uses a JavaFX window with configurable transparency and always-on-top behaviour for everyday assistance. Other interfaces can connect to the same Core.

Dashboard and Companion use local TCP/JSON when they need the running Core's functionality or state. The communication code uses data-transfer objects at that process boundary. Within a process, code uses ordinary Java objects and calls.

The Dashboard can edit saved Routines, settings and retained information and read logs through ordinary file access, including when the Core is stopped. It can compare approaches and retain or analyse experimental results locally. It can call the Core when it needs an Operation's contribution. Each part of the application can use the owner's computing environment directly.

Java 25 and JavaFX are the selected foundation. The Maven modules express these responsibilities.

| Module | Responsibility |
|---|---|
| `core` | Resident execution, available Operations and Routines, and `CoreServer`. |
| `local-protocol` | Shared TCP/JSON communication, including `CoreClient` and `LocalProtocol`. |
| `dashboard` | Direct use, authoring, configuration, activity and experimentation. |
| `companion` | Everyday assistance and interaction. |

## Operations and Java Routines

An Operation exposes a useful contribution, often a computation, that escorIA can run, inspect or combine with other work. An abstract `Operation<I, O>` defines `O execute(I input)` using ordinary Java reference types, including collections, classes and records where the contribution needs them. A family is an interface for implementations that make the same functional contribution and agree on the meaning of the inputs and results. For example, a choice family can have lexical, embedding or language-model implementations when each solves the same selection task. An Operation can also stand on its own.

A Routine is an Operation. The owner edits the raw Java body of its execution method. It can call other Operations or Routines through ordinary Java references, and it can do its work entirely with ordinary Java. The Dashboard saves the source. When the Core starts, it builds the saved source and loads the resulting Routines.

A developer adds an Operation by writing a Java class, implementing the family interface where applicable, and rebuilding. Assemble objects with ordinary constructors, factories or builders as the code needs. The Core starts with the available objects. An additional implementation can be made available without edits to unrelated Core, frontend or protocol code. Callers can choose an implementation directly. Preference-based or automatic selection can be added through ordinary Java, such as a family method or a helper, where its use warrants it.

## Supporting Java code

The Core, interfaces, Operations and Routines use the JDK, libraries and OS directly. File access is an example of ordinary Java that a Routine can perform or share through a helper. The escorIA Developer Toolkit is an optional documented Java library of reusable methods, available to developers and Routine authors. The Routine editor provides access to its public API documentation and to available Operations and family contracts. Shape helpers and their packaging around actual reuse. Routine authors and Operation developers can call the same helpers. Examples include reading a document or preparing an image for a computation.

## Work and inspection

Ordinary Java concurrency lets work proceed independently. Code that needs an answer can use a helper and the appropriate I/O surface. The answer reaches the work that asked while unrelated work continues.

Use ordinary Java logging to record actual Operation inputs, results, elapsed time and exceptions, including nested Operations. The Dashboard can read the logs and ask the Core for live activity. Helpers can log what is useful for their own work.

[Stage 1 and Stage 2](../STAGE-1.md) set the delivery commitments. A small useful set of Operations and Routines can exercise the foundation, and a versatile initial repertoire is part of Stage 1 delivery.
