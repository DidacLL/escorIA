# Proof Report — Typed Callable Model and Routine Composition (Issue #24)

**Plan:** #19 (`plan/stage1-technical-feasibility`)  
**Basis checked:** `db72da2` (design specs unchanged since `e07a28e`: `documentation/design/CALLABLES-TECHNICAL.md`, `CALLABLES.md`, `READINESS.md`, `.agents/orchestrator/technical-feasibility/BRIEF.md`)  
**Result:** Core Java 25 callable design is **feasible with no blocking defects**. All 7 proof groups (`P1`–`P7`) executed and passed on Java 25 LTS; 9 concrete Java language/JVM implementation findings were evidenced and documented below.

---

## 1. Environment and Dependencies

- **OS:** Microsoft Windows 10 (`Win32NT 10.0.19045.0`, `amd64`)
- **JDK:** Eclipse Temurin OpenJDK `25.0.5.1+2-LTS` (`C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot`)
  - `javac 25.0.5.1`
  - `java 25.0.5.1` (OpenJDK 64-Bit Server VM `25.0.5.1+2-LTS`, mixed mode, sharing)
- **JDK modules used:** `java.base`, `java.logging@25.0.5.1`, `jdk.compiler@25.0.5.1`
- **External dependencies / build tools:** None (ordinary `javac` + `java`; Maven was not installed or needed).

## 2. Exact Commands Run

```powershell
$jdk = "C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot\bin"
$proofDir = ".agents\worker\technical-feasibility\callable-java"
$outDir = Join-Path $env:TEMP "escoria-callable-proof-out"
Remove-Item -Recurse -Force $outDir -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Path $outDir | Out-Null
$sources = Get-ChildItem -Path (Join-Path $proofDir "src") -Recurse -Filter "*.java" | ForEach-Object { $_.FullName }
& (Join-Path $jdk "javac.exe") --release 25 -Xlint:all -d $outDir @sources
& (Join-Path $jdk "java.exe") -cp $outDir escoria.proof.callable.ProofRunner (Join-Path $proofDir "bodies")
```

- `javac --release 25 -Xlint:all`: exited `0` with zero errors and zero warnings.
- `java ... ProofRunner`: exited `0` with `7/7` proof groups passing.

## 3. Executed Checks and Actual Outcomes

| Check | Scope tested | Outcome |
|---|---|---|
| **P1** Standalone Operation | Direct typed call to `word-stats` via `require(id, Class<I>, Class<O>)`, wrong input/output/`Object.class` lookup rejection, explicit `reportEffect`, elapsed nanos, `java.util.logging` output | **PASS** |
| **P2** Family conformance vs signature match | `RegexTextChooser` (returning `Optional.empty()` as ordinary no-answer outcome) and `ScoringTextChooser` via `ChooseText`; `SameSignatureNonChooser` with identical `<TextChoiceRequest, Optional<String>>` rejected by `require(id, ChooseText.class)` | **PASS** |
| **P3** Owner-authored Routine bodies | Four verbatim `.body` files wrapped in generated `Routine` classes in `escoria.proof.callable.generated`, compiled via `jdk.compiler` 25, loaded via child `URLClassLoader` with application class loader as parent; verified `Routine.class.isInstance` and shared parent family interfaces (`ChooseText`, `CompareText`) | **PASS** |
| **P4** Reference selection & failures | Single-candidate `preferred(CompareWaveform.class)` without saved preference; multi-candidate `preferred(ChooseText.class)` ambiguity error (no invented ranking); preference switched between built-in (`scoring-text`) and Routine (`routine-fallback-chooser`); removed preference and removed `require` fail without silent fallback; transient `IOException` in `failing-text` propagates and records failure without silent fallback | **PASS** |
| **P5** Generics & type erasure | Concrete subinterfaces `CompareText` (`Compare<String>`) and `CompareWaveform` (`Compare<Waveform>`) built-in + Routine interchangeability and cross-specialization rejection; unguarded raw `Compare.class` lookup triggers runtime `ClassCastException` while `getTypeParameters().length > 0` blocks it at lookup; direct `Compare<String>` without `CompareText` rejected by `CompareText.class`; live `javac` 25 probe rejects assigning `require("param-standalone", List.class, Optional.class)` to `OperationCall<List<String>, Optional<String>>` | **PASS** |
| **P6** Call-boundary observation & concurrency | 3-level nested Routine-to-Routine tree (`routine-outer-triage` -> `routine-fallback-chooser` via `preferred(ChooseText.class)` -> `regex-text`, `word-stats`, `ask-owner-choice` [separate `OwnerPromptBridge` outside `RuntimeBindings`], plus `routine-compare-text` -> `compare-text-lexical`): 7 observed calls, exact parent IDs, strictly scoped `reportEffect`, ordinary Java helper unobserved, 7 JUL entries. Live object reference identity (`==`) preserved; pre-mutation entry/exit snapshots uncorrupted by in-`execute` and post-return mutation. Exact `IOException`, `IllegalStateException`, and `AssertionError` identity propagated with clean pooled-thread `ThreadLocal` reset. Overlapping concurrent runs on platform threads and Java 25 virtual threads isolated cleanly. Owner-spawned child `Thread` call still recorded under `<unbound-thread>` with `parentCallId=null` | **PASS** |
| **P7** Owner-body ergonomics & boundary probes | Live `javac` 25 probes for: overriding `final call` (rejected); same-package `protected execute()` call (accepted by `javac`, then rejected with HotSpot `VerifyError` under child `URLClassLoader`) vs separate-package rejection at compile time; wrapped-body diagnostic line offset (`body line 2` reported at `generated line 17`); nested helper method inside `execute` rejected (local `record` + lambda accepted in `compare-text-routine.body`); missing generator imports rejected; unregistered `Operation` instance identity fallback in `observe()` | **PASS** |

