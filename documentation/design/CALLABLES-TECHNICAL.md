# Java callable implementation

The resident core is an ordinary Java 25 application. Keep the callable mechanism independent of the repertoire. Its only special responsibilities are discovering/resolving exposed functionality, installing owner-authored Java bodies and observing explicit calls. Ordinary Java does everything else.

## Operation

Use one generic abstract Operation class with an ordinary execution method and one common final call method. The latter records entry, invokes the actual method, records return or failure and elapsed time, and returns or propagates the actual outcome. Use the existing observation functionality, not a second invocation engine. No empty Routine subclass, parallel OperationCall interface, custom Callable equivalent, generic RuntimeBindings or lookup abstraction is needed.

An Operation has its ordinary dependencies, supplied through its constructor as appropriate. The base has only its identity and the actual observation dependency. An Operation that needs another Operation can receive its reference directly; one that needs dynamic selection can use the core's concrete catalogue. The catalogue is a collection of actual registered objects. A family is an ordinary Java interface declaring its specific callable signature. The inherited final call method satisfies a compatible interface. No generic family-superinterface or special runtime family representation is required.

Keep the callable class, family contracts, ordinary value types and implementations in the core module. A separate callable-api artifact was introduced to support abstract bindings; it is not required for owner-authored code compiled against the same core and libraries. Preserve useful package names where appropriate, not redundant types. The frontend communicates with the core, not its Java object model.

Use existing Java types directly: strings, numbers, arrays, collections, Path, BufferedImage and ordinary objects. Create a record or class only for meaningful domain data that needs it. Do not wrap a single argument or result simply to make every signature look alike. A compound argument can use an ordinary record when the fields belong together. No universal request, result, score, identity, status or validation machinery.

## Catalogue and invocation

Register each deliberately exposed built-in instance with a stable ID, display name and its actual input/output declaration. The same catalogue includes installed Routines. The small amount of discovery and direct-input metadata belongs to the registration, not to parallel runtime descriptors. Use the actual Java types, including ordinary generic types where necessary for frontend input conversion. The catalogue provides direct lookup by ID and typed lookup of an existing family interface using ordinary Java Class.cast or an equivalent localized checked cast. The saved preferred ID is resolved against the same collection. Explicit selection overrides a preference. A missing or incompatible reference is an ordinary lookup failure; no implicit retry or fallback.

In-process invocation is a normal Java method call on the resolved object. Direct frontend invocation converts its actual supplied argument once, using Jackson and ordinary type-specific conversion only where necessary, then calls the same object. There is no serialization between Java calls, separate Routine dispatcher, general type system or dynamic proxy.

## Owner-authored Java

Save a stable ID, name, callable declaration and the exact Java body as ordinary text/JSON. The editor lets the owner select an existing family or declare the input and result using available Java types. The surrounding class declaration, constructor and execute signature are generated from that declaration; the body is not interpreted or rewritten. Generated classes extend Operation directly and implement the chosen family if any. The generated class can receive the actual catalogue as an ordinary constructor dependency. It has access to the same Java facilities, core code and libraries as other code in the resident process, with normal Java visibility rules and OS permissions.

Use the bundled JavaCompiler and a standard child class loader against the actual installed classpath. Keep the saved definition editable if compilation fails and show the actual diagnostics. Startup compilation and restart to apply edits are sufficient. Register a successfully loaded instance in the same catalogue as built-ins. There is no special Routine runtime, sandbox, source validator, artifact integrity subsystem or scripting language. Ordinary compiler/load failures are ordinary errors.

## Invocation and inspection

A top-level invocation belongs to an execution in the resident core. A thread-local scope is sufficient to relate synchronous nested Operation calls to their parent; independent executions remain independent. Record actual input, result or exception, executed declaration, elapsed time and explicit log/effect messages. The declaration identifies the actual observed value for later inspection, even after a Routine is edited. Use ordinary logging and appropriate representations of values. Do not observe every method, helper, Java statement or filesystem action, and do not require a separate Operation merely to log an intermediate value. Logging failures must not replace the actual computation outcome.

Owner replies use the core's existing interaction facility through a deliberately exposed owner-input Operation. A waiting call must not block unrelated work. Retained data is read and written directly by the code, with no compulsory persistence abstraction.

Verify direct and nested Java calls, family substitution, raw owner code using ordinary Java APIs, save/reopen/compile/restart, actual observations and independent execution. Verify the installed compiler and actual classpath. The [application design](APPLICATION-TECHNICAL.md) covers the real process and frontend boundary.
