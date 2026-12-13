# Core and local communication

Build and run the Java 25 verification from the repository root with `mvn test`. The integration tests run an independent Core process and use a separate Java client. Start `org.escoria.core.Main` with the core module's runtime classpath (for example, from a Java IDE). Its optional first argument selects the loopback TCP port; the default is `47831`. An installed distribution and bundled runtime are not yet provided.

The Core is the resident application. Java code inside it can construct, compose and call Operations directly, or use `Core.execute(operation, input)` to run and track independent work without a frontend. Each Operation is an ordinary `Operation<I, O>`; `execute` receives and returns Java values. `FooOperation` is a small example. Developers decide what their code logs; Java logging appends to `escoria.log` in the application data directory.

## Available Operations

At startup ClassGraph discovers concrete, publicly accessible Operation classes with public no-argument constructors. These are the classes offered for direct invocation: input is supplied to `execute`, and the Core constructs an instance when requested. Ordinary Java code can also construct and call other classes normally. Newly compiled Routines become available on the next Core start; they are not recompiled at startup.

`Core.operations()` and the `operations` request return the class name, input and output Java type names, immediate properties, and implemented interfaces. Properties describe the existing Java contract; they are not a separate type system. The optional description is currently null. Consumers can inspect the Operation source and Java documentation for the meaning of its input and result; for example, `FooOperation` takes a `String` and returns a greeting. Nested DTO presentation and per-Operation documentation beyond the Java source are not generalized by this contribution.

## Routine authoring

The Core retains an editable Routine as its fully qualified class name, input and output Java types, optional implemented interfaces, and raw `execute` body. The body receives its input in a variable named `input`. Use fully qualified names where a type is outside `java.lang` or the Routine's package. `saveRoutine` stores this information in the application data directory under `routines`; it does not need a `.java` file. `routine` and `routines` recover the saved declaration and list its names. Saving and compilation are separate, so code remains editable even when it fails to compile.

`compileRoutine` constructs the surrounding ordinary Java class in memory and compiles it in the Core, returning the compiler's diagnostics. The lower-level `compile` request also accepts a class name and complete Java source. Class files are written to `target/classes` under the application data directory and loaded on the next Core start. They are not rebuilt on every restart. The directory defaults to `~/.escoria`; `-Descoria.home=/path/to/data` selects another location. The runtime must include the Java compiler and ZIP filesystem provider. A future bundled runtime can provide these without a separately installed JDK.

## Local consumers and interaction

`CoreClient` and `LocalProtocol` use Java DTOs. The connection carries UTF-8 JSON at the process boundary; Operations and local callers use ordinary Java values. `operations`, `execute`, `execution`, `executions`, `routines`, `routine`, `saveRoutine`, `compileRoutine`, `compile` and `reply` are the request actions. `execute` supplies the class name and input, and returns an execution id. `execution` retrieves one execution's state and result or failure; `executions` lists activity without including every result. Completed futures remain available for the lifetime of the Core; completed Operation instances are not retained solely for tracking. No long-term result retention policy is imposed.

A frontend calls `CoreClient.register` and keeps the returned socket open to receive events. `Toolkit.requestText` is an optional asynchronous Core-side Java helper; it calls the resident interaction facility directly. The frontend responds with `CoreClient.reply(event.id(), value)`. Independent requests have independent identifiers, pending requests are sent when a frontend reconnects, and closing a frontend does not interrupt work. Socket writes use separate frontend writers so a stalled frontend cannot hold a shared communication lock. Other interactions can use ordinary Java, OS facilities or libraries; text is not a mandatory interaction model.

In-progress JVM executions and pending interactions are not restored when the Core process stops. Functionality can retain meaningful information using ordinary Java; automatic continuation across sessions remains a separate decision and is not implemented here.
