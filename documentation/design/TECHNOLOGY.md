# Stage 1 technology research

**Status: research only — technology selection pending engineer decision.** This document compares credible implementation choices; it does not prescribe a stack, alter the accepted logical architecture or authorize dependent technical-design work.

Scope: [Architecture](../ARCHITECTURE.md), [callable model](CALLABLES.md), [application model](APPLICATION.md), [Stage 1](../../STAGE-1.md). Windows is the first implementation/verification OS; common behavior must remain portable. The core must run while the dashboard is closed, and the owner edits a native-language Routine method body whose class can be compiled/loaded and called as an ordinary Operation.

## Requirements that discriminate between stacks

- OOP Operations and Routines, with optional family conformance, ordinary method calls, generics where useful, and an authorable native-language method body. The installed Routine must remain callable from other Routines; edit application may require reload or restart.
- An independently resident core and a functional desktop dashboard, connected locally. Parallel unrelated work must continue while an Operation waits for an owner response.
- Windows OS access without making OS-specific APIs part of shared semantics; an implementable path to Linux/macOS. No blanket OS abstraction layer or artificial Operation categories are required.
- CPU-only functionality, with optional native inference/computational implementations. Resource usage includes **application runtime, frontend, compiler, native model memory and competing CPU threads**, not just source-language execution speed.
- A maintainable, owner-controlled local application for one engineer. Owner-chosen code runs with ordinary owner permissions; neither an automatic sandbox nor semantic inspection of arbitrary code is required.

## Language and runtime candidates

