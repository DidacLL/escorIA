# Core and local communication

Build from the repository root with `mvn compile`. Run `org.escoria.core.Main` with the core module's Maven runtime classpath, for example using a Java IDE. An installed distribution and bundled runtime are not yet provided.

The Core is an independent Java application. `Main` starts it and its local TCP server. The first command-line argument optionally selects the port; the default is `47831`. Java logging is configured to append to `~/.escoria/escoria.log`, or to `escoria.log` in the directory selected by `escoria.home`. Operation authors decide what to log.

## Operations and Java source

An Operation is an ordinary `Operation<I, O>` object. Its `execute` method accepts and returns Java values. Java code can construct Operations, call them and compose them directly; it does not need the Core or JSON to make those calls. `FooOperation` is a small example.

At startup the application compiles Java source files beneath `~/.escoria/java` with the standard Java compiler. The `escoria.home` system property changes the application-data directory; for example, `-Descoria.home=/path/to/data` uses `/path/to/data/java` for source. Files remain ordinary editable source. The compiler's own output is written to the ordinary log. Compiled class files are written to `~/.escoria/target/classes` (under `escoria.home` if set), which other application processes can also access. That directory contains generated compiler output; previous generated class files are cleared when the source is rebuilt, while source remains separate. Successfully compiled classes and the shipped classes are placed on the same application classpath. ClassGraph discovers concrete Operation classes on that classpath without constructing them. Source changes are used on the next Core start.

The runtime must include the Java compiler and the ZIP filesystem provider for JAR dependencies. A bundled runtime can include these modules; a separate full JDK installation by the owner is not required. Packaging that runtime is part of the later distribution work.

## Execution and frontends

`Core` holds constructed objects and tracks their independent executions. When a local caller requests an Operation class, `CoreServer` constructs it using its public no-argument constructor, keeps the object in the Core and calls `execute` on a worker. Java code can instead construct and call objects itself using any constructor. A separate call is tracked separately; closing a frontend does not interrupt it.

`CoreClient` sends and receives Java DTOs. The connection carries one UTF-8 JSON request and response per line; JSON conversion happens at the TCP boundary. The request actions are `operations`, `execute`, `execution` and `executions`. An Operation's class name identifies it to a remote caller; the DTO also supplies its input and output types and implemented Java interfaces. The result is a Java value. `CoreClient.convert` can convert a returned value to the Java type expected by a caller.

The DTO definitions are in `LocalProtocol`. For `execute`, set `operation` to the discovered class name and `input` to the Java input value; the response value is the execution id. For `execution`, set `execution` to that id. `executions` lists the tracked executions. Each execution reports `running`, `completed` or `failed`, with its result or failure stack trace when available. `operations` returns class names and Java type names; it does not currently describe the fields of input and output types. The description is currently always null.

An active frontend calls `CoreClient.register` and keeps the returned socket open. Its event listener receives messages from the running Core. Closing the socket unregisters that frontend. Any local client can publish a typed event using `CoreClient.publish`.

`Toolkit.requestText(text)` is an optional asynchronous function for asking for text through active frontends. It returns a `CompletableFuture<String>`. Frontends receive a `text` event and can call `CoreClient.answer` with its id. The first answer completes that request; an `answered` event informs registered frontends. A request still awaiting an answer is sent to a frontend when it registers, including after reconnecting. Other interactions may use Java, OS facilities or libraries directly; this function is not mandatory for Operations.

Live executions and pending interactions belong to the running process. This contribution does not restore them after the Core itself stops.

Completed execution futures and constructed Operation instances currently remain in memory until the Core stops; there is no removal or retention policy. A text event's id identifies the question for answering, but the event does not identify the execution that requested it.
