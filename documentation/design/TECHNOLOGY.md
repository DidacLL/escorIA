# Stage 1 technology evaluation — complete application

**Decision: selected by the engineer (23 November 2026).** The comparison in sections 1–10 records the evidence and alternatives assessed before selection; **section 11 is the accepted technology conclusion**. Selection of the base stack does not make every optional computational library a dependency, and it does not count unperformed compatibility or performance checks as verified.

**Basis:** [NORTHSTAR](../../NORTHSTAR.md), [PRODUCT](../PRODUCT.md), [PRODUCT-MAP](../PRODUCT-MAP.md), [ARCHITECTURE](../ARCHITECTURE.md), [STAGE-1](../../STAGE-1.md), accepted [CALLABLES](CALLABLES.md), [APPLICATION](APPLICATION.md), and [DRIFT](../../.agents/DRIFT.md). The engineer has also confirmed that the **companion is transparent**, with **configurable transparency and always-on-top behavior**. Stage 2 designs the companion presentation; technology selected for the whole application must accommodate those requirements from the outset. Windows is the first implementation and verification target, not the definition of the portable product.

**Method:** The evidence below combines primary API/platform documentation with engineering analysis. **Documented** means an API or supported platform is explicitly advertised; **conditional** means it depends on OS, window manager, model format, binary build or packaging; **unverified** means a deployment test or benchmark has not been performed. No escorIA runtime prototype, head-to-head resource benchmark or Linux/macOS window-behavior test has been run. No estimated memory/latency numbers are passed off as measurements.

## 1. What is being selected

escorIA is a local personal assistant with **a continuously usable resident execution core**, **owner-authored OOP functionality**, **an advanced dashboard**, **a transparent companion**, and the ability to use ordinary software, information and optional computational techniques. It is not an inference server with a frontend attached, nor a chatbot, an Operation-only development framework or an assumed collection of cloud services.

| Accepted responsibility | Architectural requirement affecting technology | Stage |
|---|---|---|
| Callable functionality | Built-in Operations, optional shared family contracts, Routine-as-Operation, ordinary host-language calls, branching, generics where appropriate; implementations can use unrelated computational techniques while satisfying the same functional contract. | Foundation; Stage 1 |
| Routine authoring | Dashboard supplies class structure; owner edits native-language execution-method body, saves/reopens source, compiles/imports the class, runs it directly and from another Routine; reload/restart acceptable. | Stage 1 |
| Core/lifecycle | Core runs independently of the frontend. Detached execution, reattachment, owner replies returning to the originating call, and unrelated execution progressing while one call waits. | Stage 1 |
| Owner inspection | Actual nested Operation arguments/results, timings and Operation-reported effects can be inspected; no general inspection of arbitrary source or claimed knowledge of its side effects. | Stage 1 |
| Information | Ordinary application or owner-managed files/data can be retained and read by separate executions; representation is appropriate to producers/consumers, not a mandated universal store. | Foundation; Stage 1 |
| OS access | Cross-platform common semantics, real OS facilities through ordinary APIs/native bindings or programs when appropriate. Platform-specific Operations are permitted. | Foundation; Windows Stage 1 |
| Computation | Rules, algorithms, statistics and models can coexist as family implementations. CPU-only utility is required; GPU and LLM are optional. Models are not prerequisites for base installation. | Foundation; real Stage 1 computational Operations |
| Presentation | Stage 1 dashboard supports authoring, discovery, execution and inspection. Future companion is transparent, with user-configurable transparency and topmost behavior, and presents selected everyday functionality. | Stage 1 and Stage 2 |
| Engineering cost | One engineer, OS diversity, modest hardware, open-source distribution, ordinary owner permissions, no speculative orchestration or mandatory AI/provider layers. | All |

**Evaluation gates:** (A) native host-language Routine loading with OOP contracts; (B) true concurrent progress and CPU inference coexistence; (C) independent core/frontend and local IPC; (D) transparent/topmost companion and functional dashboard; (E) credible Windows/Linux/macOS maintenance path; (F) no mandatory expensive inference engine; (G) proportionate complexity for one engineer. A favorable API alone satisfies neither resource nor end-to-end deployment suitability.

## 2. Host runtime and Routine language