| Candidate | Genuine fit | Consequential costs / limitations |
|---|---|---|
| **Java on the JVM** | Strong native OOP contracts and generics; OS-level concurrent platform threads; built-in [Java compiler API](https://docs.oracle.com/en/java/javase/25/docs/api/java.compiler/javax/tools/ToolProvider.html) and [class loading](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/ClassLoader.html); portable JDK APIs and native bindings. | JIT/GC, heap, thread stacks and native libraries consume resources; compiled Routine loading requires packaging `jdk.compiler`, managing classpaths and loader lifetimes. Desktop integration and installers still need platform testing. |
| **Kotlin on the JVM** | Same JVM runtime, threads and native integration; OOP interfaces/classes and generics; concise Routine authoring. | [Kotlin compilation](https://kotlinlang.org/docs/compiler-reference.html) requires separate compiler tooling. [Custom scripting remains experimental](https://kotlinlang.org/docs/custom-script-deps-tutorial.html); ordinary source compilation is distinct from scripting. Compiler dependencies and distribution must be examined for editor-driven Routine compilation. |
| **C# on .NET (JIT runtime)** | Strong OOP, generics and parallel threads; Roslyn can compile source; [AssemblyLoadContext](https://learn.microsoft.com/en-us/dotnet/standard/assembly/unloadability) permits dynamic assembly loading. Windows APIs are well served. | A portable desktop UI still needs an independent choice. Compilation references and assembly lifetimes need management. [.NET Native AOT forbids dynamic assembly loading](https://learn.microsoft.com/en-us/dotnet/core/deploying/native-aot/), so its footprint advantages cannot simply be combined with native-code Routine loading. |
| **C++ / Rust native applications** | No managed JVM/CLR runtime; real native threads and direct OS/library access; compiled type systems. | Editable native Routine bodies require a platform toolchain and a dynamic integration/ABI strategy on each OS. Native object contracts across a loaded binary boundary are less straightforward than loading classes into a managed runtime; build and distribution effort matter for one engineer. |
| **Python on CPython** | Straightforward source import and broad scientific/native-library access. | Dynamic type contracts and the default GIL complicate native OOP guarantees and parallel pure-Python CPU work. The availability of Python ML packages does not demonstrate that the resident application or dashboard should use Python. Native CPU libraries can still be accessed from other hosts. |

**No runtime ranking is inferred from this table.** Runtime footprint, steady-state RSS, cold startup, CPU contention and compiler footprint require comparable measurements, not general claims that a stack is “lightweight.”

### JVM-specific findings

- **Native Java Routines:** The host can supply the surrounding Java class, compile the stored method body using `javax.tools.JavaCompiler`, and load the resulting class using a class loader. `ToolProvider.getSystemJavaCompiler()` returns a compiler only when the [`jdk.compiler` module is present](https://docs.oracle.com/en/java/javase/25/docs/api/java.compiler/javax/tools/ToolProvider.html). Therefore an installable runtime for editable Java Routines must ship compiler capability; a minimal execution-only runtime would not suffice. Reloading a class with the same name requires an appropriate new loader or application restart; no hot replacement promise follows automatically.
- **Kotlin Routines:** Kotlin source compiles to JVM classes, but the host needs Kotlin compiler artifacts and source/classpath integration; the JVM's Java compiler does not compile Kotlin. The [Kotlin Build Tools API](https://kotlinlang.org/docs/build-tools-api.html) and standard compiler are relevant; scripting's experimental status should not be confused with whether ordinary Kotlin classes are viable.
- **Parallelism:** JVM platform threads execute concurrently on OS threads. [Virtual threads](https://docs.oracle.com/en/java/javase/25/core/virtual-threads.html) are appropriate for large numbers of waiting/blocking tasks, **not** as a CPU-inference acceleration mechanism. CPU-bound Java work and native inference thread pools need explicit resource budgeting to avoid oversubscribing modest CPUs.
- **Native code:** Standard JDK APIs cover files, processes, networking and some desktop facilities. [Foreign Function & Memory (FFM)](https://docs.oracle.com/en/java/javase/25/core/foreign-function-and-memory-api.html), JNI or a binding library can call native OS/computation APIs. [`jextract`](https://docs.oracle.com/en/java/javase/25/core/call-native-functions-jextract.html) can generate FFM bindings, but OS-specific libraries and their deployment remain OS-specific.
- **JDK baseline:** [JDK 25 is an LTS release](https://www.oracle.com/java/technologies/java-se-support-roadmap.html); this is a candidate baseline, not an approved version.

## Desktop frontend alternatives (independent of Routine language)

| Frontend | Cross-OS availability and practical benefit | Costs and questions |
|---|---|---|
| **Swing/AWT** | [`java.desktop`](https://docs.oracle.com/en/java/javase/25/docs/api/java.desktop/module-summary.html) is part of the JDK; standard desktop controls, editors, tables and native or cross-platform look-and-feel without a separate UI runtime. | Older widget/styling model and manual UI composition; accessibility, editor ergonomics and native desktop behavior need testing. Runs in a JVM process. |
| **JavaFX / OpenJFX** | Desktop controls and richer presentation, separate from the core; [JavaFX 25](https://docs.oracle.com/en/java/java-components/javafx/25/release-notes/) offers Windows x64, Linux x64 and macOS x64/ARM64 builds. | Additional runtime modules and native binaries; Linux GTK dependencies; packaging and memory overhead to measure. |
| **Eclipse SWT** | [Windows, Linux and macOS](https://eclipse.dev/eclipse/swt/) variants using native widget integration. | Platform-specific SWT binary artifacts and OS differences require correct dependency resolution and testing. Native integration is not the same as a universal behavior guarantee. |
| **Compose Multiplatform Desktop** | JVM desktop UI for [Windows, Linux and macOS](https://github.com/JetBrains/compose-multiplatform); expressive declarative rendering. | Kotlin/Compose/Skia dependencies and renderer/packaging cost; adds machinery not justified solely by the Stage 1 functional dashboard. |
| **Browser-based dashboard** | Browser UI can target several desktop OSs without shipping a widget toolkit. | Requires a local web/IPC presentation path, browser runtime and frontend technologies. A browser's existing installation does not eliminate its RAM/CPU use or native integration work. |

The accepted architecture does **not** require that the frontend use the same runtime as the core, or that Windows-specific widgets be used. Conversely, an advertised Windows/Linux/macOS compatibility list does **not** establish equal support for every required system integration. No frontend is selected here.

## Resident core, IPC and operating-system integration

| Concern | Supported implementation possibilities | Qualification |
|---|---|---|
| **Local IPC** | Standard JDK sockets/loopback TCP, or [Unix-domain socket channels](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/nio/channels/ServerSocketChannel.html) on supported platforms. | Unix-domain sockets are also supported on modern Windows; [older Windows builds had restrictions](https://www.oracle.com/java/technologies/javase/16-relnote-issues.html). Check the actual Windows baseline and endpoint access; do not assume any transport automatically authenticates a caller. Windows named pipes would require separate native access. |
| **OS-independent facilities** | JDK files/paths, process spawning, networking, file watching, plus optional [Desktop](https://docs.oracle.com/en/java/javase/25/docs/api/java.desktop/java/awt/Desktop.html) and [SystemTray](https://docs.oracle.com/en/java/javase/25/docs/api/java.desktop/java/awt/SystemTray.html) APIs. | The latter expose support checks and are not guaranteed on every desktop session; system-wide shortcuts, shell integration, richer notifications and specific OS facilities can need platform-native code. Common functionality must preserve semantics across operating systems, not pretend every OS has identical APIs. |
| **Lifecycle** | Core and dashboard can be distinct OS processes; dashboard closure need not terminate the core. | Login/startup, reconnection, exit and UI attachment are application design details, not properties conferred by the language. No general service manager is established by the architecture. |
| **Owner replies** | IPC requests and replies can identify the originating call while other calls execute. | The selected transport does not determine message correlation, persistence of pending interactions or call concurrency. Those belong in the dependent technical design. |

## CPU computation and inference

- **ONNX Runtime has a Java API** with CPU packages for documented OS/architecture combinations; Java invokes native inference binaries, not a Java reimplementation of all model kernels. See the [Java support matrix](https://onnxruntime.ai/docs/get-started/with-java.html). The matrix must be checked for the actual CPU architecture, particularly macOS ARM; “supports macOS” alone is insufficient.
- ONNX Runtime exposes [intra-operation and inter-operation thread controls](https://onnxruntime.ai/docs/api/java/ai/onnxruntime/OrtSession.SessionOptions.html). More simultaneous operations can cause CPU oversubscription and compete with the resident core. Native model weights, caches and allocator memory must be counted alongside JVM heap.
- Native tools/libraries can also be called through a subprocess, JNI or FFM where their actual interface makes this appropriate; no universal inference layer is established. An LLM, GPU, ONNX or Python interpreter is **not** an application-wide prerequisite.
- Verify CPU-only execution with a real computational Operation; distinguish its model/library memory and thread usage from the resident core's idle cost. No benchmark has been run in this research.

## Information, observation, build and distribution

| Concern | Evidence-backed possibilities | Avoid assuming |
|---|---|---|
| **Retained data** | Owner-managed files, JDBC with [SQLite/Xerial](https://github.com/xerial/sqlite-jdbc) (includes OS-native binaries), or [H2](https://www.h2database.com/html/main.html) (pure-Java embedded database). | A database or universal schema for every Operation result is not demanded by the architecture. Pick storage for demonstrated access patterns, not familiarity. |
| **Observability** | JDK `java.util.logging`, timings and instrumented Operation boundaries can expose known inputs, outputs and reported effects. JVM diagnostic facilities can investigate runtime cost. | The JVM cannot automatically infer arbitrary owner-code effects or the semantics of model results. |
| **Build** | [Maven](https://maven.apache.org/) or [Gradle](https://docs.gradle.org/current/userguide/building_java_projects.html) can build Java/Kotlin JVM projects and resolve native dependencies. | A multi-module or framework-heavy build is not automatically needed. |
| **Packaging** | [`jlink` and `jpackage`](https://docs.oracle.com/en/java/javase/25/docs/specs/man/jpackage.html) generate custom runtime images and OS installers. | `jpackage` must build each platform's package **on that platform**; it does not cross-build Windows/macOS/Linux installers. Include a compiler module if native Java Routine compilation is selected and include native UI/inference artifacts for each target. |
| **Runtime footprint** | JVM heap limits, class-data sharing and runtime-module trimming may help, subject to workload. | Heap size is not total memory use. A two-JVM core/frontend arrangement, model native memory and OS-backed UI resources must all be measured; no absolute size or relative advantage is claimed. |

## Evidence needed to finish selection

The following checks would materially discriminate between viable combinations rather than merely showcase a framework:

1. Build and package the same trivial **native-language Routine authoring/edit/compile/load/invoke** scenario. Verify optional family conformance and loading an edited definition after reload/restart.
2. On a modest Windows machine, measure resident **core idle working set**, detached-core working set, **dashboard incremental footprint**, cold startup and packaged application size. Repeat later on Linux/macOS for platform parity.
3. Run CPU-only native inference alongside nested Routine calls and waiting owner interactions. Record latency, per-process memory, peak working set and total runnable threads; verify unrelated work remains responsive.
4. Exercise at least one real Windows OS Operation and identify the corresponding Linux/macOS APIs (or explicitly platform-specific availability); verify local IPC behavior across frontend closure/reconnection.
5. Confirm installation without a separately installed developer SDK, including any runtime compiler and required platform-native libraries. Check actual redistribution licenses for selected binaries.

**Selection remains open.** The engineer can decide the core host language/JVM distribution, frontend, IPC transport, packaging, and data technologies once the trade-offs and evidence meet project needs. Dependent `CALLABLES-TECHNICAL.md` and `APPLICATION-TECHNICAL.md` assignments have not begun.
