# Callable model

An **Operation** exposes an independently useful capability of escorIA. It is an ordinary Java object with a callable method and meaningful input and result types. Built-in Operations are selected and implemented as part of application development. An Operation is not a replacement for a Java method, a standard library, a program or an OS API. The application does not require code to become an Operation in order to use it.

A **family** is an ordinary Java contract for interchangeable implementations of the same functional contribution. It exists when substitution has meaning, not for every class or technique. The input and outcome describe the contribution; the algorithm, model, resource and configuration belong to the implementation. A standalone Operation needs no family. Different methods may give different answers without changing the meaning of the call.

A **Routine** is an Operation authored by the owner at runtime. The owner writes the raw Java execution-method body in the dashboard. It may contain any ordinary Java code, call libraries and OS APIs, read and write information, and invoke other Operations (including Routines). It need not invoke any other Operation. Once installed it is the same kind of callable Java object as a built-in; a Routine may implement an existing family. The distinction is how it was authored, not another runtime abstraction.

Use ordinary Java references, method calls, values, objects, control flow and dependencies. A caller chooses a concrete Operation or a compatible family implementation (including an owner preference). A failed call does not imply automatic substitution. Retained information is ordinary data, accessible to the code that uses it.

The common call boundary makes actual explicit Operation calls inspectable, including nested calls and their inputs, outputs, failures and elapsed time. Ordinary code inside an Operation or Routine is not independently intercepted. Additional information can be logged by the code itself. No additional application permission system is required.

The [Java design](CALLABLES-TECHNICAL.md) specifies the small common mechanism. The [initial repertoire](INITIAL-REPERTOIRE.md) selects useful capabilities, not the architecture.