| Candidate | Native OOP Routine compilation/loading | Threads/OS/native computation | Material limitations for escorIA |
|---|---|---|---|
| **Java on HotSpot/OpenJDK JVM** | Java interfaces/classes, generics and ordinary calls. Standard Java Compiler API and custom class loaders can compile and import the supplied class around an owner-written method body. | Genuine parallel OS platform threads; virtual threads can help waiting calls. Standard libraries cover many common OS functions; FFM, JNI, JNA or processes expose native facilities/computation. | Installed runtime needs compiler capability and dependency classpath. New class definitions need a new loader or restart. JIT, GC, thread stacks and native allocations consume memory. |
| **Kotlin on JVM** | JVM classes/interfaces/generics and regular method bodies; Kotlin compiler must compile owner-written Kotlin to class files before JVM loading. | Same JVM concurrency and native integration. Kotlin syntax and Java libraries can coexist; coroutines are possible but not mandatory. | Installed app must distribute and maintain Kotlin compiler artifacts in addition to runtime. Compiler APIs, generated classes, source diagnostics and classpath are a separate maintenance concern. |
| **C# on .NET JIT** | Strong generics and interfaces; Roslyn can compile user source, with AssemblyLoadContext for dynamically loaded assemblies. | Parallel OS threads, Tasks, P/Invoke/native libraries and CPU inference support. | Portable GUI remains a separate problem. **Native AOT cannot dynamically load assemblies**; claimed AOT footprint cannot be combined with arbitrary compiled Routines without redesign. Loading/unloading assemblies and distribution need design. |
| **C++ native** | Native classes and compilation are strong, but loading independently compiled owner classes through stable shared-library interfaces requires ABI/compiler/toolchain discipline. | Low-level OS access and native threads; direct inference libraries. | Owner source compilation requires platform toolchains, build time, binary ABI and compiler-version coordination. A direct C++ implementation is not inherently maintainable merely because it avoids a VM. |
| **Rust native** | Traits and static typing; dynamic owner-authored Rust class-like functionality does not map directly to the accepted OOP class-loading model. | Native threads and FFI; low runtime overhead and platform binaries. | Shared-library ABI, runtime user compilation and callable-contract integration add significant complexity; an external script/IPC adapter would change the native host-language authoring path. |
| **Python/CPython** | Import/compile supports owner code easily; Python classes and ABCs exist, but annotations do not enforce static contracts by default. | Native libraries may parallelize and release the GIL; standard CPython pure-Python CPU threads are constrained by the default GIL. | Resident interpreter/dependency overhead, runtime type errors and process-based CPU parallelism need full measurement. Native ML package availability is not a reason to host the whole app in Python. |
| **Go** | Interfaces and goroutines are strong for services, but compiling new Go implementations and loading them into a running Windows process is not an ordinary portable facility. | Native OS threads, compiled binaries and C bindings. | The standard Go **plugin** package does not support Windows; relying on subprocess RPC changes the expected in-process native Routine class model. Weak fit for this specific authoring requirement. |

### JVM choices are not one decision