### Blocked or Unrun Checks (Out of Scope for Issue #24)

The following items from `READINESS.md` / `TECHNOLOGY.md` were **not run** in this proof and must not be counted as verified here:
- Packaged `jlink` / `jpackage` Windows runtime compilation with `jdk.compiler` absent a system JDK, Routine file persistence/reload/restart lifecycle (assigned to Issue #25).
- Independent resident core process, local TCP/JSON IPC, detached frontend execution, live owner-reply `CompletableFuture` correlation across disconnect/reconnect (assigned to Issue #26).
- JavaFX dashboard authoring UI, transparent/topmost companion window behavior (assigned to Issue #27).
- Representative CPU/memory resource measurements and concrete OS/computational Operations.

## 4. Concrete Findings and Implications for Accepted Design

No finding invalidates `CALLABLES.md` or `CALLABLES-TECHNICAL.md`, and no contract expansion is required now. Each item below is a concrete Java 25 implementation requirement or boundary evidenced by this run:

1. **Raw generic family lookup (`Compare.class`) causes runtime `ClassCastException` unless guarded (`P5b`).**  
   Because `Class<Compare>` erases `T`, `Compare.class.isInstance(peakWaveform)` is `true` and invoking it with `ComparisonPair<String>` fails at runtime (`class java.lang.String cannot be cast to class ...Waveform`).  
   *Implication:* `OperationLookup.require(id, contract)` and `preferred(contract)` should reject raw parameterized family classes (`contract.getTypeParameters().length > 0`) at lookup, requiring concrete typed subinterfaces (`CompareText`, `CompareWaveform`).

2. **Nominal subinterface typing for generic families (`P5c`).**  
   A class declaring `implements Compare<String>` directly without `implements CompareText` fails `CompareText.class.isInstance(op)` and is rejected by `require(id, CompareText.class)`.  
   *Implication:* When Stage 1 defines a generic family, its concrete specializations must be explicitly named subinterfaces and Routine generation / built-ins must implement those subinterfaces (unless a checked `java.lang.reflect.Type` lookup is explicitly added later).

3. **Parameterized standalone lookup fails in `javac` 25 (`P5d`, confirming PR #15 audit B1).**  
   `OperationCall<List<String>, Optional<String>> call = operations().require("param-standalone", List.class, Optional.class);` fails `javac 25` with:  
   `incompatible types: inference variable I has incompatible equality constraints java.util.List<java.lang.String>,java.util.List`.  
   Inspecting `getGenericSuperclass()` in the registry also lets the runtime reject non-reifiable `ParameterizedType` signatures on the `(Class<I>, Class<O>)` overload.  
   *Implication:* Keep standalone Operation contracts on reifiable record/class types, or define a concrete typed interface for parameterized signatures, as already noted in `CALLABLES-TECHNICAL.md`.

4. **Generated Routine package boundary & child `URLClassLoader` `VerifyError` (`P7b`).**  
   If a generated Routine is placed in the same package name as `Operation`, `javac` 25 accepts calling `protected Operation.execute(...)` on another `Operation` reference, only for HotSpot 25 to throw `java.lang.VerifyError: Bad access to protected data in invokevirtual` at load time because the child `URLClassLoader` creates a distinct runtime package (JVMS §5.3). Conversely, a built-in Operation in `Operation`'s own package and class loader could bypass `final call`.  
   *Implication:* Always generate Routines in a dedicated package distinct from `Operation`'s package (e.g., `...routines.generated`), and place built-in Operations outside `Operation`'s package as well so `protected execute` is enforced cleanly at compile time.

5. **Compiler diagnostic line-number offset (`P7c`).**  
   A type error on line 2 of the verbatim owner body was reported by `javac` 25 at line 17 of the generated compilation unit (offset `+15`).  
   *Implication:* The Routine compiler must track `bodyStartLine` and remap diagnostic line numbers before exposing diagnostics to the owner/dashboard.

6. **Method-body-only Java authoring limits and generator imports (`P7d`, `P7e`).**  
   Java 25 rejects declaring sibling helper methods (`private String helper(...)`) inside `execute` (`L16: illegal start of expression`), while local `record`s, local classes, and lambdas work (`compare-text-routine.body`). Unqualified standard/contract types (`Optional`, `List`, family/record names) fail unless imported by the generator or fully qualified.  
   *Implication:* Document the generator's fixed import set in the authoring info shown to owners, and note local lambdas/records/classes as the idiomatic helper forms inside `execute`.

7. **Operation identity in `RuntimeBindings.observe` (`P7f`).**  
   `Operation<I, O>` accepts only `RuntimeBindings` and exposes no stable ID field, so a shared `RuntimeBindings` must resolve `operation` identity through an instance-identity map in the registry (yielding `<unregistered:...>` if an Operation is invoked outside registration).  
   *Implication:* Either keep registry-managed construction with instance-identity lookup, or supply a per-Operation `RuntimeBindings` wrapper bound to the Operation's stable ID at construction—no public API change needed.

8. **Unbound owner-spawned threads and pooled-thread cleanup (`P6c`, `P6e`, resolving PR #15 audit B2).**  
   A `ThreadLocal` call scope cleanly isolates concurrent platform and Java 25 virtual threads and resets after checked exceptions, runtime exceptions, and `java.lang.Error` on reused pool threads. Calls made from an owner-spawned `new Thread(...)` still pass through `final call` and are recorded (under an explicit unbound execution marker with `parentCallId=null`) as long as `observe` tolerates a null thread-local execution ID rather than throwing `NullPointerException`.

9. **Eager pre-mutation capture is required for mutable Java types (`P6b`).**  
   Capturing the entry snapshot before `execute` and exit snapshot before returning to the caller prevented both in-`execute` and post-return list mutations from corrupting recorded inspection data, while keeping exact object reference identity (`==`) across the live call boundary.

## 5. Evidence Limits

- Executed on one host OS (Windows 10 x64) and one JDK build (Temurin 25.0.5.1+2-LTS), using system `javac`/`jdk.compiler` rather than a `jlink`/`jpackage` runtime image.
- `ExecutionObserver` stores textual `toString()` snapshots in memory rather than JSON persistence or IPC inspection queries (which belong to `APPLICATION-TECHNICAL.md` / Issue #26).
- `OwnerInputOperation` used an in-process stub `OwnerPromptBridge` returning a synchronous answer; async waiting and disconnect/reconnect correlation are covered by Issue #26.
- `OperationRegistry` used a single-process in-memory map without reloading or unloading old Routine `URLClassLoader`s across edits (covered by Issue #25).
