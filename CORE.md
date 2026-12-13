# Resident Core and local protocol

Build with a JDK 25 and Maven: `mvn test`. The two modules are `core` and `local-protocol`.

Run `org.escoria.core.Main` with the core and local-protocol classes and Jackson dependencies on the classpath. Its first argument is the data directory (default `escoria-data`); the second is the TCP port (default `47831`, or `0` for an ephemeral port printed at startup). Run it independently of any frontend. The `scripts/verify_core.py` script demonstrates startup with local Maven-cached Jackson jars and exercises separate client processes after the build. `mvn test` also runs the Core tests.

`Operations.create()` constructs the built-in Operations. Add a Java class extending `Operation<I,O>` and construct it there. Its public `execute` method accepts and returns ordinary Java objects. Other Operations can construct and call it directly. The example `FooOperation` is only a development fixture. Registered objects may be called concurrently; their authors should account for mutable shared state.

Save Java source under the data directory's `routines` directory. At startup the JDK compiler compiles the source, then the Core instantiates concrete `Operation` subclasses with accessible no-argument constructors. Sources can use ordinary Java and call Operations directly. Sources are compiled together so they can refer to each other; if compilation fails, independent files are also attempted. A Routine that cannot be registered is reported without stopping unrelated Operations. The source remains untouched, and `routine-diagnostics.txt` contains compiler and instantiation diagnostics. Changes take effect on restart. The runtime classpath is available to the compiler. `routine-classes` is generated and rebuilt at startup.

Code executing on the Core's execution thread can call `Owner.ask(String)` to wait for an answer. Questions belong to individual executions. Other executions continue while an answer is pending. This helper is available on the execution thread, including ordinary nested calls; code that starts its own threads must arrange its own interaction context.

Java's standard logging is available to application code. The Core appends to `core.log` in the data directory; code chooses what it logs. Retained information is ordinary data managed by the code that uses it, separate from this log.

## Protocol

The server listens on loopback. `CoreClient` in `local-protocol` opens one connection per request and returns a response; a frontend can reconnect at any time. The wire format is one UTF-8 JSON object per line in each direction. Requests have `action` and optional `operation`, `execution`, `question` and `value` fields. Responses have `ok`, `data` and `error` fields. Actions:

| Action | Fields | Response data |
| --- | --- | --- |
| `operations` | | Available class IDs and declared input/output Java types |
| `execute` | `operation`, `value` | Execution ID; execution proceeds independently |
| `executions` | | Current and completed executions for this Core process |
| `execution` | `execution` | Status, timestamps, result or error |
| `questions` | | Pending question IDs, execution IDs and prompts |
| `answer` | `question`, `value` (string) | Confirmation |

Frontends can poll activity and questions. JSON conversion occurs at the boundary, with Jackson converting the input to the declared Java type and the returned value back to JSON. Records and ordinary Jackson-compatible Java values can be used. Discovery returns each Operation class name and its declared input and output Java types. The Dashboard and presentation of those types remain future work. Execution records in memory are distinct from the persistent log and do not survive a Core restart.