**Java language vs Kotlin language** determines what the owner writes, what the dashboard compiles, compiler payload, diagnostics and classpath handling. They can share a JVM and libraries without the authoring decision disappearing. Java Compiler API is provided by **jdk.compiler**, not guaranteed in an arbitrary stripped runtime; **Kotlin is not compiled by javac**. Neither JShell nor Kotlin scripting should be substituted for normal saved classes without proving compatibility with the accepted Routine contract. [Java Compiler API](https://docs.oracle.com/en/java/javase/25/docs/api/jdk.compiler/module-summary.html), [ToolProvider](https://docs.oracle.com/en/java/javase/25/docs/api/java.compiler/javax/tools/ToolProvider.html), [Kotlin compiler](https://kotlinlang.org/docs/compiler-reference.html).

**JVM execution mode** is another decision. HotSpot/JIT allows bytecode classes to be compiled and loaded during use. [GraalVM Native Image's closed-world assumption](https://docs.oracle.com/en/graalvm/jdk/25/docs/reference-manual/native-image/metadata/) prevents normal loading of previously unknown classes into the same native image. It should not be sold as an easy low-memory substitute for a host that compiles owner Routines dynamically. It may serve a separately deployed component with different contracts, but that requires its own justification.

**JDK baseline** affects APIs, portability and dependencies. JDK 25 LTS is the selected baseline; it provides FFM and virtual threads. Library baselines matter: for example, recent Smile releases require newer Java versions. [JDK support roadmap](https://www.oracle.com/java/technologies/java-se-support-roadmap.html); [Smile compatibility](https://github.com/haifengl/smile).

**C# is viable for core callables but not automatically viable as a *complete* desktop stack.** Avalonia has been rejected as an unsuitable frontend by the engineer; repeating it as the default would ignore that direction. MAUI does not supply ordinary Linux desktop support, and WPF/WinUI are Windows-only. C# plus a separate native cross-platform UI via IPC remains possible, but adds technology/tooling duplication to evaluate; it is not eliminated solely for being .NET. [.NET AOT constraints](https://learn.microsoft.com/en-us/dotnet/core/deploying/native-aot/), [assembly unloadability](https://learn.microsoft.com/en-us/dotnet/standard/assembly/unloadability).

## 3. Frontends — two products of one application

**The dashboard** needs usable code editing, listing, inputs, output inspection and logs. **The companion** needs transparent rendering, configurable opacity/transparency and user-selectable always-on-top behavior. Its design is not selected in Stage 1. Desktop window flags are **requests to the window system**, not guarantees independent of window manager. Test actual visible transparent regions, opacity changes, z-order toggling, focus and usable interaction; do not equate whole-window opacity with per-pixel transparency.

| Candidate | Dashboard | Transparent companion and topmost | Distribution / native-OS / maintainability |
|---|---|---|---|
| **AWT/Swing (JDK)** | Mature text editing/tables/tree/log controls; editor enhancement may need a component. | `Window.setOpacity`, `setBackground` with per-pixel alpha and `setAlwaysOnTop` documented; system-dependent support query, window manager can refuse topmost behavior. | Included in JDK desktop module; no separate rendering toolkit distribution, but traditional rendering/styling, HiDPI and platform behavior need testing. |
| **JavaFX/OpenJFX** | Rich controls, scene graph, styling, potential code-editor library integration. | Transparent undecorated `Stage`, transparent `Scene` and `alwaysOnTop` API; transparent-window capability is explicitly conditional. | Cross-OS desktop artifacts exist but require JavaFX modules and native libraries; native screen compositor and GTK/graphics stack matter; actual footprint unmeasured. |
| **Eclipse SWT** | Mature native-widget text/tree/table controls. | `Shell.setAlpha` (whole-window), shaped region and `SWT.ON_TOP`; not proof of smooth **per-pixel** transparency across all OSs. | Native Windows, Cocoa and GTK libraries in platform artifacts; platform-specific availability and binary packaging. |
| **Compose Multiplatform Desktop** | Declarative Kotlin UI; editing controls need evaluation. | Desktop `Window` documents `transparent` and `alwaysOnTop`. | JVM with Compose/Skia/Kotlin dependencies and renderer footprint; not necessarily appropriate for a compact Stage 1 tool despite expressive UI. |
| **Qt Widgets / Qt Quick** | Mature native desktop widgets; Qt Quick offers a scene graph and animations. | `WA_TranslucentBackground`, frameless top-level requirements and topmost flags are documented; compositor decides effectiveness. | First-class in C++/Qt, but using a JVM core would require an interop solution or separately implemented frontend, plus Qt packaging/licensing. |
| **Electron / browser shell** | Strong editor widgets and web ecosystem. | Desktop shell exposes transparent/topmost windows; Electron documents limitations under Wayland. A plain webpage cannot act as an OS overlay. | Chromium/Node and an additional JavaScript/TypeScript stack/process model; memory and security maintenance costs are material, not quantified. |
| **Tauri / WebView desktop shell** | Web UI with platform WebViews; smaller browser redistribution potential. | Window transparency/topmost APIs exist, but platforms and native WebView differences must be verified; macOS transparency has special platform behavior. | Rust commands plus web UI and system WebViews; can add multiple languages and native deployment complexity. |
| **Platform-native UI per OS** | High OS fidelity, specialized controls. | Can use each platform's own compositor/window APIs where permitted. | Multiplies frontend implementations, testing and maintenance for one engineer; no requirement presently justifies it as the default. |

Primary API evidence: [AWT Window](https://docs.oracle.com/en/java/javase/25/docs/api/java.desktop/java/awt/Window.html), [JavaFX Stage](https://openjfx.io/javadoc/25/javafx.graphics/javafx/stage/Stage.html), [StageStyle](https://openjfx.io/javadoc/25/javafx.graphics/javafx/stage/StageStyle.html), [SWT Shell](https://help.eclipse.org/latest/topic/org.eclipse.platform.doc.isv/reference/api/org/eclipse/swt/widgets/Shell.html), [Compose desktop Window source](https://github.com/JetBrains/compose-multiplatform-core/blob/jb-main/compose/ui/ui/src/desktopMain/kotlin/androidx/compose/ui/window/Window.desktop.kt), [Qt QWidget](https://doc.qt.io/qt-6/qwidget.html), [Electron BaseWindow](https://www.electronjs.org/docs/latest/api/base-window), [Tauri Window](https://v2.tauri.app/reference/javascript/api/namespacewindow/).

### OS compatibility is a window-system issue

| Target | Meaningful constraint to test |
|---|---|
| **Windows (required first)** | Transparent background with retained controls, per-pixel alpha vs full-window opacity, runtime topmost toggling, focus, DPI scaling, owner interaction, and interaction with other normal windows. Some toolkit modes require an undecorated/frameless top-level window. |
| **macOS** | Transparent borderless/topmost behavior under Cocoa and Spaces/full-screen windows; accessibility/notifications/global shortcuts only when a concrete Operation requires them and OS consent is applicable. |
| **Linux X11** | EWMH stacking requests, compositing support, opacity/shape rendering and actual window-manager behavior. |
| **Linux Wayland** | [Standard xdg-shell](https://wayland.app/protocols/xdg-shell) does not provide a universal client-controlled always-on-top state. [Layer-shell](https://wayland.app/protocols/wlr-layer-shell-unstable-v1) is compositor-specific, not a portable promise. The absence of a generic Wayland API is not solved by selecting Java, Qt or Electron. |

A claim of "cross-platform" must say **which platform capability** and **under what conditions**. The technology decision should not introduce a blanket prohibition on Linux just because a compositor restricts stacking, nor claim a universal behavior that cannot be delivered. A Windows-first proof plus an explicit Linux portability limitation is more defensible than a compatibility checkbox.

## 4. Concurrency and the resource budget

escorIA requires at least **independent progress**: an owner question can wait without halting unrelated Operations, and expensive computational work must not freeze IPC/frontend responsiveness. That is different from a requirement to run *every* Operation simultaneously or to implement a generic job scheduler.

| Mechanism | Supported work | Cost / failure mode |
|---|---|---|
| **JVM platform threads / ExecutorService** | Actual concurrent CPU execution on different OS cores and straightforward blocking calls. | Each thread has stack/native scheduling overhead; uncontrolled pools compete with native inference threads. |
| **JVM virtual threads** | Many concurrent waiting calls and blocking I/O using synchronous code style. | Do not accelerate CPU-intensive algorithms; carrier threads and blocking native calls still need consideration. |
| **Kotlin coroutines** | Structured suspension/resumption when Kotlin is selected. | A separate concurrency idiom/library for a Java host; no demonstrated requirement for it in the accepted architecture. |
| **Process boundary** | Core stays alive while UI closes; independent native tool execution can isolate a crash or conflicting runtime where useful. | Extra process startup/IPC, memory and copies. Not a mandatory per-Operation isolation model. |
| **Native inference library threads** | Parallel matrix kernels or model execution on CPU. | May create its own pools *in addition to* the JVM's threads; oversubscription can reduce responsiveness and increase memory. |
| **UI thread** | Handles painting, interaction and window state. | IPC and inference must not block it. A toolkit's event dispatch model needs correctly marshalled UI updates. |

For evaluation, account for **total resident cost**: core runtime heap and non-heap, JIT/code cache/GC, companion/dashboard processes, GUI native allocations, loaded compiler, native inference library, model weights and intermediate tensors, thread stacks, and retained caches. **Installer size is not resident memory**; **JVM heap is not total process RSS**; **GPU VRAM is not available on CPU-only machines**. Model choice and quantization can dominate the memory budget without making framework overhead irrelevant.

Use the *same* functional workload and machine to compare candidates: baseline idle core; core+dashboard; core+companion prototype; one CPU-bound computation; two concurrent computations; one waiting owner reply; native library active/idle; after UI closure. Record working set/RSS, process count, CPU, threads, startup latency and worst-case user responsiveness. No numeric superiority is asserted without such measurements. [JDK virtual threads](https://docs.oracle.com/en/java/javase/25/core/virtual-threads.html), [Java monitoring/JFR](https://docs.oracle.com/en/java/javase/25/jfapi/).

## 5. Computational stack: several fundamentally different jobs

**Do not choose one universal ML engine by habit.** Built-in Operations can use plain rules, algorithms and OS software; computational family implementations may use statistics, models or trained networks. An engine is justified by a particular implementation's inputs, formats, memory and CPU behavior. Conversely, *all* computational engines are legitimate selection candidates where they deliver meaningful value; none should be excluded from research simply because it was not named in the product documentation.

| Approach / candidate | What it supplies | JVM/core integration and resource/cross-OS consequences | Fit boundary |
|---|---|---|---|
| **Plain host-language code and JDK facilities** | Regex, ranking, filtering, numeric logic, file/system functions and direct algorithms. | No ML runtime; ordinary JVM/thread costs already counted. | Appropriate whenever the Operation's semantics do not require an ML package. Must not be dismissed as non-AI. |
| **Apache Commons Math; EJML** | Probability, numerical methods, linear algebra and matrix algorithms. | Java libraries; inspect specific module costs and algorithm characteristics. Avoid JNI/native runtime when Java implementation is adequate. | Useful to implement specific numeric/statistical contributions, not a substitute for a pretrained neural-model runtime. |
| **Smile** | Classification, regression, clustering, nearest neighbors, statistics and additional algorithms; later versions expose deep-learning/native integrations. | JVM modules; API and Java-version requirements vary by release. Select modules according to actual techniques, not the entire suite. | Candidate for classic ML and numerical algorithms. Do not mandate it just for future experimentation. |
| **Tribuo; Weka** | Classic ML training/inference and evaluation with Java APIs; Tribuo emphasizes typed output contracts. | Java-managed functionality, dependencies and model serialization trade-offs; evaluate model format and accuracy before adoption. | Credible alternatives to Smile for implemented contributions; not inherently neural inference engines. |
| **Direct ONNX Runtime** | Load/run models in ONNX format through its Java API and native inference library; CPU and selected execution providers. | Native binaries and model compatibility are mandatory for the specific deployment. Java documentation lists officially packaged desktop CPU platforms (Windows/Linux/macOS x64); confirm the exact requested CPU architecture and version, do not extrapolate from the JVM. Provides intra/inter-op thread controls. | Strong candidate **if chosen models actually export compatible ONNX operators**. Not a general JVM ML library, and not required by every Operation. |
| **TensorFlow Java** | JVM access to TensorFlow tensors, models, training/inference through native TensorFlow components. | Native binary and platform matrix, model compatibility, heavier numerical runtime and deployment cost need inspection. | Candidate when the selected model/artifact ecosystem genuinely warrants TensorFlow. |
| **Google LiteRT (formerly TFLite)** | Optimized local inference using TFLite/LiteRT models, with desktop-targeted native capabilities. | Platform support is not equivalent to a ready-to-use JVM desktop dependency. Evaluate current C/C++/Java desktop bindings, CPU compatibility and integration effort for each OS. | Candidate for small edge models, not an assumed default. |
| **Deep Java Library (DJL)** | High-level JVM APIs over multiple engines, including PyTorch, TensorFlow and ONNX Runtime. | Engine selection can pull separate native runtimes and model-format/engine coupling. DJL is an *additional abstraction*, not automatic engine interchangeability for escorIA families. | Useful only if the particular Operation implementations benefit enough from the unified API to justify the dependency and lifecycle cost. |
| **llama.cpp / ggml** | Quantized local language-model inference with CPU options and optional accelerators; model/artifact formats differ from ONNX/TensorFlow. | Native library or executable/server interface, model weights, tokenizer/runtime and thread/memory control. JNI/FFM/IPC integration possible but distinct from Java numerical libraries. | **Optional** specialized LLM implementation. The application's baseline must work without any LLM. |
| **OpenVINO and other hardware-specialized native runtimes** | Optimized inference for supported hardware and model families. | CPU/OS/architecture and distribution-specific binaries; Java bindings or FFM/JNI integration may vary. | Consider only when available hardware and actual models justify an optimized backend; no mandatory Intel/GPU assumption. |
| **Existing command-line tools or libraries** | Image, audio, text and other computation supplied by installed software. | Java process/native APIs can invoke them with ordinary inputs/results, but installed tools and portability must be explicit. | Useful when standard tools already supply the concrete capability. No service architecture is necessary. |

Primary evidence: [Commons Math](https://commons.apache.org/proper/commons-math/), [EJML](https://ejml.org/), [Smile](https://github.com/haifengl/smile), [Tribuo](https://tribuo.org/), [Weka project](https://www.waikato.ac.nz/research/institutes-centres-entities/institutes/artificial-intelligence-institute/research/software/), [ONNX Runtime Java](https://onnxruntime.ai/docs/get-started/with-java), [ONNX CPU threads](https://onnxruntime.ai/docs/api/java/ai/onnxruntime/OrtSession.SessionOptions.html), [TensorFlow Java](https://tensorflow.github.io/java/), [LiteRT](https://developers.google.com/edge/litert/overview), [DJL engines](https://docs.djl.ai/master/docs/engine.html), [llama.cpp](https://github.com/ggml-org/llama.cpp), [OpenVINO requirements](https://docs.openvino.ai/2026/about-openvino/release-notes-openvino/system-requirements.html).

**Two levels of compatibility:** The **Operation family contract** is the host application's promise about a callable contribution. The **model/runtime format** (ONNX, GGUF, TensorFlow, LiteRT, library-specific model objects) is an implementation detail. Substituting one family implementation must not be confused with magically converting a model between engines. The same family can have plain-code and model-based implementations where their functional semantics genuinely match.

**No synthetic benchmark ranking.** Compare each engine using a *representative selected model/algorithm* and data. Record accuracy/quality as judged for that contribution, CPU latency/throughput, load time, model format compatibility, native RSS, threading, support matrix and update/licensing burden. Testing one ONNX model cannot prove the engine is preferable for every family. Stage 1 needs **real computational functionality**, not mandatory adoption of a particular neural engine.

## 6. OS APIs and common functionality

| Option | Ordinary/common OS access | When native access is necessary | Engineering trade-off |
|---|---|---|---|
| **JDK standard APIs** | `java.nio.file`, watch service, `ProcessBuilder`, networking, time, `Desktop` and `SystemTray` where supported. | Platform-specific desktop functions without portable JDK APIs, richer window/system interactions or specialized native libraries. | Minimal added dependencies where enough; some desktop APIs are explicitly conditional and permissions vary. |
| **JDK Foreign Function & Memory (FFM)** | Calls C ABI functions and works with off-heap memory. | Access to Windows/Linux/macOS C-style native libraries and native inference where the header/API suits FFM. | Built into modern JDKs, but symbols, ABI, layouts, access flags and OS-specific testing remain real implementation work. |
| **JNA** | Java mappings to native libraries including common Win32 APIs. | APIs lacking convenient Java bindings; callbacks/structs and library-specific features. | Mature third-party layer, additional jar/native components and mapping upkeep; may be simpler than handwritten JNI for particular APIs. |
| **JNI** | Java ↔ native compiled code. | Existing libraries already ship JNI bindings or FFM is not adequate. | Requires native glue/toolchains and OS binaries if written in-project. |
| **OSHI** | Cross-platform hardware/system information through OS APIs. | Only when an Operation actually needs machine details. | Avoids reinventing that access, but does not serve as a generic OS facade. |
| **Subprocess / installed programs** | Calls existing scripts/executables using ordinary OS process facilities. | When a tool already implements the desired contribution or a native binding is unjustified. | Executable availability, launch overhead, encoding and errors need handling; not a universal plugin service. |

References: [JDK FFM](https://docs.oracle.com/en/java/javase/25/core/foreign-function-and-memory-api.html), [JNA](https://github.com/java-native-access/jna), [OSHI](https://github.com/oshi/oshi), [JDK SystemTray](https://docs.oracle.com/en/java/javase/25/docs/api/java.desktop/java/awt/SystemTray.html). **Common semantics do not require a general abstraction layer over every OS API.** Use the standard portable interface when adequate and platform-specific facilities where the actual Operation needs them. A Windows-only Operation is allowed; it does not make unrelated core logic Windows-dependent.

## 7. IPC, information, logging and lifecycle

### Local core/frontend communication

| Transport | Advantages | Meaningful restrictions |
|---|---|---|
| **Loopback TCP socket (JDK NIO / standard socket API)** | Portable, straightforward, independent of frontend language and standard debugging tools. | Port ownership, endpoint discovery and loopback binding must be handled for local communication. The application uses the owner's existing OS permissions; no additional owner authorization mechanism is required. |
| **Unix-domain socket (JDK NIO where supported)** | Local address and filesystem-based endpoint; no network port. | Windows version/filesystem support, permissions, address cleanup and portable packaging must be checked. |
| **OS-native named pipes** | Well-established Windows local IPC. | Requires native Win32 integration or platform-specific transport for Unix; unjustified if standard sockets suffice. |
| **gRPC / framework RPC** | Protobuf schemas, typed services, streaming and generated clients. | Runtime/protocol/compiler dependencies; no accepted requirement currently demonstrates that this beats a small local message exchange. |
| **Shared memory** | Can avoid some large-data copying. | Synchronization and lifecycle complexity; no known need for high-volume tensor transfer between frontend and core. |

The engineer's communication constraint (reaffirmed 11 December) is to avoid unnecessary listening ports in this local application. Use ordinary library calls for in-process dependencies, standard input/output for owned subprocess communication where applicable, and ordinary TCP for the independently attachable core/frontend boundary. A dependency's available server interface is not a reason to create a new listener. Keep access to existing tools through their actual interfaces; this is a constraint on added escorIA infrastructure, not an access policy on the owner or their tools.

For any transport, core/frontend design still must support **call correlation**, owner replies returning to the originating call, detached UI without killing work, reconnect/inspection and nonblocking UI updates. Prefer message exchange for data known to cross the boundary, not language-object serialization by default. **Never use untrusted deserialization as a substitute for a defined local protocol.** Specific message schemas belong to the dependent technical design; don't decide them here. [Java socket channels](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/nio/channels/package-summary.html).

### Retained information

| Candidate | Fit | Cost / limit |
|---|---|---|
| **Ordinary files** | Owner-managed data and producer/consumer-specific formats with no database overhead. | Application code owns concurrency, updates and retrieval where needed. |
| **SQLite + Xerial JDBC** | Embedded ACID relational store, SQL and portable file; Xerial packages native libraries for major OSs. | Native binary and extraction/distribution behavior, driver dependency and schema/data migration effort. |
| **H2 embedded** | Pure-Java database with embedded/in-memory modes and SQL. | Adds a DB engine and schema maintenance; file format less interoperable than SQLite. |
| **Other embedded or key-value representation** | May suit a demonstrated small information access pattern. | Not justified by default; no universal retained-result representation is accepted. |

[SQLite JDBC](https://github.com/xerial/sqlite-jdbc), [H2](https://www.h2database.com/html/main.html). The product needs durable information, **not** a preselected relational schema, semantic memory or state machine for every Routine. Storage selection should follow concrete data access patterns.

### Observation and diagnostic tools

The core must record actual Operation boundaries (including nested calls), arguments/results, measured time and effects **reported** by Operations. Java's [logging](https://docs.oracle.com/en/java/javase/25/docs/api/java.logging/module-summary.html) can record those events; [JFR](https://docs.oracle.com/en/java/javase/25/jfapi/) can help diagnose JVM/thread/memory behavior. Logging libraries such as SLF4J with a backend are alternatives if they solve a demonstrated requirement; no log aggregation service, telemetry backend or arbitrary side-effect inference is prescribed. UI presentation may begin with a console-like view.

### Core installation/startup

Packaging is not merely generating an installer: the owner must be able to start/stop the application, close the dashboard while work continues, reopen/reattach, and use a saved Routine in an installed build. Windows is first. OS-specific login startup/system tray/native notification facilities are ordinary platform behavior **when chosen**, not a mandate for a privileged Windows service, a background orchestrator or an always-running browser.

## 8. Build, packaging, licensing and operational footprint

| Candidate/tool | Benefits | Constraints |
|---|---|---|
| **Maven** | Conventional reproducible JVM dependency/build lifecycle with modest configuration for a simple Java module. | Less flexible for multi-platform custom packaging than elaborate build DSLs; multi-module structure should follow demonstrated needs. |
| **Gradle** | JVM/Kotlin and native dependency/packaging configuration; toolchains and platform variants. | More tooling/DSL and potentially additional Kotlin/daemon memory during development; build system costs are not the same as resident app cost. |
| **jlink + jpackage (JDK)** | Custom Java runtime images and installable Windows/macOS/Linux bundles; can avoid a system JDK dependency. | **jdk.compiler must remain present if Java Routines are compiled in installed application**; platform-specific native libs included; jpackage builds installers on the target OS, not one universal cross-OS artifact. |
| **Bundled full JDK** | Simple way to guarantee editor compiler availability. | More files/installer storage; actual *resident* memory still must be measured separately. |
| **GraalVM Native Image / .NET Native AOT** | Can change startup and packaging characteristics for closed-world code. | Direct conflict with dynamic loading of unknown owner-authored classes/assemblies; not interchangeable with JVM/.NET JIT for the accepted Routine model. |
| **Frontend/native runtimes** | JavaFX, SWT, Compose/Skia, Qt or browser/WebView introduce distinct modules, binaries and licenses. | License and distribution obligations require verification with the exact selected versions and linkage, not a generic “open source = free to bundle” assumption. |

[jpackage overview](https://docs.oracle.com/en/java/javase/25/jpackage/packaging-overview.html), [GraalVM Native Image metadata](https://docs.oracle.com/en/graalvm/jdk/25/docs/reference-manual/native-image/metadata/). **CPU-only is a required operation mode**, not an excuse to exclude optional GPU libraries or models. Conversely, do not load or distribute every optional inference engine with the base application absent a reason.

## 9. Coherent stack combinations to evaluate

This comparison records the candidate combinations preceding the decision in section 11. Every row traces a compatible path across **Routine language, core, dashboard/companion, OS integration, native computation and deployment**.

| Configuration | Routine/core | Desktop surfaces | OS/IPC/computation/data/build path | Distinct trade-off |
|---|---|---|---|---|
| **J1 — all-Java JDK desktop** | Java classes compiled by jdk.compiler into HotSpot JVM. | Swing/AWT for dashboard and transparent companion. | JDK facilities, FFM/JNA as needed, standard local sockets, ordinary files/embedded DB if required, numerical/ML libraries or optional native engines, jlink/jpackage. | Fewest additional UI modules; companion visuals and editing ergonomics may demand more custom work. Must verify Window translucency and stacking. |
| **J2 — Java + JavaFX** | Same Java callable/core path. | JavaFX dashboard and transparent companion. | Same OS/IPC/data paths; JavaFX native modules, optional engines; Maven/Gradle + jpackage. | Better scene/styling latitude and documented Stage APIs at cost of native JavaFX deployment/graphics footprint. Actual CPU/memory parity unmeasured. |
| **J3 — Java + SWT** | Same Java callable/core path. | SWT native-widget dashboard and shaped/alpha companion. | JDK/OS facilities, OS-specific SWT binaries, same computational alternatives. | Native controls may aid dashboard; smooth per-pixel companion transparency remains more uncertain than whole-window opacity. |
| **K1 — Kotlin/JVM + Compose** | Kotlin Routine source compiled with Kotlin compiler into JVM, common OOP contracts. | Compose Desktop dashboard/transparent companion. | JVM threads/FFM/JNA, Kotlin/Compose tooling and Skia; optional computation; Gradle/package. | Concise code/UI, but extra compiler and rendering stack; verify installed owner-source compilation and total memory. |
| **K2 — Kotlin/JVM + JavaFX or Swing** | Kotlin compiler for Routine classes, JVM for execution. | JavaFX or Swing; separate Kotlin owner authoring decision from UI choice. | Standard JVM OS/IPC/ML routes. | Avoids Compose dependency but Kotlin compiler payload remains; merit depends on desired authoring language. |
| **D1 — .NET JIT + independent native/webview frontend** | C# Roslyn/AssemblyLoadContext host. | Cross-OS UI built separately via Qt/other toolkit or web shell over IPC; **not** rejected Avalonia. | .NET native bindings, local sockets, applicable inference/DB packages, two technology toolchains. | Strong C# contracts, but interface integration and deployment for one engineer are substantially more involved than a single JVM toolchain. |
| **N1 — C++ + Qt native app** | Native C++ Routine compilation and loading mechanism needed. | Qt Widgets/Quick for dashboard and companion. | Native OS/IPC, native computational libraries and data; per-OS compilation/installers. | Tight native integration; high toolchain/ABI maintenance cost for dynamic owner-created C++ classes. |
| **N2 — Rust + native/webview desktop** | Rust callable implementation would require a defined dynamic source integration path. | Tauri/webview or a native widget frontend. | Native OS FFI, processes and computational libraries; OS-specific bundles. | Efficient compiled host but native owner-Routine class loading is the hardest fit; an IPC scripting replacement would change the accepted authoring model. |
| **P1 — Python + Qt** | Python import/ABC source for Routines. | PySide6/PyQt6 dashboard and companion. | Python/native OS libraries, optional inference, package bundling. | Easy Routine import but weak static contracts and default CPU-thread limitations; prior selection was rejected and must not be revived without compelling comparative evidence. |
| **W1 — JS/TypeScript + desktop shell** | JS source executes dynamically; TS requires compilation. OOP/family contracts and native Routine semantics need close analysis. | Electron/Tauri-type shell for dashboard/companion. | Node/Rust/native APIs and additional frontend toolchain. | Browser-centered footprint and Wayland topmost limits; no established advantage for escorIA's accepted native-class callable model. |

**Engineering reading:** J1/J2/J3 share the core/runtime but genuinely differ on UI native dependencies and companion capability. K1/K2 alter Routine authoring/compiler costs as well as UI. D1, N1 and N2 introduce different dynamic-loading and frontend problems. The rejected frontend is not reinstated. **J2 is the selected core/frontend direction; section 11 records its full stack.**

**Inference is deliberately orthogonal:** Each viable host may use *plain code*, *Java numerical/classical ML libraries*, *native model inference*, or *external tools* for particular compatible Operations. A claim that a core stack "supports AI" is meaningless until a named technique/model and its CPU-platform binary are demonstrated. The report therefore compares **engine families separately** instead of forcing every J1/J2/etc. row to depend on ONNX, DJL, TensorFlow or any LLM.

## 10. Known exclusions, remaining unknowns and decision evidence

### Unsupported shortcuts

- **Not enough:** "Java runs on Linux/Windows/macOS" → therefore every native inference library, companion feature and package works everywhere.
- **Not enough:** "It has a transparent/topmost property" → therefore it works on every Wayland compositor and is visually suitable for the companion.
- **Not enough:** "Native code is faster" or "JVM is heavy" → therefore the complete app uses less/more memory during real inference.
- **Not enough:** "Python has the ML ecosystem" → therefore Python should host the resident core, authoring language and presentation.
- **Not enough:** "One engine can run models" → therefore all Operation family implementations should use that engine.
- **Not enough:** "AOT starts fast" → therefore an AOT binary can load new native host-language classes in-process as escorIA requires.

### Verification plan that discriminates rather than showcases

| Test | What to implement *only for evaluation* | Required observation / selection consequence |
|---|---|---|
| **T1 — native callable proof** | Minimal built-in Operation, family contract, Routine with edited method body that calls another Operation, compile/load/reload in an installed candidate runtime. | OOP relationships actually work without a DSL/external service; check diagnostic errors, loaded class semantics, compiler module footprint and reload/restart. |
| **T2 — detached core/interaction** | UI calls a Routine, closes; core remains active. One call awaits owner reply while another completes; UI reconnects to inspect actual values. | Process/IPC/concurrency work without frontend ownership of execution or unrelated blocking. |
| **T3 — companion platform proof** | A **transparent** top-level companion prototype with adjustable opacity/transparency, visible content and runtime topmost toggle, coexisting with the dashboard. | Verify Windows, then macOS, Linux/X11, Wayland (record supported/compositor-limited behavior); no arbitrary animation or visual design required. |
| **T4 — native OS functionality** | A real Windows OS Operation using the most direct appropriate API; identify ordinary portable equivalents or platform-specific implementations for other OSs. | Native integration difficulty, dependencies, privileges and portability are observed, not guessed. |
| **T5 — CPU computation alternatives** | Run representative plain algorithm/classical ML and at least one small CPU-capable model *where relevant*, through specific candidate libraries. | Correct output contract, model compatibility, load time, native/thread/heap memory and contention with resident work. Don't assume a mandatory ONNX model. |
| **T6 — packaged resource budget** | Package complete candidate core + dashboard and the companion proof; include owner Routine compiler and chosen native libs. | Measure idle core RSS, startup, incremental UI RSS, loaded model/native RAM, 1 vs 2 concurrent CPU jobs, interaction responsiveness, number of processes/threads, installer size. |
| **T7 — OS distribution** | Produce an installable Windows build and check other OS build paths/dependency matrices without silently requiring a developer SDK on owner machines. | Does the intended user obtain the same application semantics with feasible binary/toolchain/license maintenance? |

**No T1–T7 executions have been reported as complete.** API/source research justifies narrowing comparisons, not performance certification. Actual benchmark values and OS outcomes are required before confident performance/compatibility rankings.

### Status of the research

The alternatives above informed the engineer's selection recorded below. The implementation proofs and benchmarks remain outstanding: in particular, the companion's transparent/topmost behavior across window systems and the resident application's measured memory footprint. These are verification concerns for the selected stack, not grounds for claiming results that have not been measured.

## 11. Final technology selection — accepted

**Selected direction: Java 25 LTS (OpenJDK HotSpot) + JavaFX for the dashboard and transparent companion + selective native computation.** This is the **J2** combination from section 9. It was recommended on the balance of native-language OOP Routine authoring, dynamic class loading, genuine concurrent execution, practical OS integration, coherent cross-platform desktop development and maintenance by one engineer.

| Layer | Selected technology or policy | Decision rationale and boundary |
|---|---|---|
| **Core and owner Routine language** | **Java 25 LTS** | Native Java classes/interfaces, optional family contracts and generic types; ordinary Java Routine method bodies and direct calls between Operations. |
| **Runtime** | **OpenJDK HotSpot JVM (JIT)** | Supports dynamic class compilation/loading and real parallel OS threads. Do not substitute a closed-world native image for a host that must load new owner code. |
| **Routine compilation and loading** | **Java Compiler API (`jdk.compiler`) and class loaders** | Supply the class around the editable method body, compile and load as an Operation. Include compiler capability in the installed application. Reload or core restart may be used for edits. |
| **Dashboard** | **JavaFX** | Desktop controls, authoring and inspection capabilities within the chosen Java ecosystem. |
| **Companion** | **JavaFX** | Transparent stage/scene composition and configurable always-on-top behavior are supported at the API level; actual behavior remains dependent on the OS/window manager. Stage 2 owns presentation design. |
| **Execution/concurrency** | **Standard Java executors/platform threads; virtual threads for suitable waiting work** | Let unrelated work proceed while a call waits. CPU-intensive work uses actual parallel execution and appropriate thread budgeting, including native computation threads. No generic scheduler introduced. |
| **OS integration** | **JDK standard APIs; JNA for specific native facilities when required** | Prefer standard cross-platform APIs for common behavior, direct OS calls only when relevant; do not construct a universal OS wrapper. Other native integration mechanisms remain available when a particular library requires them. |
| **Core/frontend IPC** | **Loopback TCP sockets with JSON messages** | Ordinary local message exchange using the JDK, with earlier Windows feasibility evidence. Endpoint discovery, correlation and reattachment are defined in the [application technical design](APPLICATION-TECHNICAL.md). |
| **Numerical computation** | **Java standard facilities; EJML or other focused libraries where a concrete Operation needs them** | No mandatory heavyweight numerical suite for ordinary functionality. |
| **Classical ML** | **Smile as an initial candidate, added only if justified by an actual Operation** | Avoid selecting a general ML library independently of the concrete algorithms and model artifacts it must serve. |
| **Neural-model inference** | **ONNX Runtime Java as the first general-purpose candidate for compatible models, not a mandatory baseline dependency** | Native CPU execution is available through the Java API, subject to model-format, platform-binary, memory and thread-pool checks. Other runtimes may serve different implementations. |
| **Optional language-model inference** | **llama.cpp is an evaluated candidate for an individually justified contribution** | Historical trial establishes technical feasibility, not selection of a model or prompt-driven technique. The host can ship and run without an LLM. |
| **Retained information** | **Ordinary files; SQLite via JDBC for structured application data when needed** | Match storage to producer/consumer access rather than imposing a universal representation or data schema. |
| **Observation** | **`java.util.logging` and direct measurements** | Capture actual nested Operation calls, inputs, outputs, timings and reported effects; no automatic semantic interpretation of arbitrary side effects. |
| **Build and distribution** | **Maven; `jlink` and `jpackage`** | Simple Java build with platform-specific bundles, including Java compiler and required UI/native libraries. Avoid assuming cross-compilation of native installers. |

### Why this combination

The decisive advantage is **coherence of the complete application**: the same language/runtime can host built-in Operations and owner Routines, execute them concurrently, call native OS/computational facilities and support both desktop interfaces. Compared with a compiled native host, Java avoids requiring a per-platform C++/Rust toolchain and ABI solution for installing owner-authored classes. Compared with Kotlin, Java avoids distributing a second compiler for editing native Routine code. Compared with a .NET core plus a separate cross-platform frontend, it avoids an additional language/toolchain boundary. Compared with Swing, JavaFX is preferred for the transparent, visually expressive companion as well as the advanced dashboard, without committing to Stage 2's visual design.

### Meaningful trade-offs and verification

- **Memory/CPU footprint:** JVM heap and non-heap memory, JavaFX native resources, two process lifetimes, dynamic compiler capability, loaded model memory and native inference threads must be measured together. No measured resource superiority is claimed.
- **Companion compatibility:** JavaFX exposes transparent window and always-on-top APIs, but Linux Wayland does not universally grant arbitrary topmost stacking. Test Windows first, then macOS and Linux X11/Wayland; record real platform limits rather than promise equivalence.
- **Installed Routine authoring:** Confirm generated Java source can be compiled, loaded, invoked, edited and reloaded/restarted in a packaged build without a separately installed developer JDK.
- **Computation:** Do not bundle all candidate ML engines. Choose concrete libraries/models for actual Operation contributions, check their OS/CPU binaries and avoid oversubscribing constrained CPUs.
- **Cross-platform distribution:** Bundle compatible JDK/JavaFX/native artifacts and build installers for each target OS. Application-level portability is not proof of platform-specific OS or model-binary availability.

**Scope of acceptance:** The host/runtime, JavaFX frontend direction, straightforward IPC/OS/storage/logging/build choices above are selected as the implementation basis. **Smile, ONNX Runtime and llama.cpp are evaluated candidates for relevant optional computations.** The Qwen prompt-driven trial is negative semantic evidence, not an accepted implementation selection. Individual implementations own their model choices and the base installation can ship and run without an LLM. The accepted logical architecture remains unchanged. This document closes technology selection; the dependent technical design may now define concrete interfaces and IPC behavior, while tests validate the outstanding platform and resource assumptions.
